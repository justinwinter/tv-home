package dev.jw.tvhome

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomDimTest {
    @Test
    fun darkRoomGetsTheFloorAndBrightRoomTheOldLevel() {
        assertEquals(RoomDim.FLOOR, RoomDim.levelFor(0f))
        assertEquals(RoomDim.FLOOR, RoomDim.levelFor(1f))
        assertEquals(RoomDim.CEILING, RoomDim.levelFor(300f))
        assertEquals(RoomDim.CEILING, RoomDim.levelFor(20_000f))
    }

    @Test
    fun theLampLitRoomOfTheMorningTestIsWellBelowTheOldLevel() {
        // 8 lux was a lamp-lit room reading; the old fixed level was 0.40.
        val level = RoomDim.levelFor(8f)
        assertEquals(0.18f, level, 0.01f)
        assertTrue(RoomDim.levelFor(2f) < level && level < RoomDim.levelFor(50f))
    }

    @Test
    fun followerAppliesTheFirstReadingThenIgnoresJitterAndWaits() {
        val f = RoomDim.Follower()
        assertEquals(RoomDim.levelFor(8f), f.feed(8f, 0)!!, 0.0001f)
        assertNull(f.feed(9f, 1_000)) // too small a change
        assertNull(f.feed(300f, 2_000)) // big change, but under 3 s since the last one
        val later = f.feed(300f, 4_000)
        assertTrue(later != null && later > RoomDim.levelFor(8f))
    }
}
