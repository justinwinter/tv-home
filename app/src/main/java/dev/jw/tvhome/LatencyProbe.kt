package dev.jw.tvhome

import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.FrameMetrics
import android.view.KeyEvent
import android.view.Window

/**
 * Key-to-pixel timing, measured inside the app so no key is dropped. Off unless turned on with
 *   adb shell setprop log.tag.tvhome-latency DEBUG   (then go Home again)
 * For each D-pad/OK press it logs, against the key's own eventTime (when `input` or the remote
 * driver created it): dispatch = when the key reached this window, frame = when the first frame drawn
 * after it finished, frames = frames drawn within 500 ms of the key, slowest = the slowest of those.
 * A key that draws nothing is logged as "frame=none", not dropped.
 */
class LatencyProbe private constructor(private val window: Window) {

    private val thread = HandlerThread(TAG).apply { start() }
    private val handler = Handler(thread.looper)
    private val tracker = KeyFrameTracker()

    private val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
        tracker.frame(
            metrics.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP),
            metrics.getMetric(FrameMetrics.TOTAL_DURATION),
        )
    }

    private fun onKey(event: KeyEvent) {
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount != 0 || event.keyCode !in KEYS) return
        val (previous, number) = tracker.key(event.keyCode, event.eventTime, SystemClock.uptimeMillis())
        previous?.let(::log)
        handler.postDelayed({ tracker.close(number)?.let(::log) }, 1000)
    }

    private fun log(r: KeyFrameTracker.Report) {
        Log.d(TAG, "key=${r.code} event=${r.eventMs} dispatch=${r.dispatchMs} frame=${r.firstFrameMs ?: "none"} frames=${r.frames} slowest=${r.slowestFrameMs}")
    }

    private fun stop() {
        runCatching { window.removeOnFrameMetricsAvailableListener(listener) }
        thread.quitSafely()
    }

    companion object {
        const val TAG = "tvhome-latency"
        private val KEYS = setOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
        )

        private var active: LatencyProbe? = null

        /** Starts or stops the probe for this window, depending on the log tag. */
        fun sync(window: Window) {
            val wanted = Log.isLoggable(TAG, Log.DEBUG)
            if (wanted && active == null) {
                active = LatencyProbe(window).also {
                    window.addOnFrameMetricsAvailableListener(it.listener, it.handler)
                    Log.d(TAG, "probe on")
                }
            } else if (!wanted && active != null) {
                active?.stop()
                active = null
            }
        }

        fun onKey(event: KeyEvent) {
            active?.onKey(event)
        }
    }
}
