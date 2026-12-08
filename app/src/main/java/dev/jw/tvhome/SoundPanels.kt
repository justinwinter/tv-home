package dev.jw.tvhome

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Button
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import dev.jw.tvhome.night.AirPlayStatus
import dev.jw.tvhome.night.AirPlayText
import dev.jw.tvhome.night.BluetoothView
import dev.jw.tvhome.night.Night
import dev.jw.tvhome.night.SLEEP_CHOICES
import dev.jw.tvhome.night.SleepTimer
import dev.jw.tvhome.night.SoundPanel
import dev.jw.tvhome.night.SoundSources
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val PanelColor = Color(0xF0181A22)
private val Quiet = Color(0xFFB8B2A8)

/** The sleep-timer picker: 15 to 120 minutes, or Off. The timer itself lives in [Night], not here. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SleepDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val keeper = remember { Night.start(context) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    val status = when (val s = keeper.timer.state()) {
        is SleepTimer.State.Counting -> "The TV will sleep in ${(s.secondsLeft + 59) / 60} min"
        is SleepTimer.State.Warning -> "The TV will sleep in under a minute"
        else -> "Off"
    }
    fun pick(minutes: Int?) {
        if (minutes == null) keeper.timer.cancel() else keeper.timer.start(minutes)
        Night.tickSoon()
        onDismiss()
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.width(420.dp).background(PanelColor, RoundedCornerShape(22.dp)).padding(24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Sleep timer", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Text(status, fontSize = 15.sp, color = Quiet)
            if (Night.standbyHook == null) {
                Text("The remote-button helper is off, so the TV cannot be put to sleep from here.", fontSize = 14.sp, color = Color(0xFFE0A070))
            }
            SLEEP_CHOICES.chunked(3).forEachIndexed { row, minutes ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    minutes.forEachIndexed { i, m ->
                        Button(
                            onClick = { pick(m) },
                            modifier = Modifier.weight(1f).then(if (row == 0 && i == 0) Modifier.focusRequester(first) else Modifier),
                        ) { Text("$m min") }
                    }
                }
            }
            Button(onClick = { pick(null) }, modifier = Modifier.fillMaxWidth()) { Text("Off") }
        }
    }
}

/** Headphones & AirPlay: where sound goes now, the paired audio devices, and the TV's AirPlay receiver (read only). */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SoundDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var route by remember { mutableStateOf("...") }
    var bluetooth by remember { mutableStateOf<BluetoothView?>(null) }
    var airPlay by remember { mutableStateOf<AirPlayStatus?>(null) }
    val close = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { close.requestFocus() }
        route = withContext(Dispatchers.Default) { SoundSources.route(context) }
        bluetooth = withContext(Dispatchers.Default) { SoundSources.bluetooth(context) }
        airPlay = SoundSources.airPlay(context)
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.width(620.dp).background(PanelColor, RoundedCornerShape(22.dp)).padding(28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Headphones & AirPlay", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Text("Sound plays on: $route", fontSize = 17.sp, color = Color.White)

            Text("Bluetooth", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Quiet, modifier = Modifier.padding(top = 8.dp))
            when (val b = bluetooth) {
                null -> Text("Looking...", fontSize = 15.sp, color = Quiet)
                BluetoothView.NoPermission -> Text("Bluetooth access is not granted to this app, so paired devices cannot be listed.", fontSize = 15.sp, color = Color(0xFFE0A070))
                BluetoothView.Off -> Text("Bluetooth is off.", fontSize = 15.sp, color = Quiet)
                BluetoothView.Missing -> Text("This TV has no Bluetooth.", fontSize = 15.sp, color = Quiet)
                is BluetoothView.Devices -> {
                    val rows = SoundPanel.audioDevices(b.rows)
                    if (rows.isEmpty()) Text("No paired headphones or speakers.", fontSize = 15.sp, color = Quiet)
                    rows.forEach { d ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(d.name, fontSize = 17.sp, color = Color.White)
                            Text(if (d.connected) "Connected" else "Paired", fontSize = 15.sp, color = if (d.connected) Color(0xFFBFD8B0) else Quiet)
                        }
                    }
                    Text(
                        "Android does not let an app connect or disconnect Bluetooth audio, so use the TV's Bluetooth settings for that.",
                        fontSize = 13.sp, color = Quiet,
                    )
                }
            }

            Text("AirPlay", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Quiet, modifier = Modifier.padding(top = 8.dp))
            val a = airPlay
            Text(if (a == null) "Looking..." else AirPlayText.headline(a), fontSize = 17.sp, color = Color.White)

            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SoundSources.bluetoothSettingsIntent(context)?.let { intent ->
                    Button(onClick = { startSettings(context, intent); onDismiss() }, modifier = Modifier.weight(1f)) { Text("Bluetooth settings") }
                }
                Button(onClick = onDismiss, modifier = Modifier.weight(1f).focusRequester(close)) { Text("Close") }
            }
        }
    }
}

private fun startSettings(context: Context, intent: android.content.Intent) {
    runCatching { context.startActivity(intent) }
}
