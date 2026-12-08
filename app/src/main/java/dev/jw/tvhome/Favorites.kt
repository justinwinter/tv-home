package dev.jw.tvhome

/** Which apps sit in which row: plain Kotlin, so it can be tested on the JVM. */
object Favorites {
    const val PLAY_STORE = "com.android.vending"
    const val YOUTUBE_MUSIC = "com.google.android.youtube.tvmusic"
    const val LIVE_TV = "com.tcl.tv"
    const val MEDIA = "com.tcl.ui_mediaCenter"
    const val SETTINGS = "com.android.tv.settings"
    const val QUICK_PANEL = "com.tcl.suspension"

    /** Row one when nothing is saved: streaming apps only. An app that is not installed simply does not show. */
    val DEFAULTS = listOf(
        "com.google.android.youtube.tv",
        "com.netflix.ninja",
        "com.disney.disneyplus",
        "com.wbd.stream",
        "com.hulu.livingroomplus",
        "com.amazon.amazonvideo.livingroom",
        "com.peacocktv.peacockandroid",
    )

    /** Apps that may only have a phone-style launcher entry; the repository lists them anyway. */
    val EXTRAS = listOf(PLAY_STORE, YOUTUBE_MUSIC, LIVE_TV, MEDIA)

    /** Opened by row one's own Settings and TV shortcuts, so never listed as apps as well. */
    val SHORTCUT_APPS = setOf(SETTINGS, LIVE_TV)

    /** Utilities that open the More drawer, in this order, ahead of every other utility. */
    val MORE_FIRST = listOf(QUICK_PANEL, MEDIA, PLAY_STORE)

    /** TCL tools, Android system apps and the Play Store: they live behind the More tile, not in a row. */
    fun isUtility(pkg: String): Boolean =
        pkg.startsWith("com.tcl.") || pkg.startsWith("com.android.") || pkg == PLAY_STORE

    /** One-time migration: the Play Store used to be pinned to row one and now lives in the drawer. */
    fun withoutPlayStore(stored: List<String>): List<String> = stored.filter { it != PLAY_STORE }

    /**
     * Apps to append to row one: those installed since the last look (or, the first time ([seen] is
     * null), installed after this launcher). Utilities and the named extras never join on their own.
     */
    fun newlyInstalled(
        installed: Set<String>,
        seen: Set<String>?,
        installedAfterLauncher: (String) -> Boolean,
    ): List<String> {
        val candidates = installed.filter { it !in EXTRAS && it !in SHORTCUT_APPS && !isUtility(it) }
        val fresh = if (seen == null) candidates.filter(installedAfterLauncher) else candidates.filter { it !in seen }
        return fresh.sorted()
    }

    /** Where every app that is not in row one goes: the second row (apps you use) or the More drawer. */
    class Split<T>(val second: List<T>, val more: List<T>)

    fun <T> split(apps: List<T>, rowPkgs: Set<String>, pkg: (T) -> String): Split<T> {
        val rest = apps.filter { pkg(it) !in rowPkgs && pkg(it) !in SHORTCUT_APPS }
        val (utilities, second) = rest.partition { isUtility(pkg(it)) }
        val byPkg = utilities.associateBy(pkg)
        val named = MORE_FIRST.mapNotNull { byPkg[it] }
        return Split(second, named + utilities.filter { pkg(it) !in MORE_FIRST })
    }
}
