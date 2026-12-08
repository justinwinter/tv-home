package dev.jw.tvhome.night

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NightModelTest {
    private fun m(h: Int, min: Int = 0) = h * 60 + min

    @Test fun `a window that crosses midnight covers both sides of it`() {
        val s = NightSettings()
        assertTrue(s.screenOffNow(m(23)))
        assertTrue(s.screenOffNow(m(0)))
        assertTrue(s.screenOffNow(m(8, 59)))
        assertFalse(s.screenOffNow(m(9)))
        assertFalse(s.screenOffNow(m(22, 59)))
        assertTrue(s.quietNow(m(22)))
        assertFalse(s.quietNow(m(21, 59)))
    }

    @Test fun `a window inside one day and an empty window`() {
        assertTrue(Minutes.inWindow(m(13), m(12), m(14)))
        assertFalse(Minutes.inWindow(m(14), m(12), m(14)))
        assertFalse(Minutes.inWindow(m(5), m(7), m(7)))
    }

    @Test fun `times parse and refuse nonsense`() {
        assertEquals(m(23), Minutes.parse("23:00"))
        assertEquals(m(9, 5), Minutes.parse("9:05"))
        assertNull(Minutes.parse("24:00"))
        assertNull(Minutes.parse("12:60"))
        assertNull(Minutes.parse("noon"))
        assertEquals("09:05", Minutes.format(m(9, 5)))
    }

    @Test fun `settings from the phone page are checked field by field`() {
        assertEquals(NightSettings(capPercent = 30), NightSettings.parse("23:00", "09:00", "22:00", "09:00", "30").getOrThrow())
        assertTrue(NightSettings.parse("25:00", "09:00", "22:00", "09:00", "30").isFailure)
        assertTrue(NightSettings.parse("23:00", "09:00", "22:00", "09:00", "0").isFailure)
        assertTrue(NightSettings.parse("23:00", "09:00", "22:00", "09:00", "101").isFailure)
        assertTrue(NightSettings.parse("23:00", "09:00", "22:00", "09:00", "loud").isFailure)
    }

    // Standby gating

    private fun standby(inWindow: Boolean = true, home: Boolean = true, music: Boolean = false, idle: Long = StandbyPolicy.IDLE_MS) =
        StandbyPolicy.shouldStandby(inWindow, home, music, now = 1_000_000L, lastActivityAt = 1_000_000L - idle)

    @Test fun `at Home and idle inside the window the TV goes to standby`() = assertTrue(standby())

    @Test fun `outside the window nothing happens`() = assertFalse(standby(inWindow = false))

    @Test fun `in an app nothing happens`() = assertFalse(standby(home = false))

    @Test fun `while something plays nothing happens`() = assertFalse(standby(music = true))

    @Test fun `a press within the idle time keeps it on`() = assertFalse(standby(idle = StandbyPolicy.IDLE_MS - 1))

    // Volume cap

    @Test fun `the cap is a share of the maximum and never mutes`() {
        assertEquals(25, VolumeCap.limit(100, 25))
        assertEquals(1, VolumeCap.limit(7, 5))
    }

    @Test fun `louder than the cap is lowered to it inside the window only`() {
        assertEquals(VolumeDecision.Lower(25), VolumeCap.decide(true, false, false, current = 40, max = 100, capPercent = 25))
        assertEquals(VolumeDecision.Leave, VolumeCap.decide(false, false, false, 40, 100, 25))
        assertEquals(VolumeDecision.Leave, VolumeCap.decide(true, false, false, 25, 100, 25))
        assertEquals(VolumeDecision.Leave, VolumeCap.decide(true, false, false, 10, 100, 25))
    }

    @Test fun `a muted TV is left alone and a fixed volume is reported`() {
        assertEquals(VolumeDecision.Leave, VolumeCap.decide(true, muted = true, fixed = false, current = 80, max = 100, capPercent = 25))
        assertTrue(VolumeCap.decide(true, false, fixed = true, current = 80, max = 100, capPercent = 25) is VolumeDecision.Unavailable)
        assertTrue(VolumeCap.decide(true, false, false, current = 80, max = 0, capPercent = 25) is VolumeDecision.Unavailable)
    }

    // Sleep timer

    private class Clock(var t: Long = 10_000_000L) { fun at() = t }

    private class MemoryDeadline(var value: Long? = null) : DeadlineStore {
        override fun load() = value
        override fun save(deadline: Long?) { value = deadline }
    }

    @Test fun `a sleep timer counts, warns a minute before and falls due`() {
        val c = Clock()
        val timer = SleepTimer(c::at)
        assertEquals(SleepTimer.State.Off, timer.state())
        timer.start(15)
        assertEquals(SleepTimer.State.Counting(900), timer.state())
        c.t += 14 * 60_000L
        assertEquals(SleepTimer.State.Warning(60), timer.state())
        c.t += 59_500L
        assertEquals(SleepTimer.State.Warning(1), timer.state())
        c.t += 500L
        assertEquals(SleepTimer.State.Due, timer.state())
    }

    @Test fun `15 more minutes pushes the deadline and leaves the warning`() {
        val c = Clock()
        val timer = SleepTimer(c::at)
        timer.start(15)
        c.t += 14 * 60_000L + 30_000L
        assertTrue(timer.state() is SleepTimer.State.Warning)
        timer.extend()
        assertEquals(SleepTimer.State.Counting(15 * 60 + 30), timer.state())
    }

    @Test fun `extending with no timer does nothing`() {
        val timer = SleepTimer(Clock()::at)
        timer.extend()
        assertEquals(SleepTimer.State.Off, timer.state())
    }

    @Test fun `the deadline survives a restart of the service`() {
        val c = Clock()
        val store = MemoryDeadline()
        SleepTimer(c::at, store).start(30)
        c.t += 10 * 60_000L
        assertEquals(SleepTimer.State.Counting(20 * 60), SleepTimer(c::at, store).state())
        SleepTimer(c::at, store).cancel()
        assertEquals(SleepTimer.State.Off, SleepTimer(c::at, store).state())
    }
}
