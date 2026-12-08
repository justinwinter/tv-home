package dev.jw.tvhome.night

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The keeper against fake ports (the TV's audio, standby and overlay), driven by a clock the test moves. */
class NightKeeperTest {
    private class Clock(var t: Long = 100_000_000L, var minute: Int = 12 * 60)

    private class FakeAudio : AudioPort {
        var music = false
        var muted = false
        var fixed = false
        var max = 100
        var level = 20
        var settable = true
        val sets = mutableListOf<Int>()
        override fun isMusicActive() = music
        override fun isMuted() = muted
        override fun isVolumeFixed() = fixed
        override fun maxVolume() = max
        override fun volume() = level
        override fun setVolume(index: Int): Boolean {
            if (!settable) return false
            sets += index
            level = index
            return true
        }
    }

    private class FakeStandby(var result: StandbyResult = StandbyResult.DONE) : StandbyPort {
        var calls = 0
        override fun enterStandby(): StandbyResult {
            calls++
            return result
        }
    }

    private class FakeCountdown : CountdownPort {
        var seconds: Int? = null
        override fun show(secondsLeft: Int) { seconds = secondsLeft }
        override fun hide() { seconds = null }
    }

    private val clock = Clock()
    private val audio = FakeAudio()
    private val standby = FakeStandby()
    private val countdown = FakeCountdown()
    private val config = MemoryNightConfig()
    private val logs = mutableListOf<String>()
    private val presence = Presence({ clock.t })
    private val timer = SleepTimer({ clock.t })
    private val keeper = NightKeeper(config, { clock.t }, { clock.minute }, presence, timer, audio, standby, countdown, { logs += it })

    private fun idleAtHome(minute: Int) {
        clock.minute = minute
        presence.homeInFront = true
        presence.touch()
        clock.t += StandbyPolicy.IDLE_MS
    }

    // Night standby

    @Test fun `at 23 00 art sitting idle on screen goes to standby`() {
        idleAtHome(23 * 60)
        keeper.tick()
        assertEquals(1, standby.calls)
    }

    @Test fun `the same idle art in the afternoon is left alone`() {
        idleAtHome(15 * 60)
        keeper.tick()
        assertEquals(0, standby.calls)
    }

    @Test fun `someone watching at 23 00 is never interrupted, and standby comes after they are back at Home idle`() {
        clock.minute = 23 * 60
        presence.homeInFront = false // in Netflix
        audio.music = true
        clock.t += 3 * 3_600_000L
        keeper.tick()
        assertEquals(0, standby.calls)
        // they stop, press Home and leave it
        audio.music = false
        presence.homeInFront = true
        presence.touch()
        keeper.tick()
        assertEquals(0, standby.calls)
        clock.t += StandbyPolicy.IDLE_MS
        keeper.tick()
        assertEquals(1, standby.calls)
    }

    @Test fun `switched on at 2 AM it stays on while used and sleeps again after the idle time`() {
        clock.minute = 2 * 60
        keeper.onScreenOn() // the TV came on: counts as activity
        presence.homeInFront = true
        keeper.tick()
        assertEquals(0, standby.calls)
        clock.t += 60_000L
        presence.touch() // a press
        clock.t += 60_000L
        keeper.tick()
        assertEquals(0, standby.calls)
        clock.t += StandbyPolicy.IDLE_MS
        keeper.tick()
        assertEquals(1, standby.calls)
    }

    @Test fun `the screensaver starting at night with nothing playing goes to standby`() {
        clock.minute = 23 * 60 + 30
        presence.dreaming = true
        presence.touch()
        clock.t += 10 * 60_000L
        keeper.tick()
        assertEquals(1, standby.calls)
    }

    @Test fun `playing audio under the screensaver blocks it`() {
        idleAtHome(1 * 60)
        audio.music = true
        keeper.tick()
        assertEquals(0, standby.calls)
    }

    @Test fun `when standby is unavailable it is reported once in a while, not every tick`() {
        standby.result = StandbyResult.UNAVAILABLE
        idleAtHome(23 * 60)
        keeper.tick()
        keeper.tick()
        assertEquals(1, standby.calls)
        assertEquals(StandbyResult.UNAVAILABLE, keeper.lastStandbyProblem)
        assertTrue(logs.any { "did not work" in it })
        clock.t += NightKeeper.RETRY_MS
        presence.homeInFront = true
        keeper.tick()
        assertEquals(2, standby.calls)
        standby.result = StandbyResult.DONE
        clock.t += NightKeeper.RETRY_MS
        keeper.tick()
        assertNull(keeper.lastStandbyProblem)
    }

    @Test fun `standby that left the screen on is reported and backed off`() {
        idleAtHome(23 * 60)
        keeper.tick()
        keeper.reportNotOff()
        assertEquals(StandbyResult.FAILED, keeper.lastStandbyProblem)
        assertTrue(logs.any { "still on" in it })
        clock.t += StandbyPolicy.IDLE_MS
        keeper.tick()
        assertEquals(1, standby.calls)
    }

    @Test fun `a late check after the TV slept and was switched back on is not a failure`() {
        idleAtHome(1 * 60)
        keeper.tick()
        keeper.onScreenOff() // standby worked
        keeper.onScreenOn() // someone switched it on again before the check ran
        keeper.reportNotOff()
        assertNull(keeper.lastStandbyProblem)
        assertTrue(logs.none { "still on" in it })
        // and it sleeps again after the normal idle time, with no 5-minute back-off
        clock.t += StandbyPolicy.IDLE_MS
        keeper.tick()
        assertEquals(2, standby.calls)
    }

    @Test fun `the window is the phone page's setting`() {
        config.set(NightSettings(offStart = 1 * 60, offEnd = 2 * 60))
        idleAtHome(23 * 60)
        keeper.tick()
        assertEquals(0, standby.calls)
        idleAtHome(1 * 60 + 10)
        keeper.tick()
        assertEquals(1, standby.calls)
    }

    // Sleep timer

    @Test fun `the sleep timer warns at one minute, extends on OK and sleeps at zero even while playing`() {
        audio.music = true
        presence.homeInFront = false
        timer.start(15)
        keeper.tick()
        assertFalse(keeper.countdownShown)
        clock.t += 14 * 60_000L
        keeper.tick()
        assertEquals(60, countdown.seconds)
        keeper.extend()
        assertNull(countdown.seconds)
        assertEquals(0, standby.calls)
        clock.t += 15 * 60_000L + 1_000L
        keeper.tick() // 14:xx more, still warning? deadline moved to 30 min: left is 59s
        assertTrue(keeper.countdownShown)
        clock.t += 60_000L
        keeper.tick()
        assertEquals(1, standby.calls)
        assertEquals(SleepTimer.State.Off, timer.state())
        assertNull(countdown.seconds)
    }

    @Test fun `a sleep timer that cannot sleep the TV says so and is not retried forever`() {
        standby.result = StandbyResult.UNAVAILABLE
        timer.start(15)
        clock.t += 15 * 60_000L
        keeper.tick()
        assertEquals(StandbyResult.UNAVAILABLE, keeper.lastStandbyProblem)
        assertEquals(SleepTimer.State.Off, timer.state())
        keeper.tick()
        assertEquals(1, standby.calls)
    }

    @Test fun `the screen turning off ends the timer and the countdown`() {
        timer.start(15)
        clock.t += 14 * 60_000L
        keeper.tick()
        assertTrue(keeper.countdownShown)
        keeper.onScreenOff()
        assertEquals(SleepTimer.State.Off, timer.state())
        assertNull(countdown.seconds)
    }

    @Test fun `the tick is fast only near the end of a timer`() {
        assertEquals(NightKeeper.IDLE_TICK_MS, keeper.tick())
        timer.start(15)
        assertEquals(NightKeeper.IDLE_TICK_MS, keeper.tick())
        clock.t += 14 * 60_000L
        assertEquals(1_000L, keeper.tick())
    }

    // Volume

    @Test fun `at night a loud volume is brought down to the cap and a quiet one is left`() {
        clock.minute = 22 * 60 + 5
        audio.level = 60
        keeper.onVolumeChanged()
        assertEquals(listOf(25), audio.sets)
        keeper.onVolumeChanged()
        assertEquals(listOf(25), audio.sets)
    }

    @Test fun `by day the volume is not touched`() {
        clock.minute = 14 * 60
        audio.level = 80
        keeper.onVolumeChanged()
        assertTrue(audio.sets.isEmpty())
    }

    @Test fun `a muted TV is left alone even when the stored level is high`() {
        clock.minute = 23 * 60
        audio.level = 80
        audio.muted = true
        keeper.onVolumeChanged()
        assertTrue(audio.sets.isEmpty())
    }

    @Test fun `a fixed volume is logged once and the failure to set one does not crash`() {
        clock.minute = 23 * 60
        audio.level = 80
        audio.fixed = true
        keeper.onVolumeChanged()
        keeper.onVolumeChanged()
        assertEquals(1, logs.count { "volume cap off" in it })
        audio.fixed = false
        audio.settable = false
        keeper.onVolumeChanged()
        assertTrue(logs.any { "could not set volume" in it })
    }

    @Test fun `the cap follows the phone page`() {
        clock.minute = 23 * 60
        config.set(NightSettings(capPercent = 40))
        audio.level = 55
        keeper.onVolumeChanged()
        assertEquals(listOf(40), audio.sets)
    }
}
