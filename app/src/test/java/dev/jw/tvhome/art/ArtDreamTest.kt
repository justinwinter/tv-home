package dev.jw.tvhome.art

import android.app.Application
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w1920dp-h1080dp-mdpi", sdk = [34])
class ArtDreamTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    /** A real JPEG, so the bake decodes it; the picture is solid red. */
    private fun redJpeg(): ByteArray {
        val bitmap = android.graphics.Bitmap.createBitmap(160, 90, android.graphics.Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.RED)
        return java.io.ByteArrayOutputStream().also { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
    }

    private fun store(dir: File = tempDir()) =
        FileArtStore(dir, BuiltIns.all, { redJpeg() }, FakeCodec())

    private fun near(expected: Int, actual: Int, tolerance: Int = 16) {
        for (shift in intArrayOf(16, 8, 0)) {
            val a = (expected shr shift) and 0xFF
            val b = (actual shr shift) and 0xFF
            assertTrue("channel at $shift: expected $a got $b", abs(a - b) <= tolerance)
        }
    }

    @Test fun `the bake is the full screen with the mat colour at the corner and the picture in the middle`() {
        val store = store().apply { setMatColor(0xFF3D5843.toInt()) }
        val bitmap = dreamBitmap(context, store)
        assertEquals(1920, bitmap.width)
        assertEquals(1080, bitmap.height)
        near(0xFF3D5843.toInt(), bitmap.getPixel(0, 0))
        near(0xFF3D5843.toInt(), bitmap.getPixel(1919, 1079))
        val middle = bitmap.getPixel(960, 540)
        assertTrue("picture is red in the middle", Color.red(middle) > 150 && Color.green(middle) < 80)
    }

    @Test fun `a current upload whose file is gone falls back to the default picture`() {
        val dir = tempDir()
        val first = store(dir)
        val id = (first.addUpload("photo".toByteArray()) as UploadResult.Added).item.id
        first.setCurrent(id)
        File(dir, "$id.jpg").delete()

        val bitmap = dreamBitmap(context, store(dir))
        assertEquals(1920, bitmap.width)
        val middle = bitmap.getPixel(960, 540)
        assertTrue("falls back to the default built-in, not the bare mat", Color.red(middle) > 150 && Color.green(middle) < 80)
    }

    @Test fun `a picture that is not an image leaves the bare mat without crashing`() {
        val bad = FileArtStore(tempDir(), BuiltIns.all, { "not an image".toByteArray() }, FakeCodec())
        val bitmap = dreamBitmap(context, bad)
        assertEquals(1080, bitmap.height)
        near(Mat.DEFAULT_COLOR, bitmap.getPixel(0, 0))
    }
}
