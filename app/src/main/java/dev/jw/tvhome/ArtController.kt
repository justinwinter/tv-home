package dev.jw.tvhome

import android.content.Context
import android.util.Log
import dev.jw.tvhome.art.ArtHttp
import dev.jw.tvhome.art.ArtServer
import dev.jw.tvhome.art.ArtStore
import dev.jw.tvhome.art.BuiltIn
import dev.jw.tvhome.art.BuiltIns
import dev.jw.tvhome.art.FileArtStore
import dev.jw.tvhome.art.Mat
import dev.jw.tvhome.night.PrefsNightConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * The one place that owns the picture list for the Home process: which picture is current (a flow the
 * screen watches) and when it may change. Started from [MainActivity] (not an Application class, so
 * the `:voice` process never starts it).
 */
object ArtController {
    private val currentFlow = MutableStateFlow(BuiltIns.DEFAULT_ID)
    val current: StateFlow<String> = currentFlow

    private val matFlow = MutableStateFlow(Mat.DEFAULT_COLOR)

    /** The mat colour the screen bakes with; a new value means one re-bake. */
    val matColor: StateFlow<Int> = matFlow

    const val PORT = 8765

    @Volatile
    private var server: ArtServer? = null

    @Volatile
    private var fileStore: FileArtStore? = null

    val store: ArtStore? get() = fileStore

    @Synchronized
    fun start(context: Context) {
        val store = ensureStore(context)
        val app = context.applicationContext
        val page = { app.assets.open("art/index.html").use { it.readBytes() } }
        val running = server ?: ArtServer(PORT, ArtHttp(store, page, night = PrefsNightConfig(app)), log = { Log.w("ArtServer", it) }).also { server = it }
        running.start() // a no-op while it is running; retries if the port was busy last time
    }

    /**
     * Opens the picture store (without the phone server) if this process has not yet: [start] uses it, and the
     * screensaver, which can run before Home ever opened in this process.
     */
    @Synchronized
    fun ensureStore(context: Context): FileArtStore {
        fileStore?.let { return it }
        val app = context.applicationContext
        val resources = app.resources
        val ids = mapOf(
            "church_el_rio_de_luz.jpg" to R.drawable.church_el_rio_de_luz,
            "inness_tiber_perugia.jpg" to R.drawable.inness_tiber_perugia,
            "bierstadt_lake_lucerne.jpg" to R.drawable.bierstadt_lake_lucerne,
            "view_of_florence.jpg" to R.drawable.view_of_florence,
        )
        val store = FileArtStore(
            dir = File(app.filesDir, "art"),
            builtIns = BuiltIns.all,
            builtInBytes = { b: BuiltIn -> ids[b.fileName]?.let { resources.openRawResource(it).use { s -> s.readBytes() } } },
            codec = AndroidImageCodec(),
        )
        store.addListener { currentFlow.value = it }
        store.addMatListener { matFlow.value = it }
        matFlow.value = store.matColor()
        currentFlow.value = store.current()
        fileStore = store
        return store
    }

    /** Called when the screen wakes and when Home comes back: moves to the next picture once a day, after 09:00. */
    fun advanceIfDue() {
        fileStore?.advanceIfDue()
    }

    fun sourceBytes(id: String): ByteArray? = fileStore?.sourceBytes(id)
}
