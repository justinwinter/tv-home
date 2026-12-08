package dev.jw.tvhome

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import android.view.Window
import kotlin.math.abs
import kotlin.math.ln

/**
 * Home-screen brightness from room light (only the home screen dims; watching stays at the
 * TV's own level). Plain Kotlin, so it can be tested on the JVM.
 */
object RoomDim {
    /** Darkest the home screen goes, in a dark room. Before this there was no dimming: always [CEILING]. */
    const val FLOOR = 0.06f
    /** The TV's own level (screen_brightness 102 of 255): a bright room gets what it had before. */
    const val CEILING = 0.40f
    const val DARK_LUX = 1f
    const val BRIGHT_LUX = 300f
    /** Changes smaller than this are not applied, so the screen never flickers between two levels. */
    const val STEP = 0.02f
    const val MIN_GAP_MS = 3_000L

    /** Brightness (0..1) for a room-light reading, on a log scale between [DARK_LUX] and [BRIGHT_LUX]. */
    fun levelFor(lux: Float): Float {
        if (lux <= DARK_LUX) return FLOOR
        if (lux >= BRIGHT_LUX) return CEILING
        val t = (ln(lux) - ln(DARK_LUX)) / (ln(BRIGHT_LUX) - ln(DARK_LUX))
        return FLOOR + (CEILING - FLOOR) * t
    }

    /** Smooths readings (a passing shadow should not dim the screen) and decides when a change is worth showing. */
    class Follower {
        private var smoothed = Float.NaN
        private var applied = Float.NaN
        private var appliedAt = 0L

        /** Returns the level to apply now, or null to leave the screen as it is. */
        fun feed(lux: Float, nowMs: Long): Float? {
            smoothed = if (smoothed.isNaN()) lux else smoothed + 0.3f * (lux - smoothed)
            val level = levelFor(smoothed)
            val first = applied.isNaN()
            if (!first && (abs(level - applied) < STEP || nowMs - appliedAt < MIN_GAP_MS)) return null
            applied = level
            appliedAt = nowMs
            return level
        }
    }
}

/** Reads the room-light sensor while Home is in front and sets this window's brightness from it. */
class RoomLight(context: Context, private val window: Window) : SensorEventListener {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val light = sensors?.getDefaultSensor(Sensor.TYPE_LIGHT)
    private var follower = RoomDim.Follower()

    fun start() {
        val sensor = light ?: return
        follower = RoomDim.Follower()
        sensors?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
    }

    /** Stops reading; the override goes with the window, so apps and inputs play at the TV's own level. */
    fun stop() {
        sensors?.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        val level = follower.feed(event.values[0], SystemClock.uptimeMillis()) ?: return
        val params = window.attributes
        params.screenBrightness = level
        window.attributes = params
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
