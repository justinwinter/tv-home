package dev.jw.tvhome.art

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MatTest {
    @Test fun `border is 6 percent of the screen height`() {
        assertEquals(65, Mat.border(1080)) // 64.8
        assertEquals(32, Mat.border(540))
    }

    @Test fun `a 16 by 9 picture fills the area inside the mat and keeps the mat on all sides`() {
        val p = Mat.place(1920, 1080, 1920, 1080)
        assertEquals(950f, p.height, 0.5f)
        assertEquals((1080 - 950) / 2f, p.top, 0.5f) // 65 px above and below
        assertEquals((1920 - p.width) / 2f, p.left, 0.5f)
    }

    @Test fun `a taller picture is not cropped, it gets wider mat at the sides`() {
        val p = Mat.place(1920, 1080, 1671, 1080)
        assertEquals(950f, p.height, 0.5f)
        assertEquals(1671f / 1080f, p.width / p.height, 0.001f)
    }

    @Test fun `sample size never goes below what is needed`() {
        assertEquals(1, sampleSizeFor(1920, 1080, 1790, 950))
        assertEquals(2, sampleSizeFor(4000, 3000, 1920, 1080))
        assertEquals(4, sampleSizeFor(8000, 6000, 1920, 1080))
    }
}

class MatArtTest {
    @Test fun `bevel is 0 point 6 percent of the screen height`() {
        assertEquals(9, Mat.bevel(1080)) // 0.45% of 1920 px wide,
    }

    @Test fun `bevel faces are four mitred trapezoids around the opening`() {
        val faces = MatBevel.faces(100f, 50f, 300f, 200f, 6f)
        assertEquals(listOf(Side.TOP, Side.LEFT, Side.BOTTOM, Side.RIGHT), faces.map { it.side })
        assertEquals(listOf(true, true, false, false), faces.map { it.litFromTopLeft })
        // Top face: wide edge on the outside, narrow edge on the opening, mitred to the corners.
        assertEquals(listOf(94f, 44f, 306f, 44f, 300f, 50f, 100f, 50f), faces[0].points.toList())
        // Neighbouring faces share their mitre line exactly.
        assertEquals(94f, faces[1].points[0]); assertEquals(44f, faces[1].points[1])
        assertEquals(100f, faces[1].points[2]); assertEquals(50f, faces[1].points[3])
        assertEquals(306f, faces[3].points[2]); assertEquals(44f, faces[3].points[3])
        assertEquals(94f, faces[2].points[6]); assertEquals(206f, faces[2].points[7])
    }

    @Test fun `the cut shows the cream core, lit faces lighter and shaded faces darker`() {
        val c = Mat.DEFAULT_COLOR
        fun lum(x: Int) = ((x shr 16) and 0xFF) + ((x shr 8) and 0xFF) + (x and 0xFF)
        for (preset in Mat.PRESETS) {
            val core = MatShading.core(preset.color)
            assertTrue(preset.name, lum(MatShading.lit(preset.color)) > lum(core))
            assertTrue(preset.name, lum(MatShading.shaded(preset.color)) < lum(core))
        }
        // A coloured mat shows the board's cream core; an off-white one is lifted a little instead.
        assertEquals(MatShading.CORE, MatShading.core(0xFF3D5843.toInt()))
        assertTrue(lum(MatShading.core(c)) > lum(c))
        assertEquals(c, MatShading.hsl(c).let { (h, s, l) -> MatShading.fromHsl(h, s, l) })
        assertEquals(0xFFFFFFFF.toInt(), MatShading.mix(c, 0xFFFFFFFF.toInt(), 1f))
        assertEquals(c, MatShading.mix(c, 0xFF000000.toInt(), 0f))
    }

    @Test fun `hex round trips and rejects junk`() {
        assertEquals("#EFE8DC", MatShading.hex(Mat.DEFAULT_COLOR))
        assertEquals(Mat.DEFAULT_COLOR, MatShading.parseHex("efe8dc"))
        assertEquals(Mat.DEFAULT_COLOR, MatShading.parseHex("#EFE8DC"))
        assertNull(MatShading.parseHex("EFE8D"))
        assertNull(MatShading.parseHex("GGGGGG"))
        assertNull(MatShading.parseHex(""))
    }

    @Test fun `the default is the first preset`() {
        assertEquals(Mat.DEFAULT_COLOR, Mat.PRESETS.first().color)
    }

    @Test fun `inner shadow is stronger and deeper on the top and left`() {
        val bands = InnerShadow.bands(100f, 50f, 300f, 200f, 1080).associateBy { it.side }
        val top = bands.getValue(Side.TOP)
        val bottom = bands.getValue(Side.BOTTOM)
        assertTrue(top.alpha > bottom.alpha)
        assertTrue(top.bottom - top.top > bottom.bottom - bottom.top)
        assertEquals(50f, top.top); assertEquals(200f, bottom.bottom) // hugs the picture edge, inside it
        assertEquals(bands.getValue(Side.LEFT).right - 100f, top.bottom - 50f)
    }

    @Test fun `paper texture is deterministic, low contrast and centred on mid grey`() {
        val a = PaperTexture.grey()
        val b = PaperTexture.grey()
        assertArrayEquals(a, b)
        assertEquals(PaperTexture.SIZE * PaperTexture.SIZE, a.size)
        assertFalse(a.contentEquals(PaperTexture.grey(seed = 7L)))
        val levels = a.map { it.toInt() and 0xFF }
        assertTrue(levels.all { it in 120..136 }) // within about +-3% of 255
        assertEquals(128.0, levels.average(), 0.5)
        assertTrue(levels.toSet().size > 5) // it is not flat
    }

    @Test fun `texture overlay keeps the mat colour on average`() {
        val argb = PaperTexture.overlayArgb(PaperTexture.grey())
        val signed = argb.map { px ->
            val alpha = px ushr 24
            if ((px and 0xFFFFFF) != 0) alpha else -alpha
        }
        assertEquals(0.0, signed.average(), 0.5)
    }
}
