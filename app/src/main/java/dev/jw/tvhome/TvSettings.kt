package dev.jw.tvhome

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log

/**
 * Opens the TV's picture settings (on this TCL: com.android.tv.settings/com.tcl.settings.PictureActivity,
 * which answers ACTION_DISPLAY_SETTINGS), or the main Settings screen if nothing answers that.
 */
fun openTvSettings(context: Context) {
    for (action in listOf(Settings.ACTION_DISPLAY_SETTINGS, Settings.ACTION_SETTINGS)) {
        try {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (e: ActivityNotFoundException) {
            Log.w("tvhome", "no activity for $action", e)
        }
    }
}
