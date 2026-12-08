package dev.jw.tvhome.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineMoonshineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import java.io.File

/**
 * On-device speech to text: Moonshine base (int8) through sherpa-onnx. Lives only in the ":voice"
 * process, loads when the search screen opens and is released after [IDLE_RELEASE_MS] unused, so Home
 * itself never carries the model.
 */
object Stt {
    const val TAG = "tvhome-voice"
    const val MODEL = "moonshine-base-en-int8"
    private val FILES = listOf(
        "preprocess.onnx", "encode.int8.onnx", "uncached_decode.int8.onnx", "cached_decode.int8.onnx", "tokens.txt",
    )
    private const val IDLE_RELEASE_MS = 90_000L

    data class Transcript(val text: String, val decodeMs: Long, val audioMs: Long)

    private val lock = Any()
    private var recognizer: OfflineRecognizer? = null
    private val main = Handler(Looper.getMainLooper())
    private val release = Runnable {
        synchronized(lock) {
            recognizer?.release()
            recognizer = null
            Log.i(TAG, "model released after idle")
        }
    }

    /** /sdcard/Android/data/dev.jw.tvhome/files/models/moonshine-base-en-int8 (pushed with adb). */
    fun modelDir(context: Context): File = File(context.getExternalFilesDir(null), "models/$MODEL")

    fun isInstalled(context: Context): Boolean = FILES.all { File(modelDir(context), it).length() > 0 }

    /** Loads the model if needed. Call off the main thread; safe to call while recording. */
    fun warm(context: Context): OfflineRecognizer = synchronized(lock) {
        main.removeCallbacks(release)
        recognizer ?: load(context).also { recognizer = it }
    }

    fun transcribe(context: Context, samples: FloatArray, sampleRate: Int = 16_000): Transcript {
        val r = warm(context)
        val started = SystemClock.elapsedRealtime()
        val text = synchronized(lock) {
            val stream = r.createStream()
            try {
                stream.acceptWaveform(samples, sampleRate)
                r.decode(stream)
                r.getResult(stream).text.trim()
            } finally {
                stream.release()
            }
        }
        val took = SystemClock.elapsedRealtime() - started
        val audioMs = samples.size * 1000L / sampleRate
        Log.i(TAG, "decode ${took} ms for ${audioMs} ms of audio: \"$text\"")
        releaseLater()
        return Transcript(text, took, audioMs)
    }

    fun releaseLater() {
        main.removeCallbacks(release)
        main.postDelayed(release, IDLE_RELEASE_MS)
    }

    private fun load(context: Context): OfflineRecognizer {
        val dir = modelDir(context)
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)
        val started = SystemClock.elapsedRealtime()
        val config = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = 16_000, featureDim = 80),
            modelConfig = OfflineModelConfig(
                moonshine = OfflineMoonshineModelConfig(
                    preprocessor = File(dir, "preprocess.onnx").path,
                    encoder = File(dir, "encode.int8.onnx").path,
                    uncachedDecoder = File(dir, "uncached_decode.int8.onnx").path,
                    cachedDecoder = File(dir, "cached_decode.int8.onnx").path,
                ),
                tokens = File(dir, "tokens.txt").path,
                numThreads = threads,
                debug = false,
                provider = "cpu",
            ),
        )
        val r = OfflineRecognizer(assetManager = null, config = config)
        Log.i(TAG, "model loaded in ${SystemClock.elapsedRealtime() - started} ms with $threads threads")
        return r
    }
}
