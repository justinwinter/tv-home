package dev.jw.tvhome

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface

/**
 * IDLE: art only. APPS: the app row. DRAWER: the app row dimmed above the second row (other apps you use).
 * MORE: the app row dimmed above the More drawer (utilities and TCL tools).
 */
enum class Phase { IDLE, APPS, DRAWER, MORE }

/** Focus handles the screen's parts share, so state changes can put focus in the right place. */
class HomeFocus {
    val root = FocusRequester()
    private val tiles = HashMap<String, FocusRequester>()
    private val items = HashMap<String, FocusRequester>()
    fun tile(pkg: String): FocusRequester = tiles.getOrPut(pkg) { FocusRequester() }
    fun item(key: String): FocusRequester = items.getOrPut(key) { FocusRequester() }
}

/** What the rows ask the screen to do. */
class HomeActions(
    val launch: (AppEntry) -> Unit,
    val menu: (AppEntry) -> Unit,
    val tileFocused: (String) -> Unit, // the focused row item's focus key
    val openDrawer: () -> Unit,
    val closeToRest: () -> Unit,
)

/** One drawer item: a line icon, or (for apps with none) the app's own icon. */
class DrawerEntry(
    val key: String,
    val label: String,
    val icon: LineIcon? = null,
    val appIcon: Bitmap? = null,
    val onMenu: (() -> Unit)? = null,
    val onClick: () -> Unit,
)

// Design tokens, in 1920x1080 px.
private const val LEFT = 68
private const val GAP = 16
private const val ROW_ONE_GAP = 20
private const val GROUP_GAP = 32
private const val ITEM_W = 160
private const val ITEM_H = 128
private const val ITEM_RADIUS = 18f
private const val ICON = 44
private const val ITEM_FOCUS_SCALE = 1.08f
private val Glass = Color(24, 20, 16).copy(alpha = 0.46f)
private val GlassLine = Ink.copy(alpha = 0.14f)

const val ROW_BOTTOM_APPS = 112
const val ROW_BOTTOM_DRAWER = 404
const val DRAWER_BOTTOM = 132

private fun pressed(event: KeyEvent, key: Key, action: () -> Unit): Boolean {
    if (event.key != key) return false
    if (event.type == KeyEventType.KeyDown) action()
    return true
}

/** The soft fall of shadow from the bottom edge: not a panel, no edge line. */
@Composable
fun Scrim(phase: Phase, modifier: Modifier = Modifier) {
    val u = LocalU.current
    val apps = remember {
        Brush.verticalGradient(
            0f to Scrim.copy(alpha = 0f), 0.62f to Scrim.copy(alpha = 0.40f), 1f to Scrim.copy(alpha = 0.66f),
        )
    }
    val drawer = remember {
        Brush.verticalGradient(
            0f to Scrim.copy(alpha = 0f), 0.54f to Scrim.copy(alpha = 0.72f), 1f to Scrim.copy(alpha = 0.86f),
        )
    }
    if (phase == Phase.IDLE) return
    val tall = phase == Phase.DRAWER || phase == Phase.MORE
    Box(
        modifier
            .fillMaxWidth()
            .height((if (tall) 760 else 460).px(u))
            .drawBehind { drawRect(if (tall) drawer else apps) },
    )
}

