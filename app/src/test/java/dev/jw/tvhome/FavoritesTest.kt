package dev.jw.tvhome

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoritesTest {
    @Test
    fun defaultsAreTheSevenStreamingAppsOnly() {
        assertEquals(7, Favorites.DEFAULTS.size)
        assertFalse(Favorites.PLAY_STORE in Favorites.DEFAULTS)
        assertFalse("com.google.android.youtube.tvunplugged" in Favorites.DEFAULTS)
        assertTrue(Favorites.DEFAULTS.none(Favorites::isUtility))
        assertEquals("com.google.android.youtube.tv", Favorites.DEFAULTS.first())
        assertEquals("com.peacocktv.peacockandroid", Favorites.DEFAULTS.last())
    }

    @Test
    fun migrationDropsOnlyThePlayStoreAndKeepsOrder() {
        val stored = listOf("a", "b", Favorites.PLAY_STORE, "c")
        assertEquals(listOf("a", "b", "c"), Favorites.withoutPlayStore(stored))
        assertEquals(listOf("a"), Favorites.withoutPlayStore(listOf("a")))
        assertEquals(emptyList<String>(), Favorites.withoutPlayStore(listOf(Favorites.PLAY_STORE)))
    }

    @Test
    fun firstRunOnlyCountsAppsInstalledAfterTheLauncher() {
        val installed = setOf("old", "new.app", Favorites.PLAY_STORE)
        val fresh = Favorites.newlyInstalled(installed, null) { it == "new.app" || it == Favorites.PLAY_STORE }
        assertEquals(listOf("new.app"), fresh)
    }

    @Test
    fun laterRunsCountAppsNotSeenBefore() {
        val installed = setOf("a", "b", "c", Favorites.LIVE_TV)
        val fresh = Favorites.newlyInstalled(installed, setOf("a"), { false })
        assertEquals(listOf("b", "c"), fresh) // Live TV has its own shortcut: never joins row one by itself
    }

    @Test
    fun utilitiesNeverJoinRowOneEvenWhenNew() {
        // TCL tools that used to be hidden show up as "not seen before" once they are listed in More.
        val installed = setOf("com.tcl.exhibit", "com.tcl.suspension", "com.android.tv.settings", "new.app")
        assertEquals(listOf("new.app"), Favorites.newlyInstalled(installed, emptySet()) { true })
    }

    @Test
    fun splitSendsUtilitiesToMoreAndOtherAppsToTheSecondRow() {
        val installed = listOf(
            "alpha", Favorites.MEDIA, "com.tcl.exhibit", Favorites.PLAY_STORE, "row.app",
            Favorites.QUICK_PANEL, Favorites.SETTINGS, Favorites.LIVE_TV, Favorites.YOUTUBE_MUSIC,
        )
        val out = Favorites.split(installed, setOf("row.app")) { it }
        assertEquals(listOf("alpha", Favorites.YOUTUBE_MUSIC), out.second)
        assertEquals(listOf(Favorites.QUICK_PANEL, Favorites.MEDIA, Favorites.PLAY_STORE, "com.tcl.exhibit"), out.more)
    }

    @Test
    fun anAppPinnedToRowOneIsListedNowhereElse() {
        val out = Favorites.split(listOf(Favorites.PLAY_STORE, "x"), setOf(Favorites.PLAY_STORE, "x")) { it }
        assertTrue(out.second.isEmpty())
        assertTrue(out.more.isEmpty())
    }
}
