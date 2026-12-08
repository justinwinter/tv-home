package dev.jw.tvhome

import android.graphics.Bitmap
import android.graphics.Color

/** Neutral slate for apps whose banner is only black, white or grey. */
private const val NEUTRAL = 0xFF3A3D46.toInt()

/**
 * The banner's most prominent vivid colour, or null if it has none. A coarse colour histogram
 * where each pixel counts by its saturation, skipping near-black and near-white (YouTube's banner
 * is mostly white, Netflix's mostly black, and both should come out as their red).
 */
fun dominantColor(bitmap: Bitmap): Int? {
    val w = bitmap.width
    val h = bitmap.height
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
    val buckets = HashMap<Int, FloatArray>()
    val hsv = FloatArray(3)
    for (p in pixels) {
        if (Color.alpha(p) < 200) continue
        Color.colorToHSV(p, hsv)
        val s = hsv[1]
        val v = hsv[2]
        if (v < 0.16f || (s < 0.12f && v > 0.85f)) continue
        val weight = 0.03f + s * s * v
        val key = (Color.red(p) shr 5 shl 6) or (Color.green(p) shr 5 shl 3) or (Color.blue(p) shr 5)
        val acc = buckets.getOrPut(key) { FloatArray(4) }
        acc[0] += Color.red(p) * weight
        acc[1] += Color.green(p) * weight
        acc[2] += Color.blue(p) * weight
        acc[3] += weight
    }
    val best = buckets.values.maxByOrNull { it[3] } ?: return null
    return Color.rgb((best[0] / best[3]).toInt(), (best[1] / best[3]).toInt(), (best[2] / best[3]).toInt())
}

/** Tone a sampled colour so white names and icons stay readable on it. */
fun tileColor(sampled: Int?): Int {
    if (sampled == null) return NEUTRAL
    val hsv = FloatArray(3)
    Color.colorToHSV(sampled, hsv)
    hsv[2] = if (hsv[1] < 0.15f) hsv[2].coerceAtMost(0.42f) else hsv[2].coerceIn(0.35f, 0.88f)
    return Color.HSVToColor(hsv)
}

/** The far end of a tile's diagonal gradient: the same hue at half the brightness. */
fun tileShade(color: Int): Int {
    val hsv = FloatArray(3)
    Color.colorToHSV(color, hsv)
    hsv[2] *= 0.5f
    return Color.HSVToColor(hsv)
}
