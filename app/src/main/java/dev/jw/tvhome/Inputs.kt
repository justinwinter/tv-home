package dev.jw.tvhome

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager

data class HdmiInput(val id: String, val label: String)

/** HDMI inputs only; CEC child devices (parentId != null) are skipped to avoid duplicates. */
fun loadHdmiInputs(context: Context): List<HdmiInput> {
    val manager = context.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager ?: return emptyList()
    return manager.tvInputList
        .filter { it.type == TvInputInfo.TYPE_HDMI && it.parentId == null }
        .map { info ->
            val label = (info.loadCustomLabel(context) ?: info.loadLabel(context))?.toString()
            HdmiInput(info.id, label?.takeIf { it.isNotBlank() } ?: info.id)
        }
        .sortedBy { it.label }
}

fun launchInput(context: Context, input: HdmiInput) {
    val uri = TvContract.buildChannelUriForPassthroughInput(input.id)
    val view = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    // This explicit TCL component is the intent that works on the target TV.
    val tcl = Intent(view).setComponent(ComponentName("com.tcl.tv", "com.tcl.player.TVActivity"))
    try {
        context.startActivity(tcl)
    } catch (_: ActivityNotFoundException) {
        context.startActivity(view)
    } catch (_: SecurityException) {
        context.startActivity(view)
    }
}
