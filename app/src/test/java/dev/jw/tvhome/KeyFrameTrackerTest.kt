package dev.jw.tvhome

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeyFrameTrackerTest {
    private val ms = 1_000_000L

    @Test fun framesGoToTheKeyThatWasOpen() {
        val t = KeyFrameTracker()
        val (none, a) = t.key(22, eventMs = 1000, dispatchedMs = 1004)
        assertNull(none)
        t.frame(990 * ms, 20 * ms) // vsync before the key: an older frame
        t.frame(1016 * ms, 30 * ms) // done at 1046
        t.frame(1033 * ms, 12 * ms)
        val (reportA, b) = t.key(21, eventMs = 2000, dispatchedMs = 2003)
        assertEquals(KeyFrameTracker.Report(22, 1000, 4, 46, 2, 30), reportA)
        assertNull("A's timer no longer closes anything", t.close(a))
        t.frame(2016 * ms, 140 * ms)
        assertEquals(KeyFrameTracker.Report(21, 2000, 3, 156, 1, 140), t.close(b))
        assertNull(t.close(b))
    }

    @Test fun keyWithNoFrameIsKept() {
        val t = KeyFrameTracker()
        val (_, a) = t.key(20, eventMs = 5000, dispatchedMs = 5002)
        t.frame(5600 * ms, 10 * ms) // outside the 500 ms window
        val r = t.close(a)!!
        assertNull(r.firstFrameMs)
        assertEquals(0, r.frames)
    }
}
