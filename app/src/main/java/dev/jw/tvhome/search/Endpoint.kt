package dev.jw.tvhome.search

import kotlin.math.sqrt

/**
 * Decides when someone has finished talking, from the loudness of short audio frames.
 * Feed it frames in order; it answers what to do next.
 */
class Endpoint(
    private val frameMs: Int = 30,
    /** Quiet this long after speech: done. */
    private val trailingSilenceMs: Int = 800,
    /** Nobody spoke within this long: give up. */
    private val noSpeechMs: Int = 5000,
    /** Hard cap on one request. */
    private val maxMs: Int = 8000,
    /** Loudness (RMS of samples in -1..1) that counts as speech at the very least. */
    private val minSpeechRms: Float = 0.012f,
) {
    enum class State { WAITING, SPEAKING, DONE, NOTHING_HEARD }

    private var elapsed = 0
    private var quietFor = 0
    private var heard = false
    private var noise = -1f

    var state = State.WAITING
        private set

    fun feed(frame: FloatArray): State {
        if (state == State.DONE || state == State.NOTHING_HEARD) return state
        elapsed += frameMs
        val rms = rms(frame)
        // Track the room's noise floor while nobody is talking (first frames, and quiet ones).
        if (noise < 0f) noise = rms else if (!heard || rms < noise) noise = 0.95f * noise + 0.05f * rms
        val loud = rms > maxOf(minSpeechRms, noise * 3f)
        if (loud) {
            heard = true
            quietFor = 0
            state = State.SPEAKING
        } else if (heard) {
            quietFor += frameMs
        }
        state = when {
            heard && quietFor >= trailingSilenceMs -> State.DONE
            elapsed >= maxMs -> if (heard) State.DONE else State.NOTHING_HEARD
            !heard && elapsed >= noSpeechMs -> State.NOTHING_HEARD
            else -> state
        }
        return state
    }

    companion object {
        fun rms(frame: FloatArray): Float {
            if (frame.isEmpty()) return 0f
            var sum = 0.0
            for (s in frame) sum += s * s
            return sqrt(sum / frame.size).toFloat()
        }
    }
}
