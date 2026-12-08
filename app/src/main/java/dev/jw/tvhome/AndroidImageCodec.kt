package dev.jw.tvhome

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import dev.jw.tvhome.art.ImageCodec
import dev.jw.tvhome.art.sampleSizeFor
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/**
 * Reads uploads with BitmapFactory. Only JPEG, PNG and WebP are accepted, judged by what the bytes
 * decode as (not the file name), and a picture over 60 megapixels is refused: the TV is a 32-bit
 * device with little memory.
 */
class AndroidImageCodec : ImageCodec {
    override fun coverJpeg(bytes: ByteArray, width: Int, height: Int): ByteArray? = try {
        val src = decode(bytes, width, height, cover = true) ?: return null
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val scale = maxOf(width / src.width.toFloat(), height / src.height.toFloat())
        val matrix = Matrix().apply {
            postScale(scale, scale)
            postTranslate((width - src.width * scale) / 2f, (height - src.height * scale) / 2f)
        }
        Canvas(out).apply {
            drawColor(0xFF000000.toInt()) // a PNG with transparency becomes black, not see-through
            drawBitmap(src, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        src.recycle()
        toJpeg(out, 88)
    } catch (_: OutOfMemoryError) {
        null
    }

    override fun thumbnailJpeg(bytes: ByteArray, width: Int): ByteArray? = try {
        val src = decode(bytes, width, 1, cover = false) ?: return null
        val height = (src.height * (width / src.width.toFloat())).toInt().coerceAtLeast(1)
        val out = if (src.width == width) src else Bitmap.createScaledBitmap(src, width, height, true)
        if (out !== src) src.recycle()
        toJpeg(out, 80)
    } catch (_: OutOfMemoryError) {
        null
    }

    private fun toJpeg(bitmap: Bitmap, quality: Int): ByteArray {
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, stream)
        bitmap.recycle()
        return stream.toByteArray()
    }

    /** Decoded no smaller than [needW] x [needH] (before any cover scaling), upright. Null if unreadable. */
    private fun decode(bytes: ByteArray, needW: Int, needH: Int, cover: Boolean): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outMimeType !in ACCEPTED || bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        if (bounds.outWidth.toLong() * bounds.outHeight > MAX_PIXELS) return null
        val orientation = if (bounds.outMimeType == "image/jpeg") orientationOf(bytes) else ExifInterface.ORIENTATION_NORMAL
        val turned = orientation in setOf(
            ExifInterface.ORIENTATION_ROTATE_90, ExifInterface.ORIENTATION_ROTATE_270,
            ExifInterface.ORIENTATION_TRANSPOSE, ExifInterface.ORIENTATION_TRANSVERSE,
        )
        val upW = if (turned) bounds.outHeight else bounds.outWidth
        val upH = if (turned) bounds.outWidth else bounds.outHeight
        // Cover needs both sides large enough after scaling; a thumbnail only needs its width.
        val (w, h) = if (cover) {
            val scale = maxOf(needW / upW.toFloat(), needH / upH.toFloat())
            (upW * scale).toInt() to (upH * scale).toInt()
        } else {
            needW to (upH * (needW / upW.toFloat())).toInt()
        }
        val sample = sampleSizeFor(upW, upH, w, h)
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(270f); matrix.postScale(-1f, 1f) }
            else -> return raw
        }
        val upright = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        if (upright !== raw) raw.recycle()
        return upright
    }

    private fun orientationOf(bytes: ByteArray): Int = try {
        ExifInterface(ByteArrayInputStream(bytes))
            .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } catch (_: Exception) {
        ExifInterface.ORIENTATION_NORMAL
    }

    private companion object {
        val ACCEPTED = setOf("image/jpeg", "image/png", "image/webp")
        const val MAX_PIXELS = 60_000_000L
    }
}
