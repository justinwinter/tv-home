package dev.jw.tvhome.night

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.content.ContextCompat
import java.time.LocalTime

/** The settings on the TV: the phone page writes them, the keeper reads them. */
class PrefsNightConfig(context: Context) : NightConfig {
    private val prefs = context.applicationContext.getSharedPreferences("night", Context.MODE_PRIVATE)

    override fun get(): NightSettings {
        val d = NightSettings()
        return NightSettings(
            offStart = prefs.getInt("offStart", d.offStart),
            offEnd = prefs.getInt("offEnd", d.offEnd),
            quietStart = prefs.getInt("quietStart", d.quietStart),
            quietEnd = prefs.getInt("quietEnd", d.quietEnd),
            capPercent = prefs.getInt("cap", d.capPercent),
        )
    }

    override fun set(settings: NightSettings) {
        prefs.edit()
            .putInt("offStart", settings.offStart).putInt("offEnd", settings.offEnd)
            .putInt("quietStart", settings.quietStart).putInt("quietEnd", settings.quietEnd)
            .putInt("cap", settings.capPercent).apply()
    }
}

private class PrefsDeadline(context: Context) : DeadlineStore {
    private val prefs = context.applicationContext.getSharedPreferences("night", Context.MODE_PRIVATE)
    override fun load(): Long? = prefs.getLong("sleepDeadline", 0L).takeIf { it > 0 }
    override fun save(deadline: Long?) {
        prefs.edit().apply { if (deadline == null) remove("sleepDeadline") else putLong("sleepDeadline", deadline) }.apply()
    }
}

/** STREAM_MUSIC: on this TV the volume keys, the on-screen volume and `media volume` all move this stream. */
private class AudioManagerPort(context: Context) : AudioPort {
    private val audio = context.getSystemService(AudioManager::class.java)
    override fun isMusicActive() = audio.isMusicActive
    override fun isMuted() = audio.isStreamMute(AudioManager.STREAM_MUSIC)
    override fun isVolumeFixed() = audio.isVolumeFixed
    override fun maxVolume() = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    override fun volume() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
    override fun setVolume(index: Int): Boolean = runCatching {
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0) // no flags: no volume bar pops up
        true
    }.getOrDefault(false)
}

/**
 * Hosts the [NightKeeper] for the launcher process. Started by Home and by the key service, whichever comes
 * first; the key service ([dev.jw.tvhome.KeyService]) supplies standby and the countdown, because only an
 * accessibility service can lock the screen and draw over an app without a special permission.
 */
object Night {
    private const val TAG = "Night"
    private const val VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION" // the broadcast AudioService sends

    /** Set by the key service while it is connected. */
    @Volatile var standbyHook: StandbyPort? = null

    /** Set by the key service while it is connected. */
    @Volatile var countdownHook: CountdownPort? = null

    private val main = Handler(Looper.getMainLooper())
    private var keeper: NightKeeper? = null
    private lateinit var appContext: Context
    private lateinit var config: PrefsNightConfig

    val settings: NightConfig get() = config

    @Synchronized
    fun start(context: Context): NightKeeper {
        keeper?.let { return it }
        val app = context.applicationContext
        appContext = app
        config = PrefsNightConfig(app)
        val power = app.getSystemService(PowerManager::class.java)
        val standby = StandbyPort {
            val hook = standbyHook
            val result = hook?.enterStandby() ?: StandbyResult.UNAVAILABLE
            if (result == StandbyResult.DONE) main.postDelayed({ checkScreenOff(power) }, SCREEN_OFF_CHECK_MS)
            result
        }
        val countdown = object : CountdownPort {
            override fun show(secondsLeft: Int) { countdownHook?.show(secondsLeft) }
            override fun hide() { countdownHook?.hide() }
        }
        val now = { System.currentTimeMillis() }
        val k = NightKeeper(
            config = config,
            now = now,
            minuteOfDay = { LocalTime.now().let { it.hour * 60 + it.minute } },
            presence = Presence(now),
            timer = SleepTimer(now, PrefsDeadline(app)),
            audio = AudioManagerPort(app),
            standby = standby,
            countdown = countdown,
            log = { Log.i(TAG, it) },
        )
        keeper = k
        ContextCompat.registerReceiver(app, receiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(VOLUME_CHANGED)
        }, ContextCompat.RECEIVER_NOT_EXPORTED) // the system's broadcasts (uid 1000) still arrive
        scheduleTick(0)
        return k
    }

    fun keeper(): NightKeeper? = keeper

    private fun checkScreenOff(power: PowerManager) {
        // A lock-screen request that leaves the screen on is not standby: say so instead of pretending.
        if (power.isInteractive) keeper?.reportNotOff()
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val k = keeper ?: return
            when (intent.action) {
                Intent.ACTION_SCREEN_ON -> k.onScreenOn()
                Intent.ACTION_SCREEN_OFF -> k.onScreenOff()
                VOLUME_CHANGED -> if (intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1) == AudioManager.STREAM_MUSIC) k.onVolumeChanged()
            }
        }
    }

    private val tick = Runnable { runTick() }

    private fun runTick() {
        val k = keeper ?: return
        val next = runCatching { k.tick() }.getOrElse {
            Log.w(TAG, "tick failed", it)
            NightKeeper.IDLE_TICK_MS
        }
        scheduleTick(next)
    }

    /** Public so the settings page and the timer picker can make the next tick happen now. */
    fun tickSoon() = scheduleTick(0)

    private fun scheduleTick(delay: Long) {
        main.removeCallbacks(tick)
        main.postDelayed(tick, delay)
    }

    private const val SCREEN_OFF_CHECK_MS = 4_000L
}
