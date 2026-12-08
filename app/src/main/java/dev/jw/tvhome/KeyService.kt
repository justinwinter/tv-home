package dev.jw.tvhome

import android.accessibilityservice.AccessibilityService
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import dev.jw.tvhome.night.Night
import dev.jw.tvhome.night.SleepOverlay
import dev.jw.tvhome.night.StandbyPort
import dev.jw.tvhome.night.StandbyResult

/**
 * Key-only accessibility helper: opens the app for a remote app button, anywhere on the TV, including the
 * YouTube button, which no window receives. Every other key passes through, except OK while the sleep-timer
 * countdown shows (that adds 15 minutes). It also does the two things only an accessibility service can do
 * without a special permission: put the TV to standby (lock-screen action) and draw the countdown overlay.
 * It asks for no event types, so it never sees screen content.
 */
class KeyService : AccessibilityService() {
    private var overlay: SleepOverlay? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        val shown = SleepOverlay(this)
        overlay = shown
        Night.countdownHook = shown
        Night.standbyHook = StandbyPort {
            if (performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)) StandbyResult.DONE else StandbyResult.FAILED
        }
        Night.start(applicationContext)
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode in OK_KEYS && Night.keeper()?.countdownShown == true) {
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) {
                Night.keeper()?.extend()
                Night.tickSoon()
            }
            return true
        }
        val pkg = RemoteButtons.APPS[event.keyCode] ?: return false
        if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) {
            AppRepository(applicationContext).launch(pkg)
        }
        return true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        overlay?.hide()
        overlay = null
        Night.countdownHook = null
        Night.standbyHook = null
        return super.onUnbind(intent)
    }

    private companion object {
        val OK_KEYS = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)
    }
}
