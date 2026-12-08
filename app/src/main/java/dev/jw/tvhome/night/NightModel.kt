package dev.jw.tvhome.night

/**
 * The night rules with no Android in them, so the schedule, the idle gating, the volume cap and the sleep
 * timer can be tested on the JVM. [NightKeeper] runs them; the Android side only supplies the ports.
 */

/** Times are minutes after midnight, 0..1439. A window whose end is before its start crosses midnight. */
object Minutes {
    const val DAY = 24 * 60

    /** True when [minute] is inside [start, end). Equal start and end is an empty window (the rule is off). */
    fun inWindow(minute: Int, start: Int, end: Int): Boolean = when {
        start == end -> false
        start < end -> minute in start until end
        else -> minute >= start || minute < end
    }

    /** "HH:MM" (24 h, one or two digit hour) to minutes, or null if it is not a time of day. */
    fun parse(text: String): Int? {
        val m = Regex("""(\d{1,2}):(\d{2})""").matchEntire(text.trim()) ?: return null
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        return if (h in 0..23 && min in 0..59) h * 60 + min else null
    }

    fun format(minutes: Int): String = "%02d:%02d".format(minutes / 60, minutes % 60)
}

/**
 * What the phone page sets. Defaults: screen off 23:00 to 09:00; volume cap
 * 22:00 to 09:00 at 25% of the maximum.
 */
data class NightSettings(
    val offStart: Int = 23 * 60,
    val offEnd: Int = 9 * 60,
    val quietStart: Int = 22 * 60,
    val quietEnd: Int = 9 * 60,
    val capPercent: Int = DEFAULT_CAP,
) {
    fun screenOffNow(minute: Int) = Minutes.inWindow(minute, offStart, offEnd)
    fun quietNow(minute: Int) = Minutes.inWindow(minute, quietStart, quietEnd)

    companion object {
        const val DEFAULT_CAP = 25
        const val MIN_CAP = 5
        const val MAX_CAP = 100

        /** Settings from text fields (the phone page), or the reason one of them is refused. */
        fun parse(offStart: String, offEnd: String, quietStart: String, quietEnd: String, cap: String): Result<NightSettings> {
            val a = Minutes.parse(offStart) ?: return Result.failure(IllegalArgumentException("Screen-off start must be a time like 23:00"))
            val b = Minutes.parse(offEnd) ?: return Result.failure(IllegalArgumentException("Screen-off end must be a time like 09:00"))
            val c = Minutes.parse(quietStart) ?: return Result.failure(IllegalArgumentException("Volume-cap start must be a time like 22:00"))
            val d = Minutes.parse(quietEnd) ?: return Result.failure(IllegalArgumentException("Volume-cap end must be a time like 09:00"))
            val p = cap.trim().toIntOrNull()?.takeIf { it in MIN_CAP..MAX_CAP }
                ?: return Result.failure(IllegalArgumentException("The volume cap must be a whole percent from $MIN_CAP to $MAX_CAP"))
            return Result.success(NightSettings(a, b, c, d, p))
        }
    }
}

/** Where the settings live (the app's own preferences on the TV; memory in tests). */
interface NightConfig {
    fun get(): NightSettings
    fun set(settings: NightSettings)
}

class MemoryNightConfig(private var value: NightSettings = NightSettings()) : NightConfig {
    override fun get() = value
    override fun set(settings: NightSettings) {
        value = settings
    }
}

/**
 * Whether anyone is using the TV, as reported by Home, the screensaver and the screen receiver. Times are
 * wall-clock milliseconds from the keeper's clock.
 */
class Presence(private val now: () -> Long) {
    @Volatile var homeInFront = false
    @Volatile var dreaming = false
    @Volatile var lastActivityAt: Long = now()
        private set

    /** A key press at Home, Home coming to the front, or the screen turning on. */
    fun touch() {
        lastActivityAt = now()
    }

    val atHomeOrDream: Boolean get() = homeInFront || dreaming
}

object StandbyPolicy {
    /** The idle time at Home before the night rule acts: the same 2 minutes Home takes to go back to the picture. */
    const val IDLE_MS = 2 * 60_000L

    /**
     * Standby for the night, only when it is inside the screen-off window, the TV is at Home or the
     * screensaver (never in an app), nothing is playing, and nobody has pressed anything for [idleMs].
     */
    fun shouldStandby(
        inWindow: Boolean,
        atHomeOrDream: Boolean,
        musicActive: Boolean,
        now: Long,
        lastActivityAt: Long,
        idleMs: Long = IDLE_MS,
    ): Boolean = inWindow && atHomeOrDream && !musicActive && now - lastActivityAt >= idleMs
}

sealed interface VolumeDecision {
    data object Leave : VolumeDecision
    data class Lower(val to: Int) : VolumeDecision
    data class Unavailable(val why: String) : VolumeDecision
}

object VolumeCap {
    /** The loudest index the cap allows (never 0, so a cap never mutes). */
    fun limit(max: Int, capPercent: Int): Int = (max * capPercent / 100).coerceAtLeast(1)

    /** Bring it down to the cap while the quiet window is on. A muted TV is left alone; fixed volume cannot be changed. */
    fun decide(inWindow: Boolean, muted: Boolean, fixed: Boolean, current: Int, max: Int, capPercent: Int): VolumeDecision = when {
        !inWindow || muted -> VolumeDecision.Leave
        fixed -> VolumeDecision.Unavailable("this output has a fixed volume")
        max <= 0 -> VolumeDecision.Unavailable("the volume range is unknown")
        current > limit(max, capPercent) -> VolumeDecision.Lower(limit(max, capPercent))
        else -> VolumeDecision.Leave
    }
}

/** Minutes the picker offers; null in the picker means Off. */
val SLEEP_CHOICES = listOf(15, 30, 45, 60, 90, 120)

/**
 * A sleep timer with one deadline (wall-clock ms). A minute before it a warning shows with "15 more minutes";
 * at zero the TV goes to standby.
 */
class SleepTimer(private val now: () -> Long, private val store: DeadlineStore = DeadlineStore.None) {
    sealed interface State {
        data object Off : State
        data class Counting(val secondsLeft: Int) : State
        data class Warning(val secondsLeft: Int) : State
        data object Due : State
    }

    private var deadline: Long? = store.load()

    fun start(minutes: Int) = set(now() + minutes * 60_000L)

    fun cancel() = set(null)

    /** "15 more minutes", added to the deadline. A no-op when no timer runs. */
    fun extend(minutes: Int = EXTEND_MINUTES) {
        deadline?.let { set(it + minutes * 60_000L) }
    }

    fun state(): State {
        val d = deadline ?: return State.Off
        val left = d - now()
        return when {
            left <= 0 -> State.Due
            left <= WARN_MS -> State.Warning(((left + 999) / 1000).toInt())
            else -> State.Counting(((left + 999) / 1000).toInt())
        }
    }

    private fun set(value: Long?) {
        deadline = value
        store.save(value)
    }

    companion object {
        const val WARN_MS = 60_000L
        const val EXTEND_MINUTES = 15
    }
}

/** Keeps the deadline across a restart of the service (not across a standby: [NightKeeper] clears it then). */
interface DeadlineStore {
    fun load(): Long?
    fun save(deadline: Long?)

    object None : DeadlineStore {
        override fun load(): Long? = null
        override fun save(deadline: Long?) = Unit
    }
}
