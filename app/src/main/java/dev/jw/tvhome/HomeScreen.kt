package dev.jw.tvhome

import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.IntState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme
import dev.jw.tvhome.night.Night
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import android.view.KeyEvent as AndroidKey

/** A request from the activity: show this phase (seq changes on every request). */
data class HomeEvent(val seq: Int, val phase: Phase)

private sealed interface Target {
    data object Root : Target
    data object FirstTile : Target
    data object FirstItem : Target
    data object FirstMore : Target
    data class Item(val key: String) : Target // an item in the second row
    data class Tile(val pkg: String) : Target
    data class App(val pkg: String) : Target // a row app wherever it now lives (row or drawer)
}

private class FocusAsk(val seq: Int, val target: Target)

/** Any D-pad or OK press wakes the screen from IDLE. */
private val WAKE_KEYS = setOf(
    AndroidKey.KEYCODE_DPAD_UP,
    AndroidKey.KEYCODE_DPAD_DOWN,
    AndroidKey.KEYCODE_DPAD_LEFT,
    AndroidKey.KEYCODE_DPAD_RIGHT,
    AndroidKey.KEYCODE_DPAD_CENTER,
    AndroidKey.KEYCODE_ENTER,
    AndroidKey.KEYCODE_NUMPAD_ENTER,
)
private const val NO_KEY = -1

/** Per-press bookkeeping kept out of Compose state, so a key press never recomposes the screen. */
private class KeyState {
    var lastPressAt = 0L
    var swallow = NO_KEY
    var lastTile: String? = null
}

/** Lists jump to the focused item instead of scrolling smoothly: remote presses never animate. */
@OptIn(ExperimentalFoundationApi::class)
private val InstantScroll = object : BringIntoViewSpec {
    override val scrollAnimationSpec: AnimationSpec<Float> = snap()

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val trailing = offset + size
        return when {
            offset >= 0 && trailing <= containerSize -> 0f
            offset < 0 && trailing > containerSize -> 0f
            kotlin.math.abs(offset) < kotlin.math.abs(trailing - containerSize) -> offset
            else -> trailing - containerSize
        }
    }
}
private const val IDLE_AFTER_MS = 2 * 60_000L
private const val MORE_KEY = HomeNav.MORE

/** The plain line icon each utility gets in the More drawer, so no stock icon shows there. */
private fun utilityIcon(pkg: String): LineIcon = when (pkg) {
    Favorites.QUICK_PANEL -> Icons24.Toggles
    Favorites.MEDIA -> Icons24.Media
    Favorites.PLAY_STORE -> Icons24.PlayStore
    "com.tcl.tv.plus" -> Icons24.TvPlus
    "com.tcl.t_solo" -> Icons24.Headphones
    "com.tcl.exhibit" -> Icons24.Tag
    else -> Icons24.Grid
}

/**
 * Home, option 1 ("Fable"). IDLE: the painting only. APPS: your streaming apps as banner tiles, then
 * plain Search, Settings, TV and More tiles, over a soft scrim. DRAWER (down): the row dims and moves up,
 * and Picture, any other apps you use and the HDMI inputs show below. MORE (the More tile): the same, with
 * the utilities and TCL tools below instead. Every state change is instant.
 */
