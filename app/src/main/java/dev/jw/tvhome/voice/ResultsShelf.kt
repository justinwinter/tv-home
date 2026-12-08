package dev.jw.tvhome.voice

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.jw.tvhome.Ink
import dev.jw.tvhome.LocalU
import dev.jw.tvhome.Scrim
import dev.jw.tvhome.px
import dev.jw.tvhome.search.SearchResult
import dev.jw.tvhome.search.WatchOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Design px at 1920x1080, like Home (LocalU turns them into dp).
private const val POSTER_W = 220
private const val POSTER_H = 330
private const val POSTER_GAP = 30
private const val RADIUS = 14f
private const val BADGE_W = 96
private const val BADGE_H = 54
private const val CHIP_W = 176
private const val CHIP_H = 99
private const val FOCUS_SCALE = 1.08f

/** An image from [Images], loaded off the main thread; null until it arrives (or if it never does). */
@Composable
fun rememberImage(url: String?, width: Int): ImageBitmap? {
    val context = LocalContext.current
    var image by remember(url) { mutableStateOf(url?.let(Images::cached)?.asImageBitmap()) }
    LaunchedEffect(url) {
        if (url != null && image == null) {
            image = withContext(Dispatchers.IO) { Images.load(context.cacheDir, url, width) }?.asImageBitmap()
        }
    }
    return image
}

/**
 * The focused result's backdrop, full screen, under a warm scrim that is darkest where the text sits.
 * The previous picture stays until the next one has loaded, so focus moves never flash.
 */
@Composable
fun Backdrop(url: String?) {
    val image = rememberImage(url, 1440)
    var shown by remember { mutableStateOf<ImageBitmap?>(null) }
    if (image != null && image !== shown) shown = image
    Box(Modifier.fillMaxSize().background(Scrim)) {
        shown?.let {
            Image(it, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop, filterQuality = FilterQuality.Low)
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(0f to Scrim.copy(alpha = 0.95f), 0.5f to Scrim.copy(alpha = 0.72f), 1f to Scrim.copy(alpha = 0.4f)),
            ),
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to Scrim.copy(alpha = 0.9f))))
    }
}

/**
 * Results as a shelf of posters. The focused one's title, details and the apps that have it sit above
 * the shelf; OK on a poster plays it in the first app, Up reaches the other apps.
 */
@Composable
fun ResultsShelf(
    results: List<SearchResult>,
    first: FocusRequester,
    badge: (WatchOption) -> ImageBitmap?,
    onOpen: (WatchOption) -> Unit,
    onBackdrop: (String?) -> Unit,
) {
    val u = LocalU.current
    var focused by remember(results) { mutableIntStateOf(0) }
    val posters = remember(results) { List(results.size) { if (it == 0) first else FocusRequester() } }
    val firstChip = remember(results) { FocusRequester() }
    val current = results[focused.coerceIn(results.indices)]
    LaunchedEffect(current) { onBackdrop(current.backdrop ?: results.firstNotNullOfOrNull { it.backdrop }) }

    Column(Modifier.fillMaxWidth()) {
        Text(current.title, color = Ink, fontSize = 30.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(6.px(u)))
        val detail = if (current.opensShow) "${current.detail} (opens the show)" else current.detail
        Text(detail, color = Ink.copy(alpha = 0.75f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(24.px(u)))
        Box(Modifier.height((CHIP_H + 20).px(u)), contentAlignment = Alignment.CenterStart) {
            if (current.options.isEmpty()) {
                Text("Not in your apps", color = Ink.copy(alpha = 0.6f), fontSize = 14.sp)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(22.px(u)), verticalAlignment = Alignment.CenterVertically) {
                    current.options.forEachIndexed { i, option ->
                        AppChip(
                            option = option,
                            image = badge(option),
                            onClick = { onOpen(option) },
                            modifier = (if (i == 0) Modifier.focusRequester(firstChip) else Modifier)
                                .focusProperties { down = posters[focused] },
                        )
                    }
                    val hint = if (current.options.size > 1) "OK plays in ${current.options[0].app.label}. Up for the others." else "OK plays in ${current.options[0].app.label}"
                    Text(hint, color = Ink.copy(alpha = 0.55f), fontSize = 12.sp, modifier = Modifier.padding(start = 8.px(u)))
                }
            }
        }
        Spacer(Modifier.height(12.px(u)))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 24.px(u), bottom = 6.px(u)), // the bottom is the caption, which never scales
            horizontalArrangement = Arrangement.spacedBy(POSTER_GAP.px(u)),
        ) {
            Spacer(Modifier.width(4.px(u)))
            results.forEachIndexed { i, result ->
                Poster(
                    result = result,
                    badge = result.options.firstOrNull()?.let(badge),
                    onClick = { result.options.firstOrNull()?.let(onOpen) },
                    onFocus = { focused = i },
                    modifier = Modifier
                        .focusRequester(posters[i])
                        .focusProperties { if (result.options.isNotEmpty()) up = firstChip },
                )
            }
            Spacer(Modifier.width(24.px(u)))
        }
    }
}

