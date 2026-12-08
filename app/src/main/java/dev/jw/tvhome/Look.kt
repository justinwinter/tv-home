package dev.jw.tvhome

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Option 1 ("Fable") tokens. The design is drawn at 1920x1080 px; [LocalU] turns those px into dp. */
val Ink = Color(0xFFFFFAF2)
val InkOnFocus = Color(0xFF1E1A16)
val Scrim = Color(14, 10, 6)

/** dp per design px: 0.5 on the TV (960x540 dp), so a 184 px tile is 92 dp. */
val LocalU = compositionLocalOf { 0.5f }

fun Float.px(u: Float): Dp = (this * u).dp
fun Int.px(u: Float): Dp = (this * u).dp
