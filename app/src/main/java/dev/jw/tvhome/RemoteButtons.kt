package dev.jw.tvhome

import android.view.KeyEvent

/**
 * The TCL remote's app buttons (keycodes from the TCL G08 notes in
 * github.com/Gathin23/cleanyourtv, examples/tcl-g08-us-google-tv).
 * With the stock Google TV home disabled nothing answers them, so this app does.
 */
object RemoteButtons {
    val APPS: Map<Int, String> = mapOf(
        4062 to "com.netflix.ninja",
        4099 to "com.amazon.amazonvideo.livingroom",
        // A "global" key Android only ever sent to the stock home; KeyService catches it.
        KeyEvent.KEYCODE_BUTTON_3 to "com.google.android.youtube.tv",
    )

    /** The remote's mic / search button, however the TV reports it. Opens our voice search. */
    val MIC: Set<Int> = setOf(KeyEvent.KEYCODE_SEARCH, KeyEvent.KEYCODE_VOICE_ASSIST, KeyEvent.KEYCODE_ASSIST)

    /**
     * The remote's Settings (gear) button. The stock Google TV home used to answer it with its
     * quick-settings panel; with that home disabled nothing did. Opens the TV's picture settings.
     */
    val SETTINGS: Set<Int> = setOf(KeyEvent.KEYCODE_SETTINGS)
}

