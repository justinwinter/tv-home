package dev.jw.tvhome

/** What shows in each phase and where the arrow keys lead, with no Compose in it, so it can be tested. */
object HomeNav {
    const val SEARCH = "row:search"
    const val SETTINGS = "row:settings"
    const val TV = "row:tv"
    const val MORE = "row:more"
    const val SLEEP = "row:sleep"
    const val HEADPHONES = "row:headphones"
    const val PICTURE = "picture"

    /** Row two shows only after Down from row one (and while it is focused). Never at rest. */
    fun rowTwoShown(phase: Phase): Boolean = phase == Phase.DRAWER

    /** Row one is on screen in every phase but the art-only rest. */
    fun rowOneShown(phase: Phase): Boolean = phase != Phase.IDLE

    /** Row one steps back (dims) while a lower row is open. */
    fun rowOneAlpha(phase: Phase): Float = when (phase) {
        Phase.IDLE -> 0f
        Phase.APPS -> 1f
        Phase.DRAWER, Phase.MORE -> 0.55f
    }

    /** The faint "more below" arrow: only with row one alone on screen. */
    fun hintShown(phase: Phase): Boolean = phase == Phase.APPS

    fun afterDown(phase: Phase): Phase = if (phase == Phase.APPS) Phase.DRAWER else phase

    fun afterUp(phase: Phase): Phase = when (phase) {
        Phase.DRAWER -> Phase.APPS
        Phase.APPS -> Phase.IDLE
        else -> phase
    }

    /**
     * Row two, as groups of item keys: Search, Settings, Sleep timer, Headphones and More; then the other apps; then Picture, the
     * TV source and the HDMI inputs last (they are rarely used, and no other inputs are planned).
     */
    fun rowTwoKeys(hasLiveTv: Boolean, otherApps: List<String>, hdmi: List<String>): List<List<String>> =
        listOf(
            listOf(SEARCH, SETTINGS, SLEEP, HEADPHONES, MORE),
            otherApps.map { "app:$it" },
            listOf(PICTURE) + listOfNotNull(if (hasLiveTv) TV else null) + hdmi.map { "hdmi:$it" },
        ).filter { it.isNotEmpty() }
}