/** The "more below" cue: a 36x18 chevron. */
@Composable
fun MoreChevron(modifier: Modifier = Modifier) {
    val u = LocalU.current
    Canvas(modifier.size(36.px(u), 18.px(u))) {
        val s = size.width / 36f
        val path = Path().apply {
            moveTo(4f * s, 4f * s)
            lineTo(18f * s, 14f * s)
            lineTo(32f * s, 4f * s)
        }
        drawPath(
            path,
            Ink.copy(alpha = 0.55f),
            style = Stroke(2.5f * s, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

/** Arrow handling shared by every row-one item: up rests, down opens the second row, the ends stop. */
@OptIn(ExperimentalComposeUiApi::class)
private fun Modifier.rowItem(i: Int, last: Int, shown: () -> Boolean, actions: HomeActions) = this
    .focusProperties {
        canFocus = shown()
        if (i == 0) left = FocusRequester.Cancel
        if (i == last) right = FocusRequester.Cancel
    }
    .onPreviewKeyEvent {
        pressed(it, Key.DirectionUp, actions.closeToRest) || pressed(it, Key.DirectionDown, actions.openDrawer)
    }

/**
 * Row one: the banners of the streaming apps, centred, and nothing else (Search,
 * Settings, TV and More live in the second row). Jumps (no smooth scroll) via [InstantScroll].
 * Focus is Spotlight: the focused banner grows, its row-mates dim and step aside, a cream bar sits under it.
 */
@Composable
fun AppRow(
    shelf: List<AppEntry>,
    focus: HomeFocus,
    actions: HomeActions,
    shown: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    val u = LocalU.current
    val last = shelf.size - 1
    // Which tile has focus. Read only inside layer and draw blocks, so a focus move redraws and recomposes nothing.
    val focusedIndex = remember { mutableIntStateOf(-1) }
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = LEFT.px(u), end = LEFT.px(u), top = TILE_ROOM.px(u), bottom = TILE_ROOM.px(u)),
        horizontalArrangement = Arrangement.spacedBy(ROW_ONE_GAP.px(u), Alignment.CenterHorizontally),
    ) {
        itemsIndexed(shelf, key = { _, app -> app.pkg }) { i, app ->
            AppTile(
                app = app,
                index = i,
                focusedIndex = focusedIndex,
                onClick = { actions.launch(app) },
                onMenu = { actions.menu(app) },
                onFocus = { actions.tileFocused(app.pkg) },
                modifier = Modifier.focusRequester(focus.tile(app.pkg)).rowItem(i, last, shown, actions),
            )
        }
    }
}

/** A drawer row (the second row or More): groups of line-icon items, no headings, scrolling sideways if it overflows. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun DrawerRow(
    groups: List<List<DrawerEntry>>,
    focus: HomeFocus,
    shown: () -> Boolean,
    onUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val u = LocalU.current
    val flat = remember(groups) { groups.flatMapIndexed { g, list -> list.mapIndexed { i, e -> Triple(e, g > 0 && i == 0, g) } } }
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = LEFT.px(u), end = LEFT.px(u), top = TILE_ROOM.px(u), bottom = TILE_ROOM.px(u)),
        horizontalArrangement = Arrangement.spacedBy(GAP.px(u), Alignment.CenterHorizontally),
    ) {
        itemsIndexed(flat, key = { _, t -> t.first.key }) { i, (entry, startsGroup, _) ->
            Box(Modifier.padding(start = if (startsGroup) GROUP_GAP.px(u) else 0.dp)) {
                DrawerItem(
                    entry,
                    Modifier
                        .focusRequester(focus.item(entry.key))
                        .focusProperties {
                            canFocus = shown()
                            if (i == 0) left = FocusRequester.Cancel
                            if (i == flat.lastIndex) right = FocusRequester.Cancel
                            down = FocusRequester.Cancel
                        }
                        .onPreviewKeyEvent { pressed(it, Key.DirectionUp, onUp) },
                )
            }
        }
    }
}

/** An SVG-style line icon on a 24 unit grid, drawn round-capped. */
class LineIcon(vararg d: String) {
    val paths: List<Path> = d.map { PathParser().parsePathString(it).toPath() }
}

private fun circle(cx: Float, cy: Float, r: Float) =
    "M${cx - r} $cy a$r $r 0 1 0 ${2 * r} 0 a$r $r 0 1 0 ${-2 * r} 0"

private fun roundRect(x: Float, y: Float, w: Float, h: Float, r: Float) =
    "M${x + r} $y h${w - 2 * r} a$r $r 0 0 1 $r $r v${h - 2 * r} a$r $r 0 0 1 ${-r} $r " +
        "h${-(w - 2 * r)} a$r $r 0 0 1 ${-r} ${-r} v${-(h - 2 * r)} a$r $r 0 0 1 $r ${-r} z"

/** Paths from the Fable mockup (fable/home.html), plus a magnifier and a shopping bag in the same style. */
object Icons24 {
    val Search = LineIcon(circle(11f, 11f, 6.5f), "M16 16 L20.5 20.5")
    val Settings = LineIcon("M4 8h9M17 8h3M4 16h3M11 16h9", circle(15f, 8f, 2f), circle(9f, 16f, 2f))
    val Picture = LineIcon(roundRect(3f, 4f, 18f, 16f, 2f), circle(8.5f, 9.5f, 1.5f), "M3.5 17 L9 12.5 L13 16 L15.5 13.5 L20.5 18")
    val PlayStore = LineIcon("M5 8 H19 L18 20 H6 Z", "M9 8 V6.5 a3 3 0 0 1 6 0 V8")
    val Music = LineIcon("M9 18V6l10-2v12", circle(6.5f, 18f, 2.5f), circle(16.5f, 16f, 2.5f))
    val LiveTv = LineIcon(roundRect(3f, 7f, 18f, 13f, 2f), "M8 3l4 4 4-4")
    val Media = LineIcon(roundRect(7f, 9f, 10f, 12f, 1.5f), "M9.5 9V3h5v6", "M11 5.5h.01M13 5.5h.01")
    val Moon = LineIcon("M20 14.5 A8 8 0 1 1 9.5 4 a6.5 6.5 0 0 0 10.5 10.5 z")
    val Hdmi = LineIcon("M3 9h18v4l-2.5 3h-13L3 13z", "M12 19v2")
    val More = LineIcon(circle(5.5f, 12f, 1.4f), circle(12f, 12f, 1.4f), circle(18.5f, 12f, 1.4f))
    val Toggles = LineIcon(roundRect(3f, 4.5f, 18f, 6f, 3f), circle(17f, 7.5f, 1.6f), roundRect(3f, 13.5f, 18f, 6f, 3f), circle(7f, 16.5f, 1.6f))
    val TvPlus = LineIcon(roundRect(3f, 4f, 18f, 13f, 2f), "M10 8 L15 10.5 L10 13 Z", "M8 20.5h8")
    val Headphones = LineIcon("M4 16v-4a8 8 0 0 1 16 0v4", roundRect(3f, 14f, 4f, 6.5f, 1.5f), roundRect(17f, 14f, 4f, 6.5f, 1.5f))
    val Tag = LineIcon("M3.5 12.5 L12.5 3.5 H20.5 V11.5 L11.5 20.5 Z", circle(16.5f, 7.5f, 1.4f))
    val Grid = LineIcon(roundRect(4f, 4f, 7f, 7f, 1.5f), roundRect(13f, 4f, 7f, 7f, 1.5f), roundRect(4f, 13f, 7f, 7f, 1.5f), roundRect(13f, 13f, 7f, 7f, 1.5f))
}

/**
 * A 160x128 glass item. Focus is static (snappy-UI rule): the fill turns ink, the icon and label go
 * dark, it grows to 1.08 and casts a shadow. Everything is drawn from the focus flag in draw blocks,
 * so a focus move recomposes nothing.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DrawerItem(
    entry: DrawerEntry,
    modifier: Modifier,
    width: Int = ITEM_W,
    height: Int = ITEM_H,
    iconSize: Int = ICON,
    fontSize: Float = 20f,
    onFocus: (() -> Unit)? = null,
) {
    val u = LocalU.current
    val density = LocalDensity.current
    val focused = remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(ITEM_RADIUS.px(u))
    val measurer = rememberTextMeasurer()
    val label = remember(entry.label, u, density, width, fontSize) {
        val style = TextStyle(fontSize = (fontSize * u).sp, fontWeight = FontWeight.Medium)
        measurer.measure(
            entry.label,
            style,
            overflow = TextOverflow.Ellipsis,
            maxLines = 1,
            constraints = Constraints(maxWidth = with(density) { (width - 8).px(u).roundToPx() }),
        )
    }
    val appIcon = remember(entry.appIcon) { entry.appIcon?.asImageBitmap() }

    Surface(
        onClick = entry.onClick,
        onLongClick = entry.onMenu,
        modifier = modifier
            .size(width.px(u), height.px(u))
            .semantics { contentDescription = entry.label }
            .graphicsLayer {
                val f = if (focused.value) 1f else 0f
                scaleX = 1f + (ITEM_FOCUS_SCALE - 1f) * f
                scaleY = scaleX
                shadowElevation = 22.px(u).toPx() * f
                ambientShadowColor = Color.Black.copy(alpha = 0.3f)
                spotShadowColor = Color.Black.copy(alpha = 0.5f)
                this.shape = shape
                clip = false
            }
            .drawBehind {
                val on = focused.value
                val radius = CornerRadius(ITEM_RADIUS.px(u).toPx())
                drawRoundRect(if (on) Ink else Glass, cornerRadius = radius)
                if (!on) {
                    val half = 0.5f * (size.width / width)
                    drawRoundRect(
                        GlassLine,
                        topLeft = Offset(half, half),
                        size = Size(size.width - 2 * half, size.height - 2 * half),
                        cornerRadius = CornerRadius(radius.x - half),
                        style = Stroke(size.width / width),
                    )
                }
                val color = if (on) InkOnFocus else Ink
                val iconPx = iconSize.px(u).toPx()
                val gap = (if (height < ITEM_H) 8 else 12).px(u).toPx()
                val total = iconPx + gap + label.size.height
                val top = (size.height - total) / 2
                val left = (size.width - iconPx) / 2
                entry.icon?.let { icon ->
                    val scale = iconPx / 24f
                    withTransform({
                        translate(left, top)
                        scale(scale, scale, pivot = Offset.Zero)
                    }) {
                        icon.paths.forEach {
                            drawPath(it, color, style = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }
                    }
                }
                appIcon?.let {
                    drawImage(
                        it,
                        dstOffset = IntOffset(left.toInt(), top.toInt()),
                        dstSize = IntSize(iconPx.toInt(), iconPx.toInt()),
                        filterQuality = FilterQuality.Medium,
                    )
                }
                drawText(
                    label,
                    color = if (on) InkOnFocus else Ink.copy(alpha = 0.62f),
                    topLeft = Offset((size.width - label.size.width) / 2, top + iconPx + gap),
                )
            }
            .onFocusChanged {
                focused.value = it.isFocused
                if (it.isFocused) onFocus?.invoke()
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
    ) {}
}
