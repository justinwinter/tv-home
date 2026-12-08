package dev.jw.tvhome

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import dev.jw.tvhome.night.Night
import dev.jw.tvhome.voice.VoiceSearchActivity

class MainActivity : ComponentActivity() {

    private val refreshTick = mutableIntStateOf(0)
    private val homeEvent = mutableStateOf(HomeEvent(0, Phase.IDLE))
    private val resumed = mutableStateOf(false)
    private var screenWentOff = false
    private lateinit var repository: AppRepository
    private lateinit var roomLight: RoomLight

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            refreshTick.intValue++
        }
    }

    /** Standby: go back to the ambient clock, and stay there when the TV wakes up. */
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            screenWentOff = true
            show(Phase.IDLE)
        }
    }

    /** The TV woke: if it is a new day and past 09:00, the picture moves on (nobody is looking yet). */
    private val screenOnReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            ArtController.advanceIfDue()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ArtController.start(applicationContext)
        Night.start(applicationContext)
        repository = AppRepository(applicationContext)
        roomLight = RoomLight(this, window)
        // A cold start (boot) opens on the ambient clock.
        setContent { HomeScreen(repository, refreshTick, homeEvent, resumed) }
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        ContextCompat.registerReceiver(
            this,
            screenOnReceiver,
            IntentFilter(Intent.ACTION_SCREEN_ON),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    /** Back on screen after an app, input or settings: open with the apps showing. */
    override fun onRestart() {
        super.onRestart()
        if (!screenWentOff) show(Phase.APPS)
        screenWentOff = false
    }

    /** Home pressed while already home. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (resumed.value) show(Phase.APPS)
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(this, packageReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        refreshTick.intValue++
        ArtController.advanceIfDue()
        resumed.value = true
        Night.keeper()?.presence?.apply { homeInFront = true; touch() }
        roomLight.start()
        LatencyProbe.sync(window)
    }

    /**
     * Fallback for the remote's app buttons while Home is on screen, in case KeyService is not
     * running (it handles them everywhere when it is).
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean =
        keyCode in RemoteButtons.APPS || keyCode in RemoteButtons.MIC || keyCode in RemoteButtons.SETTINGS ||
            super.onKeyDown(keyCode, event)

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode in RemoteButtons.MIC) {
            openSearch(this)
            return true
        }
        if (keyCode in RemoteButtons.SETTINGS) {
            openTvSettings(this)
            return true
        }
        val pkg = RemoteButtons.APPS[keyCode] ?: return super.onKeyUp(keyCode, event)
        repository.launch(pkg)
        return true
    }

    override fun onPause() {
        resumed.value = false
        Night.keeper()?.presence?.homeInFront = false
        roomLight.stop()
        unregisterReceiver(packageReceiver)
        super.onPause()
    }

    override fun onDestroy() {
        unregisterReceiver(screenReceiver)
        unregisterReceiver(screenOnReceiver)
        super.onDestroy()
    }

    private fun show(phase: Phase) {
        homeEvent.value = HomeEvent(homeEvent.value.seq + 1, phase)
    }
}

/** Opens voice search (its own process and task). */
fun openSearch(context: Context) {
    context.startActivity(Intent(context, VoiceSearchActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
