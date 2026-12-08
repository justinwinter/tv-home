package dev.jw.tvhome

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface

// Design tokens, in 1920x1080 px (Fable B "Spotlight", chosen 2026-12-07).
private const val TILE_W = 192
private const val TILE_H = 108
private const val TILE_RADIUS = 12f
private const val FOCUS_SCALE = 1.2f
private const val STEP_ASIDE = 28f // row-mates slide this far from the focused tile
private const val BAR_W = 56f
private const val BAR_H = 4f
private const val BAR_GAP = 16f // under the focused tile's scaled bottom edge
private const val DIM_ALPHA = 0.46f

/** Room around the row so a scaled, shadowed tile and its bar are not clipped by the list. */
const val TILE_ROOM = 48

/**
 * A 16:9 tile that is the app's own banner, edge to edge (an app with no banner gets its icon on its
 * colour). Focus is static (snappy-UI rule) and has no ring: the tile grows to 1.2 and casts a shadow, a
 * small cream bar sits under it, and every other tile in the row dims and steps 28 px aside.
 * Long-press OK or the remote's menu key opens the edit menu.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun AppTile(
    app: AppEntry,
    index: Int,
    focusedIndex: MutableIntState,
    onClick: () -> Unit,
    onMenu: () -> Unit,
    onFocus: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val u = LocalU.current
    // Read only inside the layer and draw blocks, so a focus move redraws the row and recomposes nothing.
    fun focused() = focusedIndex.intValue == index
    fun others() = focusedIndex.intValue >= 0 && !focused()
    val shape = RoundedCornerShape(TILE_RADIUS.px(u))
    val banner = remember(app.banner) { app.banner?.asImageBitmap() }
    val icon = remember(app.icon) { app.icon.asImageBitmap() }
    val fill = remember(app.color) { Brush.linearGradient(listOf(Color(app.color), Color(tileShade(app.color)))) }

    Surface(
        onClick = onClick,
        onLongClick = onMenu,
        modifier = modifier
            .size(TILE_W.px(u), TILE_H.px(u))
            .graphicsLayer {
                val on = focused()
                scaleX = if (on) FOCUS_SCALE else 1f
                scaleY = scaleX
                val at = focusedIndex.intValue
                translationX = if (at < 0 || on) 0f else STEP_ASIDE.px(u).toPx() * (if (index < at) -1f else 1f)
                shadowElevation = if (on) 32.px(u).toPx() else 0f
                ambientShadowColor = Color.Black.copy(alpha = 0.35f)
                spotShadowColor = Color.Black.copy(alpha = 0.6f)
                this.shape = shape
                clip = false
            }
            .drawBehind {
                if (focused()) {
                    // The bar: 16 px under the scaled bottom edge. Drawn in the tile's own (scaled) space.
                    val s = FOCUS_SCALE
                    val w = BAR_W.px(u).toPx() / s
                    val h = BAR_H.px(u).toPx() / s
                    drawRoundRect(
                        color = Ink,
                        topLeft = Offset((size.width - w) / 2, size.height + BAR_GAP.px(u).toPx() / s),
                        size = Size(w, h),
                        cornerRadius = CornerRadius(h / 2),
                    )
                }
            }
            .onFocusChanged {
                if (it.isFocused) {
                    focusedIndex.intValue = index
                    onFocus()
                } else if (focusedIndex.intValue == index) {
                    focusedIndex.intValue = -1
                }
            }
            .onPreviewKeyEvent {
                val menu = it.key == Key.Menu && it.type == KeyEventType.KeyDown
                if (menu) onMenu()
                menu
            },
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = Ink,
            focusedContainerColor = Color.Transparent,
            focusedContentColor = Ink,
            pressedContainerColor = Color.Transparent,
            pressedContentColor = Ink,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = 0.97f),
    ) {
        Box(
            Modifier.fillMaxSize().clip(shape).drawWithContent {
                drawContent()
                if (others()) drawRect(Scrim.copy(alpha = DIM_ALPHA))
            },
        ) {
            if (banner != null) {
                Image(
                    banner,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.Medium,
                )
            } else {
                Box(Modifier.fillMaxSize().drawBehind { drawRect(fill) })
                Image(icon, contentDescription = null, modifier = Modifier.size(56.px(u)).align(Alignment.Center))
            }
        }
    }
}