@Composable
fun HomeScreen(repository: AppRepository, refreshTick: IntState, homeEvent: State<HomeEvent>, resumed: State<Boolean>) {
    val context = LocalContext.current
    val tick = refreshTick.intValue
    var storedFavorites by remember { mutableStateOf(repository.loadFavorites()) }
    var apps by remember { mutableStateOf(emptyList<AppEntry>()) }
    var inputs by remember { mutableStateOf(emptyList<HdmiInput>()) }
    LaunchedEffect(tick) {
        val loaded = withContext(Dispatchers.Default) { repository.loadApps() }
        // New installs join the end of the row so they are easy to find.
        val added = withContext(Dispatchers.Default) { repository.takeNewFavorites(loaded) }
            .filter { it !in storedFavorites }
        if (added.isNotEmpty()) {
            storedFavorites = storedFavorites + added
            repository.saveFavorites(storedFavorites)
        }
        apps = loaded
        inputs = withContext(Dispatchers.Default) { loadHdmiInputs(context) }
    }
    var menuFor by remember { mutableStateOf<AppEntry?>(null) }
    var aboutOpen by remember { mutableStateOf(false) }
    var sleepOpen by remember { mutableStateOf(false) }
    var soundOpen by remember { mutableStateOf(false) }
    var phase by remember { mutableStateOf(Phase.IDLE) }
    val keys = remember { KeyState() }
    // Row one's order follows how often each app is opened (see UsageRanking); the saved order is the fallback.
    val ranker = remember { RowOrder(AndroidUsage(context), PrefsRankStore(context)) { System.currentTimeMillis() } }
    var rankTick by remember { mutableIntStateOf(0) }
    // Once a day, and only while the user is not on the row, the order catches up with usage.
    LaunchedEffect(tick, phase == Phase.IDLE) {
        val base = storedFavorites
        val onRow = phase != Phase.IDLE && keys.lastTile != null
        val before = ranker.current(base)
        val after = withContext(Dispatchers.Default) { ranker.refresh(base, onRow) }
        if (after != before) rankTick++
    }
    var focusAsk by remember { mutableStateOf(FocusAsk(0, Target.Root)) }
    val focus = remember { HomeFocus() }
    val artId by ArtController.current.collectAsState()
    // The old picture stays up until the new one is decoded; a change from the phone shows within a second.
    var wallpaper by remember { mutableStateOf<ImageBitmap?>(Wallpaper.peek()) }
    val matColor by ArtController.matColor.collectAsState()
    LaunchedEffect(artId, matColor) { wallpaper = Wallpaper.get(context, artId, matColor) }

    val byPkg = apps.associateBy { it.pkg }
    val shelf = remember(storedFavorites, rankTick, apps) { ranker.current(storedFavorites).mapNotNull { byPkg[it] } }
    val currentShelf by rememberUpdatedState(shelf)

    fun ask(target: Target) {
        focusAsk = FocusAsk(focusAsk.seq + 1, target)
    }

    fun go(next: Phase, target: Target) {
        if (next == Phase.IDLE) keys.lastTile = null
        phase = next
        ask(target)
    }

    val split = remember(apps, storedFavorites) { Favorites.split(apps, storedFavorites.toSet()) { it.pkg } }
    val hasLiveTv = apps.any { it.pkg == Favorites.LIVE_TV }

    fun appEntry(app: AppEntry, line: LineIcon?) = DrawerEntry(
        key = "app:${app.pkg}",
        label = app.label,
        icon = line,
        appIcon = if (line == null) app.icon else null,
        onMenu = { menuFor = app },
        onClick = { repository.launch(app.pkg) },
    )

    // The second row: Search, Settings, More | other apps you use | Picture, TV and the HDMI inputs last.
    val groups = remember(split, inputs, hasLiveTv) {
        val entries = HashMap<String, DrawerEntry>()
        fun add(e: DrawerEntry) { entries[e.key] = e }
        add(DrawerEntry(HomeNav.SEARCH, "Search", Icons24.Search, onClick = { openSearch(context) }))
        add(
            DrawerEntry(
                HomeNav.SETTINGS, "Settings", Icons24.Settings,
                onMenu = { aboutOpen = true }, // hold OK: same panel as the Picture item (phone picker address, picture credits)
                onClick = { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
            ),
        )
        add(DrawerEntry(HomeNav.SLEEP, "Sleep timer", Icons24.Moon, onClick = { sleepOpen = true }))
        add(DrawerEntry(HomeNav.HEADPHONES, "Headphones", Icons24.Headphones, onClick = { soundOpen = true }))
        add(DrawerEntry(HomeNav.MORE, "More", Icons24.More, onClick = { go(Phase.MORE, Target.FirstMore) }))
        add(DrawerEntry(HomeNav.PICTURE, "Picture", Icons24.Picture, onClick = { aboutOpen = true }))
        if (hasLiveTv) add(DrawerEntry(HomeNav.TV, "TV", Icons24.LiveTv, onClick = { repository.launch(Favorites.LIVE_TV) }))
        split.second.forEach { add(appEntry(it, if (it.pkg == Favorites.YOUTUBE_MUSIC) Icons24.Music else null)) }
        inputs.forEach { input ->
            add(DrawerEntry("hdmi:${input.id}", input.label, Icons24.Hdmi, onClick = { launchInput(context, input) }))
        }
        HomeNav.rowTwoKeys(hasLiveTv, split.second.map { it.pkg }, inputs.map { it.id })
            .map { keys -> keys.mapNotNull { entries[it] } }
    }

    // The More drawer: utilities and TCL tools, all in the same plain line style.
    val moreGroups = remember(split) {
        listOf(split.more.map { appEntry(it, utilityIcon(it.pkg)) }).filter { it.isNotEmpty() }
    }
    val currentGroups by rememberUpdatedState(groups)
    val currentMore by rememberUpdatedState(moreGroups)

    fun updateFavorites(list: List<String>, focusOn: Target) {
        storedFavorites = list
        repository.saveFavorites(list)
        go(Phase.APPS, focusOn)
    }

    // Move focus where the last state change wants it, once that element exists.
    LaunchedEffect(focusAsk) {
        val target = focusAsk.target
        fun requester(t: Target) = when (t) {
            Target.Root -> focus.root
            Target.FirstTile -> currentShelf.firstOrNull()?.let { focus.tile(it.pkg) } ?: focus.root
            Target.FirstItem -> currentGroups.firstOrNull()?.firstOrNull()?.let { focus.item(it.key) } ?: focus.root
            Target.FirstMore -> currentMore.firstOrNull()?.firstOrNull()?.let { focus.item(it.key) } ?: focus.item(MORE_KEY)
            is Target.Tile -> focus.tile(t.pkg)
            is Target.Item -> focus.item(t.key)
            is Target.App -> focus.tile(t.pkg)
        }
        repeat(30) {
            withFrameNanos { }
            if (runCatching { requester(target).requestFocus() }.isSuccess) return@LaunchedEffect
        }
        // The wanted tile is off-screen in a long row (or gone): fall back to the first one.
        if (target is Target.Tile || target is Target.App) runCatching { requester(Target.FirstTile).requestFocus() }
    }

    // Home pressed or back from an app: APPS. Screen turned off: IDLE.
    val event = homeEvent.value
    LaunchedEffect(event.seq) {
        if (event.seq == 0) return@LaunchedEffect
        if (event.phase == Phase.IDLE) go(Phase.IDLE, Target.Root) else go(Phase.APPS, Target.FirstTile)
    }

    val isResumed = resumed.value
    LaunchedEffect(phase, isResumed, menuFor, aboutOpen, sleepOpen, soundOpen) {
        if (phase == Phase.IDLE || !isResumed || menuFor != null || aboutOpen || sleepOpen || soundOpen) return@LaunchedEffect
        keys.lastPressAt = SystemClock.uptimeMillis()
        while (true) {
            val left = keys.lastPressAt + IDLE_AFTER_MS - SystemClock.uptimeMillis()
            if (left <= 0) break
            delay(left)
        }
        go(Phase.IDLE, Target.Root)
    }

    fun backToRow() = go(Phase.APPS, keys.lastTile?.let { Target.Tile(it) } ?: Target.FirstTile)

    BackHandler {
        when (phase) {
            Phase.DRAWER -> backToRow()
            Phase.MORE -> go(Phase.DRAWER, Target.Item(MORE_KEY))
            Phase.APPS -> go(Phase.IDLE, Target.Root)
            Phase.IDLE -> Unit // Home never closes.
        }
    }

    fun onKey(event: KeyEvent): Boolean {
        val native = event.nativeKeyEvent
        LatencyProbe.onKey(native)
        val code = native.keyCode
        val down = native.action == AndroidKey.ACTION_DOWN
        if (down) {
            keys.lastPressAt = SystemClock.uptimeMillis()
            Night.keeper()?.presence?.touch()
        }
        if (down && native.repeatCount == 0) keys.swallow = NO_KEY
        // The rest of the press that woke the screen must not also press the newly focused tile.
        if (code == keys.swallow) {
            if (!down) keys.swallow = NO_KEY
            return true
        }
        if (phase == Phase.IDLE && code in WAKE_KEYS) {
            if (down) {
                keys.swallow = code
                go(Phase.APPS, Target.FirstTile)
            }
            return true
        }
        return false
    }

    val actions = HomeActions(
        launch = { repository.launch(it.pkg) },
        menu = { menuFor = it },
        tileFocused = { keys.lastTile = it },
        openDrawer = { go(Phase.DRAWER, Target.FirstItem) },
        closeToRest = { go(Phase.IDLE, Target.Root) },
    )

    val config = LocalConfiguration.current
    val u = config.screenHeightDp / 1080f

    MaterialTheme(colorScheme = darkColorScheme()) {
        @OptIn(ExperimentalFoundationApi::class)
        CompositionLocalProvider(LocalBringIntoViewSpec provides InstantScroll, LocalU provides u) {
            Box(Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent(::onKey)) {
                // In IDLE this invisible element holds focus, so keys reach the screen and nothing else.
                if (phase == Phase.IDLE) Box(Modifier.size(1.dp).focusRequester(focus.root).focusable())

                wallpaper?.let { Image(it, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }

                Scrim(phase, Modifier.align(Alignment.BottomStart))
                if (HomeNav.hintShown(phase)) {
                    MoreChevron(Modifier.align(Alignment.BottomCenter).padding(bottom = 44.px(u)))
                }
                // Both rows stay composed in every phase and are only shown or hidden from layer blocks, so a
                // phase change is a redraw. Composing the drawer on the spot cost 230 ms on this TV (bench 06).
                AppRow(
                    shelf, focus, actions, shown = { HomeNav.rowOneShown(phase) },
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(bottom = (ROW_BOTTOM_APPS - TILE_ROOM).px(u))
                        .graphicsLayer {
                            alpha = HomeNav.rowOneAlpha(phase)
                            translationY = if (phase == Phase.DRAWER || phase == Phase.MORE) -(ROW_BOTTOM_DRAWER - ROW_BOTTOM_APPS).px(u).toPx() else 0f
                        },
                )
                DrawerRow(
                    groups, focus, shown = { HomeNav.rowTwoShown(phase) }, onUp = ::backToRow,
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(bottom = (DRAWER_BOTTOM - TILE_ROOM).px(u))
                        .graphicsLayer { alpha = if (HomeNav.rowTwoShown(phase)) 1f else 0f },
                )
                DrawerRow(
                    moreGroups, focus, shown = { phase == Phase.MORE }, onUp = { go(Phase.DRAWER, Target.Item(MORE_KEY)) },
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(bottom = (DRAWER_BOTTOM - TILE_ROOM).px(u))
                        .graphicsLayer { alpha = if (phase == Phase.MORE) 1f else 0f },
                )

                if (aboutOpen) AboutDialog(onDismiss = { aboutOpen = false })
                if (sleepOpen) SleepDialog(onDismiss = { sleepOpen = false })
                if (soundOpen) SoundDialog(onDismiss = { soundOpen = false })

                menuFor?.let { app ->
                    val index = shelf.indexOf(app)
                    val pkgs = shelf.map { it.pkg }
                    EditDialog(
                        app = app,
                        isFavorite = index >= 0,
                        // The order follows usage once a ranking exists, so moving by hand would be undone.
                        canMoveLeft = index > 0 && !ranker.active,
                        canMoveRight = index in 0 until shelf.lastIndex && !ranker.active,
                        onAdd = { updateFavorites(pkgs + app.pkg, Target.App(app.pkg)) },
                        onRemove = { updateFavorites(pkgs - app.pkg, Target.FirstTile) },
                        onMove = { delta ->
                            val list = pkgs.toMutableList()
                            list.add(index + delta, list.removeAt(index))
                            updateFavorites(list, Target.App(app.pkg))
                        },
                        onDismiss = { menuFor = null },
                    )
                }
            }
        }
    }
}
