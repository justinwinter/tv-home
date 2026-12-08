package dev.jw.tvhome.voice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import androidx.tv.material3.darkColorScheme
import dev.jw.tvhome.RemoteButtons
import dev.jw.tvhome.search.CachingPost
import dev.jw.tvhome.search.HttpJsonPost
import dev.jw.tvhome.search.JustWatchCatalog
import dev.jw.tvhome.search.Providers
import dev.jw.tvhome.search.SearchEngine
import dev.jw.tvhome.search.SearchOutcome
import dev.jw.tvhome.search.WatchOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Voice search, in its own ":voice" process so Home never holds the speech model.
 * Remote mic button (or the Search pill on Home) -> listen -> Moonshine transcript -> catalog lookup ->
 * rows of "title, which of your apps has it"; OK on an app opens the title there.
 *
 * Debug/timing: `--es wav <file name in the app's external files dir>` transcribes that file instead of
 * the mic and logs the decode time (tag tvhome-voice).
 */
class VoiceSearchActivity : ComponentActivity() {

    private sealed interface Ui {
        data class Listening(val note: String? = null) : Ui
        data class Working(val heard: String?) : Ui
        data class Results(val outcome: SearchOutcome, val heard: String) : Ui
        data class Message(val text: String) : Ui
    }

    private var ui by mutableStateOf<Ui>(Ui.Message(""))
    private val level = mutableFloatStateOf(0f)
    private var job: Job? = null
    @Volatile private var stopRecording = false

    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) listen() else ui = Ui.Message("Microphone permission is off. Type a title above.")
    }

    private val engine by lazy {
        val http = CachingPost(HttpJsonPost(), File(cacheDir, "catalog"))
        SearchEngine(JustWatchCatalog(http), Watch.installedPackages(this))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { Screen() }
        start(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        start(intent)
    }

    private fun start(intent: Intent) {
        val wav = intent.getStringExtra(EXTRA_WAV)
        val typed = intent.getStringExtra(EXTRA_QUERY)
        when {
            wav != null -> transcribeFile(wav)
            typed != null -> search(typed, spoken = false)
            else -> listen()
        }
    }

    private fun listen() {
        if (!Stt.isInstalled(this)) {
            ui = Ui.Message("The voice model isn't on this TV yet. Type a title above.")
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            askMic.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        job?.cancel()
        stopRecording = false
        ui = Ui.Listening()
        job = lifecycleScope.launch {
            // Load the model while the person talks.
            val warm = launch(Dispatchers.Default) { runCatching { Stt.warm(applicationContext) } }
            val pressedAt = SystemClock.elapsedRealtime()
            val heard = withContext(Dispatchers.IO) {
                Mic.record(onLevel = { level.floatValue = it }, cancelled = { stopRecording })
            }
            when (heard) {
                is Mic.Result.Speech -> {
                    ui = Ui.Working(null)
                    getExternalFilesDir(null)?.let { dir ->
                        launch(Dispatchers.IO) { runCatching { Mic.saveRequest(dir, heard.raw, System.currentTimeMillis()) } }
                    }
                    warm.join()
                    val t = withContext(Dispatchers.Default) {
                        runCatching { Stt.transcribe(applicationContext, heard.samples) }
                    }.getOrElse {
                        Log.e(Stt.TAG, "transcribe failed", it)
                        ui = Ui.Message("Couldn't understand that. Try again, or type a title above.")
                        return@launch
                    }
                    Log.i(Stt.TAG, "speech end to transcript ${t.decodeMs} ms; whole request ${SystemClock.elapsedRealtime() - pressedAt} ms")
                    if (t.text.isBlank()) {
                        ui = Ui.Listening("Didn't catch that.")
                        return@launch
                    }
                    search(t.text, spoken = true)
                }
                Mic.Result.NothingHeard -> ui = Ui.Message("Didn't hear anything. Press the mic button and say a title.")
                Mic.Result.Unavailable -> ui = Ui.Message("No microphone audio reached this app. Type a title above.")
                Mic.Result.Cancelled -> Unit
            }
        }
    }

    private fun transcribeFile(name: String) {
        // Only files in this app's own folder: the activity is reachable by other apps.
        val dir = getExternalFilesDir(null) ?: return
        val file = File(dir, File(name).name)
        job?.cancel()
        ui = Ui.Working(null)
        job = lifecycleScope.launch {
            val t = withContext(Dispatchers.Default) {
                runCatching {
                    val loadStart = SystemClock.elapsedRealtime()
                    Stt.warm(applicationContext)
                    val loadMs = SystemClock.elapsedRealtime() - loadStart
                    val (raw, rate) = Mic.readWav(file)
                    // Same treatment as a live request, so a saved request replays exactly.
                    val samples = if (rate == Mic.RATE) Mic.prepare(raw) else raw
                    Stt.transcribe(applicationContext, samples, rate).also {
                        Log.i(Stt.TAG, "file ${file.name}: load ${loadMs} ms, decode ${it.decodeMs} ms, audio ${it.audioMs} ms")
                    }
                }
            }.getOrElse {
                Log.e(Stt.TAG, "file transcribe failed", it)
                ui = Ui.Message("Couldn't read ${file.name}.")
                return@launch
            }
            search(t.text, spoken = true)
        }
    }

    private fun search(text: String, spoken: Boolean) {
        job?.cancel()
        stopRecording = true
        ui = Ui.Working(if (spoken) text else null)
        job = lifecycleScope.launch {
            val started = SystemClock.elapsedRealtime()
            val outcome = withContext(Dispatchers.IO) { engine.search(text) }
            Log.i(Stt.TAG, "search \"$text\" -> ${outcome.results.size} results in ${SystemClock.elapsedRealtime() - started} ms")
            ui = Ui.Results(outcome, text)
        }
    }

    /** The remote's mic/search button while this screen is up: listen again. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean =
        keyCode in RemoteButtons.MIC || super.onKeyDown(keyCode, event)

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode !in RemoteButtons.MIC) return super.onKeyUp(keyCode, event)
        listen()
        return true
    }

    override fun onStop() {
        stopRecording = true
        super.onStop()
    }

    @OptIn(ExperimentalTvMaterial3Api::class)
    @Composable
    private fun Screen() {
        MaterialTheme(colorScheme = darkColorScheme()) {
            Backdrop(if (ui is Ui.Results) backdrop else null)
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 64.dp, vertical = 36.dp),
            ) {
                TypeBox(onSearch = { search(it, spoken = false) })
                Spacer(Modifier.height(24.dp))
                when (val s = ui) {
                    is Ui.Listening -> Status(s.note ?: "Listening…", showLevel = true)
                    is Ui.Working -> Status(s.heard?.let { "“$it”" } ?: "Searching…", showLevel = false)
                    is Ui.Message -> Status(s.text, showLevel = false)
                    is Ui.Results -> Results(s.outcome, s.heard)
                }
            }
        }
    }

    @Composable
    private fun TypeBox(onSearch: (String) -> Unit) {
        var text by remember { mutableStateOf("") }
        Row(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(24.dp))
                .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(24.dp))
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Search, contentDescription = null, tint = Color.White.copy(alpha = 0.7f))
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f)) {
                if (text.isEmpty()) Text("Type a title", color = Color.White.copy(alpha = 0.45f), fontSize = 18.sp)
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 18.sp),
                    cursorBrush = SolidColor(Color.White),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { if (text.isNotBlank()) onSearch(text) }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    @Composable
    private fun Status(text: String, showLevel: Boolean) {
        Column {
            Text(text, color = Color.White, fontSize = 34.sp, lineHeight = 42.sp, fontWeight = FontWeight.SemiBold)
            if (showLevel) {
                Spacer(Modifier.height(16.dp))
                // Mic level: a plain bar redrawn from the audio, not an animation.
                val l by level
                Box(Modifier.width(320.dp).height(6.dp).background(Color.White.copy(alpha = 0.12f), CircleShape)) {
                    Box(
                        Modifier
                            .width((320 * (l * 8f).coerceIn(0.02f, 1f)).dp)
                            .height(6.dp)
                            .background(Color.White, CircleShape),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text("Say a show or movie, like “Gilmore Girls season 2 episode 3”.", color = Color.White.copy(alpha = 0.6f), fontSize = 16.sp)
            }
        }
    }

    @Composable
    private fun Results(outcome: SearchOutcome, heard: String) {
        val first = remember(outcome) { FocusRequester() }
        Column(Modifier.fillMaxSize()) {
            Text("“$heard”", color = Color.White.copy(alpha = 0.75f), fontSize = 20.sp)
            Spacer(Modifier.height(14.dp))
            when {
                outcome.offline -> {
                    Text("Couldn't reach the catalog. Search in an app instead:", color = Color.White, fontSize = 22.sp)
                    Spacer(Modifier.height(12.dp))
                    val installed = remember { Watch.installedPackages(this@VoiceSearchActivity) }
                    val apps = Providers.ALL.filter { app -> app.packages.any { it in installed } }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        apps.forEachIndexed { i, app ->
                            AppButton(app.label, if (i == 0) Modifier.focusRequester(first) else Modifier) {
                                Watch.searchIn(this@VoiceSearchActivity, app, outcome.query.title)
                            }
                        }
                    }
                    LaunchedEffect(outcome) { runCatching { first.requestFocus() } }
                }
                outcome.results.isEmpty() -> Text("Nothing found for that. Try the title another way.", color = Color.White, fontSize = 22.sp)
                else -> {
                    Spacer(Modifier.weight(1f))
                    ResultsShelf(
                        results = outcome.results,
                        first = first,
                        badge = ::badgeFor,
                        onOpen = ::openOption,
                        onBackdrop = { backdrop = it },
                    )
                    LaunchedEffect(outcome) { runCatching { first.requestFocus() } }
                    Text("Data from JustWatch", color = Color.White.copy(alpha = 0.4f), fontSize = 10.sp, modifier = Modifier.align(Alignment.End))
                }
            }
        }
    }

    private var backdrop by mutableStateOf<String?>(null)
    private val badges = HashMap<String, ImageBitmap?>()

    /** The app's own TV banner (its icon if it has none), as on Home. */
    private fun badgeFor(option: WatchOption): ImageBitmap? {
        val pkg = Watch.packageFor(this, option.app) ?: return null
        return badges.getOrPut(pkg) {
            runCatching {
                val d = packageManager.getApplicationBanner(pkg) ?: packageManager.getApplicationIcon(pkg)
                d.toBitmap(320, 180).asImageBitmap()
            }.getOrNull()
        }
    }

    private fun openOption(option: WatchOption) {
        if (!Watch.open(this, option)) ui = Ui.Message("${option.app.label} isn't installed.")
    }

    /** A focusable app button. Focus changes colour only: remote presses never animate. */
    @OptIn(ExperimentalTvMaterial3Api::class)
    @Composable
    private fun AppButton(label: String, modifier: Modifier, onClick: () -> Unit) {
        val shape = RoundedCornerShape(50)
        // The label's colour is set from focus here: left to the theme it stayed pale on the white
        // focused fill.
        var focused by remember { mutableStateOf(false) }
        Surface(
            onClick = onClick,
            modifier = modifier.height(40.dp).onFocusChanged { focused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(shape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.White.copy(alpha = 0.12f),
                contentColor = Color.White,
                focusedContainerColor = Color.White,
                focusedContentColor = Color(0xFF15171C),
                pressedContainerColor = Color.White.copy(alpha = 0.8f),
                pressedContentColor = Color(0xFF15171C),
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)), shape = shape),
                focusedBorder = Border(BorderStroke(2.dp, Color.White), shape = shape),
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f, pressedScale = 1f),
            glow = ClickableSurfaceDefaults.glow(),
        ) {
            Box(Modifier.padding(horizontal = 20.dp).height(40.dp), contentAlignment = Alignment.Center) {
                Text(label, color = if (focused) Color(0xFF15171C) else Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }

    companion object {
        const val EXTRA_WAV = "wav"
        const val EXTRA_QUERY = "query"
    }
}
