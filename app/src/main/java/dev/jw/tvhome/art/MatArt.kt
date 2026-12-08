package dev.jw.tvhome.art

import java.util.Random

/** Plain-Kotlin drawing math for the mat bake, so it runs in JVM tests. `Wallpaper` only turns it into canvas calls. */

enum class Side { TOP, LEFT, BOTTOM, RIGHT }

/**
 * Colour helpers. Colours are ARGB ints. The bevel follows a real mat spec: a real mat's cut
 * shows its white core, not its face colour, so the bevel is [CORE] (or, on an already off-white mat, the mat
 * lightened by [OFF_WHITE_LIFT]); the faces toward the light are [LIT_LIFT] lighter, the others [SHADE_DROP] darker.
 */
object MatShading {
    private const val BLACK = 0xFF000000.toInt()
    const val CORE = 0xFFF4EFE6.toInt()
    private const val OFF_WHITE_LIGHTNESS = 0.80f
    private const val OFF_WHITE_LIFT = 0.06f
    private const val LIT_LIFT = 0.04f
    private const val SHADE_DROP = 0.08f

    /** [color] moved [t] (0..1) of the way to [target], opaque. */
    fun mix(color: Int, target: Int, t: Float): Int {
        fun ch(shift: Int): Int {
            val a = (color shr shift) and 0xFF
            val b = (target shr shift) and 0xFF
            return Math.round(a + (b - a) * t).coerceIn(0, 255)
        }
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /** The colour of the cut for a mat of [mat]: the board's cream core, or a lighter mat for an off-white one. */
    fun core(mat: Int): Int {
        val (h, s, l) = hsl(mat)
        return if (l >= OFF_WHITE_LIGHTNESS) fromHsl(h, s, (l + OFF_WHITE_LIFT).coerceAtMost(1f)) else CORE
    }

    /** A bevel face turned toward the light (top and left). */
    fun lit(mat: Int): Int = withLightness(core(mat), LIT_LIFT)

    /** A bevel face turned away from the light (bottom and right). */
    fun shaded(mat: Int): Int = withLightness(core(mat), -SHADE_DROP)

    private fun withLightness(color: Int, delta: Float): Int {
        val (h, s, l) = hsl(color)
        return fromHsl(h, s, (l + delta).coerceIn(0f, 1f))
    }

    /** Hue (0..360), saturation and lightness (0..1). */
    fun hsl(color: Int): Triple<Float, Float, Float> {
        val r = ((color shr 16) and 0xFF) / 255f
        val g = ((color shr 8) and 0xFF) / 255f
        val b = (color and 0xFF) / 255f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val l = (max + min) / 2
        if (max == min) return Triple(0f, 0f, l)
        val d = max - min
        val s = if (l > 0.5f) d / (2 - max - min) else d / (max + min)
        val h = when (max) {
            r -> ((g - b) / d + (if (g < b) 6 else 0))
            g -> ((b - r) / d + 2)
            else -> ((r - g) / d + 4)
        } * 60f
        return Triple(h, s, l)
    }

    fun fromHsl(h: Float, s: Float, l: Float): Int {
        val c = (1 - Math.abs(2 * l - 1)) * s
        val x = c * (1 - Math.abs((h / 60f) % 2 - 1))
        val m = l - c / 2
        val (r, g, b) = when {
            h < 60 -> Triple(c, x, 0f)
            h < 120 -> Triple(x, c, 0f)
            h < 180 -> Triple(0f, c, x)
            h < 240 -> Triple(0f, x, c)
            h < 300 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        fun ch(v: Float) = Math.round((v + m) * 255).coerceIn(0, 255)
        return BLACK or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
    }

    fun hex(color: Int): String = "#%06X".format(color and 0xFFFFFF)

    /** `RRGGBB` or `#RRGGBB` (any case) to an opaque colour; null for anything else. */
    fun parseHex(text: String): Int? {
        val t = text.trim().removePrefix("#")
        if (t.length != 6 || !t.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        return t.toInt(16) or BLACK
    }
}

/** One face of the bevel: a trapezoid with corners in order, as x0,y0,x1,y1,x2,y2,x3,y3. */
class BevelFace(val side: Side, val points: FloatArray, val litFromTopLeft: Boolean)

object MatBevel {
    /**
     * The four faces of a 45 degree bevel around the opening [left],[top]..[right],[bottom]; [width] is how far the
     * cut spreads outward. Each face is a trapezoid whose ends are mitred on the corner diagonals, so the faces meet
     * with no gap and no overlap. Top and left face the light.
     */
    fun faces(left: Float, top: Float, right: Float, bottom: Float, width: Float): List<BevelFace> {
        val ol = left - width
        val ot = top - width
        val or = right + width
        val ob = bottom + width
        return listOf(
            BevelFace(Side.TOP, floatArrayOf(ol, ot, or, ot, right, top, left, top), true),
            BevelFace(Side.LEFT, floatArrayOf(ol, ot, left, top, left, bottom, ol, ob), true),
            BevelFace(Side.BOTTOM, floatArrayOf(left, bottom, right, bottom, or, ob, ol, ob), false),
            BevelFace(Side.RIGHT, floatArrayOf(right, top, or, ot, or, ob, right, bottom), false),
        )
    }
}

/** A strip just inside the picture along [side], dark at the picture edge ([alpha] of black) fading to nothing over its depth. */
class ShadowBand(val side: Side, val left: Float, val top: Float, val right: Float, val bottom: Float, val alpha: Float)

object InnerShadow {
    // Mat spec: about 0.6% of the screen width (12 px at 1920) at 28-35% black on the top and
    // left, at most 8% on the bottom and right. Fractions here are of the screen height.
    const val LIT_DEPTH_FRACTION = 0.0107f
    const val LIT_ALPHA = 0.32f
    const val FAR_DEPTH_FRACTION = 0.004f
    const val FAR_ALPHA = 0.08f

    fun bands(left: Float, top: Float, right: Float, bottom: Float, screenHeight: Int): List<ShadowBand> {
        val deep = screenHeight * LIT_DEPTH_FRACTION
        val shallow = screenHeight * FAR_DEPTH_FRACTION
        return listOf(
            ShadowBand(Side.TOP, left, top, right, top + deep, LIT_ALPHA),
            ShadowBand(Side.LEFT, left, top, left + deep, bottom, LIT_ALPHA),
            ShadowBand(Side.BOTTOM, left, bottom - shallow, right, bottom, FAR_ALPHA),
            ShadowBand(Side.RIGHT, right - shallow, top, right, bottom, FAR_ALPHA),
        )
    }
}

/** A small seamless paper / cotton-rag texture, made the same way every time. */
object PaperTexture {
    const val SIZE = 256
    const val SEED = 20261205L
    const val MID = 128
    private const val GRAIN = 4 // about +-1.6% luminance
    private const val FIBRE = 3 // about +-1.2%, on top of the grain; the total stays within +-3% (+-8 levels)
    private const val FIBRES = 70
    private const val LIMIT = 8

    /** SIZE x SIZE grey levels around [MID] (0..255, row by row). It wraps at the edges, so it tiles without a seam. */
    fun grey(seed: Long = SEED, size: Int = SIZE): ByteArray {
        val rnd = Random(seed)
        val d = IntArray(size * size)
        for (i in d.indices) d[i] = rnd.nextInt(GRAIN + 1) - rnd.nextInt(GRAIN + 1) // triangular, mean 0
        repeat(FIBRES) {
            var x = rnd.nextInt(size).toDouble()
            var y = rnd.nextInt(size).toDouble()
            val angle = rnd.nextDouble() * Math.PI
            val length = 6 + rnd.nextInt(15)
            val sign = if (it % 2 == 0) 1 else -1 // as many light fibres as dark, so the mean stays at mid-grey
            repeat(length) {
                val idx = Math.floorMod(Math.round(y).toInt(), size) * size + Math.floorMod(Math.round(x).toInt(), size)
                d[idx] += sign * FIBRE
                x += Math.cos(angle)
                y += Math.sin(angle)
            }
        }
        return ByteArray(d.size) { (MID + d[it].coerceIn(-LIMIT, LIMIT)).toByte() }
    }

    /**
     * The tile as ARGB to draw over the mat colour: a level above mid-grey becomes white with a little alpha, one
     * below becomes black with a little alpha, so the mat colour itself is preserved on average.
     */
    fun overlayArgb(grey: ByteArray): IntArray = IntArray(grey.size) {
        val delta = (grey[it].toInt() and 0xFF) - MID
        when {
            delta > 0 -> (delta shl 24) or 0xFFFFFF
            delta < 0 -> (-delta shl 24)
            else -> 0
        }
    }
}