/** A 3 px dark gap and a 3 px light ring just outside a focused tile, as on Home. */
private fun Modifier.ring(focused: MutableState<Boolean>, radius: Float, u: Float): Modifier = drawBehind {
    if (!focused.value) return@drawBehind
    val w = 3f.px(u).toPx()
    val r = radius.px(u).toPx()
    fun outline(color: Color, from: Float) {
        val mid = from + w / 2
        drawRoundRect(color, Offset(-mid, -mid), Size(size.width + 2 * mid, size.height + 2 * mid), CornerRadius(r + mid), style = Stroke(w))
    }
    outline(Color.Black.copy(alpha = 0.35f), 0f)
    outline(Ink, w)
}

/** Focus is static (snappy-UI rule): a scale step, the ring and a shadow; nothing animates. */
private fun Modifier.lift(focused: MutableState<Boolean>, u: Float, shape: RoundedCornerShape): Modifier = graphicsLayer {
    val f = if (focused.value) 1f else 0f
    scaleX = 1f + (FOCUS_SCALE - 1f) * f
    scaleY = scaleX
    shadowElevation = 22f.px(u).toPx() * f
    this.shape = shape
    clip = false
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun Poster(result: SearchResult, badge: ImageBitmap?, onClick: () -> Unit, onFocus: () -> Unit, modifier: Modifier) {
    val u = LocalU.current
    val focused = remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(RADIUS.px(u))
    val image = rememberImage(result.poster, POSTER_W)
    val playable = result.options.isNotEmpty()
    Column(Modifier.width(POSTER_W.px(u))) {
        Surface(
            onClick = onClick,
            modifier = modifier
                .size(POSTER_W.px(u), POSTER_H.px(u))
                .lift(focused, u, shape)
                .ring(focused, RADIUS, u)
                .onFocusChanged {
                    focused.value = it.isFocused
                    if (it.isFocused) onFocus()
                },
            shape = ClickableSurfaceDefaults.shape(shape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.White.copy(alpha = 0.08f),
                focusedContainerColor = Color.White.copy(alpha = 0.08f),
                pressedContainerColor = Color.White.copy(alpha = 0.08f),
                contentColor = Ink,
                focusedContentColor = Ink,
                pressedContentColor = Ink,
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = 0.97f),
        ) {
            Box(Modifier.fillMaxSize().clip(shape).alpha(if (playable) 1f else 0.45f)) {
                if (image != null) {
                    Image(image, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop, filterQuality = FilterQuality.Medium)
                } else {
                    Text(
                        result.title,
                        color = Ink.copy(alpha = 0.85f),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 4,
                        modifier = Modifier.align(Alignment.Center).padding(12.px(u)),
                    )
                }
                if (badge != null) {
                    Image(
                        badge,
                        contentDescription = null,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.px(u))
                            .size(BADGE_W.px(u), BADGE_H.px(u))
                            .clip(RoundedCornerShape(6.px(u))),
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.Medium,
                    )
                }
            }
        }
        // Clear of the focused poster, which grows by (FOCUS_SCALE - 1) / 2 of its height downwards.
        Spacer(Modifier.height(30.px(u)))
        Text(caption(result), color = Ink.copy(alpha = 0.7f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** "S2 · E3" for an episode, otherwise the year or kind line. */
private fun caption(result: SearchResult): String {
    val parts = result.detail.split(" · ")
    if (parts.size >= 2 && parts[0].startsWith("Season ") && parts[1].startsWith("Episode ")) {
        return "S${parts[0].removePrefix("Season ")} · E${parts[1].removePrefix("Episode ")}"
    }
    return result.detail
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun AppChip(option: WatchOption, image: ImageBitmap?, onClick: () -> Unit, modifier: Modifier) {
    val u = LocalU.current
    val focused = remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.px(u))
    Surface(
        onClick = onClick,
        modifier = modifier
            .size(CHIP_W.px(u), CHIP_H.px(u))
            .lift(focused, u, shape)
            .ring(focused, 10f, u)
            .onFocusChanged { focused.value = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.12f),
            focusedContainerColor = Color.White.copy(alpha = 0.12f),
            pressedContainerColor = Color.White.copy(alpha = 0.12f),
            contentColor = Ink,
            focusedContentColor = Ink,
            pressedContentColor = Ink,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = 0.97f),
    ) {
        Box(Modifier.fillMaxSize().clip(shape), contentAlignment = Alignment.Center) {
            if (image != null) {
                Image(image, contentDescription = option.app.label, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop, filterQuality = FilterQuality.Medium)
            } else {
                Text(option.app.label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
