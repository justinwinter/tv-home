package dev.jw.tvhome.art

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.service.dreams.DreamService
import android.view.ViewGroup
import android.widget.ImageView
import dev.jw.tvhome.ArtController
import dev.jw.tvhome.Wallpaper
import dev.jw.tvhome.night.Night

/**
 * The screensaver: the same picture on its mat that Home shows at rest, full screen and static. One bitmap
 * is baked when the dream starts and released when it ends; a picture or mat change in between waits for
 * the next start.
 */
class ArtDream : DreamService() {
    private var bitmap: Bitmap? = null
    private var view: ImageView? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        isScreenBright = true
        val baked = dreamBitmap(this, ArtController.ensureStore(this))
        bitmap = baked
        view = ImageView(this).apply {
            setBackgroundColor(Color.BLACK)
            scaleType = ImageView.ScaleType.FIT_XY
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setImageBitmap(baked)
        }
        setContentView(view)
    }

    /** The screensaver is on screen: the night rule may put the TV to standby from here (nothing playing, window on). */
    override fun onDreamingStarted() {
        super.onDreamingStarted()
        Night.start(applicationContext).presence.dreaming = true
        Night.tickSoon()
    }

    override fun onDreamingStopped() {
        Night.keeper()?.presence?.apply { dreaming = false; touch() }
        super.onDreamingStopped()
    }

    override fun onDetachedFromWindow() {
        view?.setImageDrawable(null)
        view = null
        bitmap?.recycle() // the one 1920x1080 bake, freed now rather than at the next GC
        bitmap = null
        super.onDetachedFromWindow()
    }
}

/**
 * What the screensaver shows: the store's current picture and mat colour, baked like Home's. A picture whose
 * file is missing or unreadable falls back to the default built-in; if even that fails, the bare mat.
 */
internal fun dreamBitmap(context: Context, store: FileArtStore): Bitmap {
    val bytes = readable(store, store.current()) ?: readable(store, BuiltIns.DEFAULT_ID)
    return Wallpaper.bake(context, bytes, store.matColor())
}

private fun readable(store: FileArtStore, id: String): ByteArray? =
    runCatching { store.sourceBytes(id) }.getOrNull()?.takeIf { it.isNotEmpty() }
