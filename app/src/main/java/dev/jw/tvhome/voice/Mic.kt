package dev.jw.tvhome.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import dev.jw.tvhome.search.Endpoint
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Records one spoken request (16 kHz mono) until the speaker stops. */
object Mic {
    const val RATE = 16_000
    private const val FRAME = RATE * 30 / 1000 // 30 ms

    sealed interface Result {
        /** [samples] are raised for the model; [raw] is what the mic delivered (saved for tuning). */
        class Speech(val samples: FloatArray, val raw: FloatArray) : Result
        data object NothingHeard : Result
        data object Unavailable : Result
        data object Cancelled : Result
    }

    /**
     * Blocks until done. [onLevel] gets each frame's loudness (0..1) for the on-screen meter;
     * [cancelled] is polled every frame.
     */
    @SuppressLint("MissingPermission") // the screen asks for RECORD_AUDIO before calling this
    fun record(onLevel: (Float) -> Unit, cancelled: () -> Boolean): Result {
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return Result.Unavailable
        val recorder = listOf(MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC)
            .firstNotNullOfOrNull { source ->
                runCatching {
                    AudioRecord(source, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, FRAME * 8))
                }.getOrNull()?.takeIf { it.state == AudioRecord.STATE_INITIALIZED }
            } ?: return Result.Unavailable
        Log.i(Stt.TAG, "recording from source ${recorder.audioSource}, device ${recorder.routedDevice?.productName}")
        val endpoint = Endpoint()
        val pcm = ShortArray(FRAME)
        val frame = FloatArray(FRAME)
        val all = ArrayList<FloatArray>()
        var peak = 0f
        try {
            recorder.startRecording()
            while (true) {
                if (cancelled()) return Result.Cancelled
                var got = 0
                while (got < FRAME) {
                    val n = recorder.read(pcm, got, FRAME - got)
                    if (n <= 0) return Result.Unavailable
                    got += n
                }
                for (i in 0 until FRAME) frame[i] = pcm[i] / 32768f
                all += frame.copyOf()
                val level = Endpoint.rms(frame)
                if (level > peak) peak = level
                onLevel(level)
                when (endpoint.feed(frame)) {
                    Endpoint.State.DONE -> {
                        val raw = join(all)
                        return Result.Speech(prepare(raw), raw)
                    }
                    Endpoint.State.NOTHING_HEARD -> return Result.NothingHeard
                    else -> Unit
                }
            }
        } finally {
            // Peak 0.0 means the mic delivers digital silence (muted or not routed), not a quiet room.
            Log.i(Stt.TAG, "recording ended after ${all.size} frames, peak level $peak")
            runCatching { recorder.stop() }
            recorder.release()
        }
    }

    /** What the model gets: the speech only ([trimToSpeech]), raised if quiet ([gainFor]). */
    fun prepare(raw: FloatArray): FloatArray {
        val samples = trimToSpeech(raw)
        val gain = gainFor(samples)
        Log.i(Stt.TAG, "kept ${samples.size * 1000L / RATE} of ${raw.size * 1000L / RATE} ms, gain $gain")
        return amplify(samples, gain)
    }

    private const val KEEP_BEFORE_MS = 400
    private const val KEEP_AFTER_MS = 600
    private const val MIN_SPEECH_RMS = 0.012f

    /**
     * Cuts a request down to the speech plus [KEEP_BEFORE_MS] before and [KEEP_AFTER_MS] after.
     * Moonshine returns nothing for a short phrase that follows a second or more of quiet (tested on the
     * Mac: "Paw Patrol", "Frozen", "The Office" all came back empty after 1-3 s of room noise, and all
     * decoded once trimmed), and people often pause after pressing the mic. "Speech" is a 30 ms frame
     * louder than both [MIN_SPEECH_RMS] and three times the room's noise (the quietest fifth of frames).
     */
    fun trimToSpeech(samples: FloatArray): FloatArray {
        val frames = samples.size / FRAME
        if (frames == 0) return samples
        val levels = FloatArray(frames) { i -> Endpoint.rms(samples.copyOfRange(i * FRAME, (i + 1) * FRAME)) }
        val noise = levels.sorted()[frames / 5]
        val threshold = maxOf(MIN_SPEECH_RMS, noise * 3f)
        val first = levels.indexOfFirst { it > threshold }
        if (first < 0) return samples
        val last = levels.indexOfLast { it > threshold }
        val from = maxOf(0, first * FRAME - RATE * KEEP_BEFORE_MS / 1000)
        val to = minOf(samples.size, (last + 1) * FRAME + RATE * KEEP_AFTER_MS / 1000)
        return samples.copyOfRange(from, to)
    }

    /** Loudest 30 ms stretch a request is lifted to: requests that decoded had 0.095, failed ones 0.04-0.05. */
    private const val TARGET_LEVEL = 0.12f
    private const val MAX_GAIN = 6f
    private const val MAX_SAMPLE = 0.98f

    /**
     * How much to raise a quiet request so the model hears it: its loudest frame goes to [TARGET_LEVEL],
     * never more than [MAX_GAIN] (so room noise stays noise), never clipping, and never turning it down.
     */
    fun gainFor(samples: FloatArray): Float {
        var loudest = 0f
        var i = 0
        while (i < samples.size) {
            val end = minOf(i + FRAME, samples.size)
            loudest = maxOf(loudest, Endpoint.rms(samples.copyOfRange(i, end)))
            i = end
        }
        val top = samples.maxOfOrNull { kotlin.math.abs(it) } ?: 0f
        if (loudest <= 0f || top <= 0f) return 1f
        return minOf(TARGET_LEVEL / loudest, MAX_GAIN, MAX_SAMPLE / top).coerceAtLeast(1f)
    }

    fun amplify(samples: FloatArray, gain: Float): FloatArray =
        if (gain == 1f) samples else FloatArray(samples.size) { samples[it] * gain }

    private fun join(frames: List<FloatArray>): FloatArray {
        val out = FloatArray(frames.sumOf { it.size })
        var at = 0
        for (f in frames) {
            f.copyInto(out, at)
            at += f.size
        }
        return out
    }

    /**
     * Keeps the last [KEEP] requests as 16-bit WAVs in files/requests (on the TV only, never sent anywhere),
     * so a request that came back empty can be replayed on a computer. Older ones are deleted.
     */
    fun saveRequest(dir: File, samples: FloatArray, stamp: Long) {
        val folder = File(dir, "requests").apply { mkdirs() }
        writeWav(File(folder, "request-$stamp.wav"), samples)
        folder.listFiles { f -> f.name.endsWith(".wav") }?.sortedByDescending { it.name }?.drop(KEEP)?.forEach { it.delete() }
    }

    private const val KEEP = 5

    fun writeWav(file: File, samples: FloatArray, rate: Int = RATE) {
        val data = ByteBuffer.allocate(44 + samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        data.put("RIFF".toByteArray()).putInt(36 + samples.size * 2).put("WAVE".toByteArray())
        data.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        data.put("data".toByteArray()).putInt(samples.size * 2)
        for (v in samples) data.putShort((v.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
        file.writeBytes(data.array())
    }

    /** Reads a 16-bit PCM mono WAV (for timing the model on sample files). Returns samples and rate. */
    fun readWav(file: File): Pair<FloatArray, Int> {
        RandomAccessFile(file, "r").use { f ->
            val bytes = ByteArray(f.length().toInt())
            f.readFully(bytes)
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            var rate = RATE
            var pos = 12
            while (pos + 8 <= bytes.size) {
                val id = String(bytes, pos, 4)
                val size = b.getInt(pos + 4)
                if (id == "fmt ") rate = b.getInt(pos + 12)
                if (id == "data") {
                    val n = minOf(size, bytes.size - pos - 8) / 2
                    return FloatArray(n) { b.getShort(pos + 8 + it * 2) / 32768f } to rate
                }
                pos += 8 + size + (size and 1)
            }
            error("no data chunk in ${file.name}")
        }
    }
}
