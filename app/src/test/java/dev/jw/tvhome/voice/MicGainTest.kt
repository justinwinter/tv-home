package dev.jw.tvhome.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class MicGainTest {
    private fun tone(amplitude: Float, n: Int = 16_000) = FloatArray(n) { (amplitude * sin(2 * PI * 220 * it / 16_000)).toFloat() }

    @Test
    fun aQuietRequestIsRaisedToTheTargetLevel() {
        val quiet = tone(0.06f) // frame loudness ~0.042, like the requests that came back empty
        val gain = Mic.gainFor(quiet)
        assertEquals(0.12f / (0.06f / kotlin.math.sqrt(2f)), gain, 0.05f)
        val raised = Mic.amplify(quiet, gain)
        assertEquals(0.12f * kotlin.math.sqrt(2f), raised.maxOf { kotlin.math.abs(it) }, 0.01f)
    }

    @Test
    fun aLoudRequestIsLeftAlone() {
        val loud = tone(0.3f)
        assertEquals(1f, Mic.gainFor(loud))
        assertEquals(loud, Mic.amplify(loud, 1f))
    }

    @Test
    fun gainNeverClipsAndNeverPassesTheCap() {
        // One loud click in a near-silent request: the click limits the gain, not the quiet rest.
        val clicky = tone(0.002f).also { it[100] = 0.5f }
        val gain = Mic.gainFor(clicky)
        assertEquals(0.98f / 0.5f, gain, 0.001f)
        // Pure near-silence: capped at 6x so room noise stays noise.
        assertEquals(6f, Mic.gainFor(tone(0.002f)), 0.001f)
        assertEquals(1f, Mic.gainFor(FloatArray(480)))
    }

    @Test
    fun savedRequestsReadBackAndOnlyTheLastFiveAreKept() {
        val dir = kotlin.io.path.createTempDirectory("mic").toFile()
        val wave = tone(0.25f, 1_600)
        for (stamp in 1L..7L) Mic.saveRequest(dir, wave, 1_000_000L + stamp)
        val kept = java.io.File(dir, "requests").list()!!.sorted()
        assertEquals((3..7).map { "request-${1_000_000L + it}.wav" }, kept)
        val (back, rate) = Mic.readWav(java.io.File(dir, "requests/${kept.last()}"))
        assertEquals(16_000, rate)
        assertEquals(wave.size, back.size)
        for (i in wave.indices) assertEquals(wave[i], back[i], 1f / 16_000)
        dir.deleteRecursively()
    }

    @Test
    fun trimKeepsTheSpeechAndABitEitherSide() {
        val rate = 16_000
        val quiet = FloatArray(rate * 3) { if (it % 2 == 0) 0.002f else -0.002f }
        val speech = tone(0.2f, rate / 2)
        val tail = FloatArray(rate) { if (it % 2 == 0) 0.002f else -0.002f }
        val trimmed = Mic.trimToSpeech(quiet + speech + tail)
        val seconds = trimmed.size.toFloat() / rate
        assertTrue("kept $seconds s", seconds in 1.4f..1.6f) // 0.4 before + 0.5 speech + 0.6 after
        assertTrue(trimmed.any { kotlin.math.abs(it) > 0.1f })
    }

    @Test
    fun trimLeavesAllQuietRecordingsAlone() {
        val quiet = FloatArray(16_000) { 0.001f }
        assertEquals(quiet.size, Mic.trimToSpeech(quiet).size)
    }
}
