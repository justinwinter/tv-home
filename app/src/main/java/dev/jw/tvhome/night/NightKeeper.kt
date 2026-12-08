package dev.jw.tvhome.night

enum class StandbyResult { DONE, UNAVAILABLE, FAILED }

/** Puts the TV into standby. */
fun interface StandbyPort {
    fun enterStandby(): StandbyResult
}

/** The TV's media volume and whether something is playing. */
interface AudioPort {
    fun isMusicActive(): Boolean
    fun isMuted(): Boolean
    fun isVolumeFixed(): Boolean
    fun maxVolume(): Int
    fun volume(): Int
    fun setVolume(index: Int): Boolean
}

/** The countdown drawn over whatever is playing. */
interface CountdownPort {
    fun show(secondsLeft: Int)
    fun hide()
}

/**
 * Runs the night rules: screen off at night, the sleep timer and the night volume cap. Android code calls
 * [tick] (and [onVolumeChanged]) and does what it returns; nothing here knows about Android.
 */
class NightKeeper(
    private val config: NightConfig,
    private val now: () -> Long,
    private val minuteOfDay: () -> Int,
    val presence: Presence,
    val timer: SleepTimer,
    private val audio: AudioPort,
    private val standby: StandbyPort,
    private val countdown: CountdownPort,
    private val log: (String) -> Unit = {},
) {
    /** The last standby attempt that did not work, for the panel and the log. Cleared by a success. */
    @Volatile var lastStandbyProblem: StandbyResult? = null
        private set

    private var nextStandbyTryAt = 0L
    private var screenOffSinceStandby = true
    private var volumeProblemLogged = false

    /** The countdown is showing, so OK means "15 more minutes". */
    @Volatile var countdownShown = false
        private set

    /** Runs every rule once. Returns how long to wait before the next tick. */
    fun tick(): Long {
        volume()
        val state = timer.state()
        when (state) {
            is SleepTimer.State.Warning -> showCountdown(state.secondsLeft)
            SleepTimer.State.Due -> {
                hideCountdown()
                timer.cancel()
                // An explicit sleep timer overrides playback: that is its job. Failure is logged, not hidden.
                enter("sleep timer")
            }
            else -> hideCountdown()
        }
        if (state == SleepTimer.State.Off || state is SleepTimer.State.Counting) nightStandby()
        return when (state) {
            is SleepTimer.State.Warning -> 1_000L
            is SleepTimer.State.Counting -> if (state.secondsLeft <= 75) 1_000L else IDLE_TICK_MS
            else -> IDLE_TICK_MS
        }
    }

    fun onVolumeChanged() = volume()

    /**
     * Standby was asked for and the screen is still on: the method does not work here, so say so and back off.
     * Ignored when the screen did go off in between: in standby the app is frozen, so this check can run only
     * after someone has switched the TV back on, and that is a success, not a failure (seen on the TV 2026-12-08).
     */
    fun reportNotOff() {
        if (screenOffSinceStandby) return
        lastStandbyProblem = StandbyResult.FAILED
        nextStandbyTryAt = now() + RETRY_MS
        log("standby asked for but the screen is still on")
    }

    /** OK on the countdown. */
    fun extend() {
        timer.extend()
        hideCountdown()
    }

    /** The screen turned off: a timer or countdown from before is over. */
    fun onScreenOff() {
        screenOffSinceStandby = true
        timer.cancel()
        hideCountdown()
    }

    fun onScreenOn() {
        presence.touch()
    }

    private fun showCountdown(seconds: Int) {
        countdownShown = true
        countdown.show(seconds)
    }

    private fun hideCountdown() {
        if (countdownShown) countdown.hide()
        countdownShown = false
    }

    private fun nightStandby() {
        val t = now()
        val go = StandbyPolicy.shouldStandby(
            inWindow = config.get().screenOffNow(minuteOfDay()),
            atHomeOrDream = presence.atHomeOrDream,
            musicActive = audio.isMusicActive(),
            now = t,
            lastActivityAt = presence.lastActivityAt,
        )
        if (go && t >= nextStandbyTryAt) enter("night")
    }

    private fun enter(why: String) {
        val result = standby.enterStandby()
        if (result == StandbyResult.DONE) {
            screenOffSinceStandby = false
            lastStandbyProblem = null
            nextStandbyTryAt = now() + AFTER_DONE_MS
            log("standby ($why)")
        } else {
            lastStandbyProblem = result
            nextStandbyTryAt = now() + RETRY_MS
            log("standby ($why) did not work: $result")
        }
    }

    private fun volume() {
        val s = config.get()
        val decision = VolumeCap.decide(
            inWindow = s.quietNow(minuteOfDay()),
            muted = audio.isMuted(),
            fixed = audio.isVolumeFixed(),
            current = audio.volume(),
            max = audio.maxVolume(),
            capPercent = s.capPercent,
        )
        when (decision) {
            is VolumeDecision.Lower -> {
                if (!audio.setVolume(decision.to)) log("volume cap: could not set volume to ${decision.to}")
            }
            is VolumeDecision.Unavailable -> if (!volumeProblemLogged) {
                volumeProblemLogged = true
                log("volume cap off: ${decision.why}")
            }
            VolumeDecision.Leave -> Unit
        }
    }

    companion object {
        const val IDLE_TICK_MS = 15_000L
        const val RETRY_MS = 5 * 60_000L
        const val AFTER_DONE_MS = 30_000L
    }
}
