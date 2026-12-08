package dev.jw.tvhome

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeNavTest {
    @Test
    fun rowTwoIsHiddenAtRestAndShownOnlyAfterDown() {
        assertFalse(HomeNav.rowTwoShown(Phase.IDLE))
        assertFalse(HomeNav.rowTwoShown(Phase.APPS))
        val after = HomeNav.afterDown(Phase.APPS)
        assertEquals(Phase.DRAWER, after)
        assertTrue(HomeNav.rowTwoShown(after))
    }

    @Test
    fun rowOneAloneShowsTheMoreBelowHintAndRowTwoDoesNot() {
        assertTrue(HomeNav.rowOneShown(Phase.APPS))
        assertTrue(HomeNav.hintShown(Phase.APPS))
        assertFalse(HomeNav.hintShown(Phase.DRAWER))
        assertFalse(HomeNav.hintShown(Phase.IDLE))
        assertFalse(HomeNav.rowOneShown(Phase.IDLE))
    }

    @Test
    fun rowOneDimsWhileRowTwoIsOpen() {
        assertEquals(1f, HomeNav.rowOneAlpha(Phase.APPS), 0f)
        assertTrue(HomeNav.rowOneAlpha(Phase.DRAWER) < 1f)
    }

    @Test
    fun upFromRowTwoReturnsToRowOneAndUpFromRowOneRests() {
        assertEquals(Phase.APPS, HomeNav.afterUp(Phase.DRAWER))
        assertEquals(Phase.IDLE, HomeNav.afterUp(Phase.APPS))
        assertEquals(Phase.DRAWER, HomeNav.afterDown(Phase.DRAWER)) // Down inside row two does nothing
    }

    @Test
    fun rowTwoHasInputsLast() {
        val groups = HomeNav.rowTwoKeys(hasLiveTv = true, otherApps = listOf("plex", "spotify"), hdmi = listOf("hdmi1", "hdmi2"))
        assertEquals(
            listOf(
                listOf("row:search", "row:settings", "row:sleep", "row:headphones", "row:more"),
                listOf("app:plex", "app:spotify"),
                listOf("picture", "row:tv", "hdmi:hdmi1", "hdmi:hdmi2"),
            ),
            groups,
        )
    }

    @Test
    fun rowTwoWithoutLiveTvOrOtherAppsStillHasSearchSettingsMoreFirst() {
        val groups = HomeNav.rowTwoKeys(hasLiveTv = false, otherApps = emptyList(), hdmi = emptyList())
        assertEquals(listOf(listOf("row:search", "row:settings", "row:sleep", "row:headphones", "row:more"), listOf("picture")), groups)
    }
}
