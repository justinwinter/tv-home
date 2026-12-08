package dev.jw.tvhome

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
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
import dev.jw.tvhome.art.BuiltIns

/**
 * Long-press OK on Settings in the drawer. The only place on the TV that shows the picker's address,
 * and (with the phone page) the only place the pictures are credited.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val address = remember { NetAddress.lanIPv4(context)?.let(NetAddress::pickerUrl) }
    val close = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { close.requestFocus() } }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.width(620.dp).background(Color(0xF0181A22), RoundedCornerShape(22.dp)).padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("About", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Text(
                if (address != null) "Change the picture from your phone: $address" else "Connect the TV to Wi-Fi to change the picture from your phone.",
                fontSize = 17.sp,
                color = Color.White,
            )
            Text("Pictures", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFB8B2A8), modifier = Modifier.padding(top = 8.dp))
            // The built-ins, then any upload sent with a credit (a museum painting pushed from the Mac or a phone).
            val credited = remember { ArtController.store?.list().orEmpty().filter { !it.builtIn && it.artist.isNotEmpty() } }
            (BuiltIns.all.map { it.toItem() } + credited).forEach { art ->
                Text(
                    listOf(
                        listOf(art.title, art.artist, art.year).filter { it.isNotEmpty() }.joinToString(", "),
                        art.source, art.licence,
                    ).filter { it.isNotEmpty() }.joinToString(". ") + ".",
                    fontSize = 13.sp,
                    color = Color(0xFFDAD5CC),
                )
            }
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).focusRequester(close)) { Text("Close") }
        }
    }
}
