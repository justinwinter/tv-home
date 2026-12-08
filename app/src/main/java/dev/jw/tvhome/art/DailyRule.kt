package dev.jw.tvhome.art

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * When the picture may change: at most once a day, the first time the screen wakes (or Home comes back)
 * at 09:00 or later on a later date than the last change. Never on a key press, never on a timer.
 */
object DailyRule {
    val CHANGE_AFTER: LocalTime = LocalTime.of(9, 0)

    fun shouldAdvance(rotationOn: Boolean, lastChange: LocalDate?, now: LocalDateTime): Boolean =
        rotationOn &&
            lastChange != null &&
            lastChange.isBefore(now.toLocalDate()) &&
            !now.toLocalTime().isBefore(CHANGE_AFTER)
}

/**
 * The digital mat: a border of 6% of the screen height on every side, in a colour the owner picks on the phone
 * page ([DEFAULT_COLOR] until then), cut with a thin bevel around the picture (see `MatArt.kt`).
 */
object Mat {
    const val DEFAULT_COLOR = 0xFFEFE8DC.toInt()
    const val BORDER_FRACTION = 0.06f

    /** Width of the bevelled cut around the opening: 0.45% of the screen width, 9 px at 1080p. */
    const val BEVEL_FRACTION = 0.008f

    class Preset(val name: String, val color: Int)

    /**
     * The swatches offered on the phone page; the first is the default. After it come the designer's picks from
     * room photos: Warm Linen for all year, Pine Green and Cranberry for Christmas.
     */
    val PRESETS: List<Preset> = listOf(
        Preset("Warm cream", DEFAULT_COLOR),
        Preset("Warm Linen", 0xFFE6DCC8.toInt()),
        Preset("Pine Green", 0xFF3D5843.toInt()),
        Preset("Cranberry", 0xFF7A2F3A.toInt()),
    )

    fun bevel(screenHeight: Int): Int = Math.round(screenHeight * BEVEL_FRACTION).coerceAtLeast(2)

    class Placement(val left: Float, val top: Float, val width: Float, val height: Float)

    fun border(screenHeight: Int): Int = Math.round(screenHeight * BORDER_FRACTION)

    /** The largest rectangle with the picture's shape that fits inside the mat, centred. Nothing is cropped. */
    fun place(screenWidth: Int, screenHeight: Int, picWidth: Int, picHeight: Int): Placement {
        val b = border(screenHeight)
        val boxW = (screenWidth - 2 * b).coerceAtLeast(1).toFloat()
        val boxH = (screenHeight - 2 * b).coerceAtLeast(1).toFloat()
        val scale = minOf(boxW / picWidth, boxH / picHeight)
        val w = picWidth * scale
        val h = picHeight * scale
        return Placement((screenWidth - w) / 2f, (screenHeight - h) / 2f, w, h)
    }
}

/** The biggest power-of-two shrink that still leaves the decoded picture at least [needW] x [needH]. */
fun sampleSizeFor(srcW: Int, srcH: Int, needW: Int, needH: Int): Int {
    var sample = 1
    while (srcW / (sample * 2) >= needW && srcH / (sample * 2) >= needH) sample *= 2
    return sample
}
