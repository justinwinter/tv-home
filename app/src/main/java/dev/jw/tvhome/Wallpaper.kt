package dev.jw.tvhome

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dev.jw.tvhome.art.InnerShadow
import dev.jw.tvhome.art.Mat
import dev.jw.tvhome.art.MatBevel
import dev.jw.tvhome.art.MatShading
import dev.jw.tvhome.art.PaperTexture
import dev.jw.tvhome.art.Side
import dev.jw.tvhome.art.sampleSizeFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The home art: the current picture inset in a bevel-cut paper mat (6% of the screen height on every
 * side, colour from the phone page), baked into ONE screen-size bitmap. Re-baked only when the picture or the
 * mat colour changes; nothing redraws at idle.
 */
object Wallpaper {
    private class Held(val id: String, val matColor: Int, val bitmap: ImageBitmap)

    @Volatile
    private var held: Held? = null

    fun peek(): ImageBitmap? = held?.bitmap

    suspend fun get(context: Context, id: String, matColor: Int = Mat.DEFAULT_COLOR): ImageBitmap {
        held?.takeIf { it.id == id && it.matColor == matColor }?.let { return it.bitmap }
        return withContext(Dispatchers.Default) {
            val image = compose(context.applicationContext, id, matColor).asImageBitmap()
            held = Held(id, matColor, image)
            image
        }
    }

    private fun compose(context: Context, id: String, matColor: Int): Bitmap =
        bake(context, ArtController.sourceBytes(id), matColor)

    /** The bake itself, from the picture's bytes (null leaves the bare mat). Also used by the screensaver. */
    internal fun bake(context: Context, bytes: ByteArray?, matColor: Int): Bitmap {
        val metrics = context.resources.displayMetrics
        val w = maxOf(metrics.widthPixels, metrics.heightPixels)
        val h = minOf(metrics.widthPixels, metrics.heightPixels)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(matColor)
        drawPaper(canvas, w, h)
        if (bytes == null) return out
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return out
        val place = Mat.place(w, h, bounds.outWidth, bounds.outHeight)
        val sample = sampleSizeFor(bounds.outWidth, bounds.outHeight, place.width.toInt(), place.height.toInt())
        val picture = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return out
        val right = place.left + place.width
        val bottom = place.top + place.height
        drawBevel(canvas, place.left, place.top, right, bottom, Mat.bevel(h).toFloat(), matColor)
        canvas.drawBitmap(
            picture, null, RectF(place.left, place.top, right, bottom),
            Paint(Paint.FILTER_BITMAP_FLAG),
        )
        picture.recycle()
        drawInnerShadow(canvas, place.left, place.top, right, bottom, h)
        return out
    }

    /** The cotton-rag grain: a small seamless tile repeated over the whole mat, drawn once into the bake. */
    private fun drawPaper(canvas: Canvas, w: Int, h: Int) {
        val n = PaperTexture.SIZE
        val tile = Bitmap.createBitmap(PaperTexture.overlayArgb(PaperTexture.grey()), n, n, Bitmap.Config.ARGB_8888)
        val paint = Paint().apply { shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    }

    /** The 45 degree cut around the opening, lit from the top left. */
    private fun drawBevel(canvas: Canvas, l: Float, t: Float, r: Float, b: Float, width: Float, matColor: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (face in MatBevel.faces(l, t, r, b, width)) {
            paint.color = if (face.litFromTopLeft) MatShading.lit(matColor) else MatShading.shaded(matColor)
            val p = face.points
            val path = Path().apply {
                moveTo(p[0], p[1]); lineTo(p[2], p[3]); lineTo(p[4], p[5]); lineTo(p[6], p[7]); close()
            }
            canvas.drawPath(path, paint)
        }
    }

    /** The mat's shadow on the picture: strongest from the top and left, so the picture sits below the mat. */
    private fun drawInnerShadow(canvas: Canvas, l: Float, t: Float, r: Float, b: Float, screenHeight: Int) {
        canvas.save()
        canvas.clipRect(l, t, r, b)
        for (band in InnerShadow.bands(l, t, r, b, screenHeight)) {
            val dark = (band.alpha * 255f).toInt() shl 24
            val (x0, y0, x1, y1) = when (band.side) {
                Side.TOP -> listOf(band.left, band.top, band.left, band.bottom)
                Side.LEFT -> listOf(band.left, band.top, band.right, band.top)
                Side.BOTTOM -> listOf(band.left, band.bottom, band.left, band.top)
                Side.RIGHT -> listOf(band.right, band.top, band.left, band.top)
            }
            val paint = Paint().apply { shader = LinearGradient(x0, y0, x1, y1, dark, 0, Shader.TileMode.CLAMP) }
            canvas.drawRect(band.left, band.top, band.right, band.bottom, paint)
        }
        canvas.restore()
    }
}
