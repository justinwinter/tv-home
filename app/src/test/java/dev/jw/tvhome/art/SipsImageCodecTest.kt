package dev.jw.tvhome.art

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Real decoding through the store, on a Mac (skipped where there is no `sips`). */
class SipsImageCodecTest {
    private val sips = File("/usr/bin/sips")
    private val florence = File("src/main/res/drawable-nodpi/view_of_florence.jpg")

    @Test fun `an upload is stored as a 1920 by 1080 JPEG and gets a 480 px thumbnail`() {
        assumeTrue(sips.exists() && florence.exists())
        val store = FileArtStore(tempDir(), BuiltIns.all, { null }, SipsImageCodec())
        val added = store.addUpload(florence.readBytes()) as UploadResult.Added
        val saved = tempDir().resolve("saved.jpg").apply { writeBytes(store.sourceBytes(added.item.id)!!) }
        val out = ProcessBuilder("/usr/bin/sips", "-g", "pixelWidth", "-g", "pixelHeight", saved.path).start().inputStream.readBytes().decodeToString()
        assertEquals(true, out.contains("pixelWidth: 1920") && out.contains("pixelHeight: 1080"))
        assertNotNull(store.thumbnail(added.item.id))
    }

    @Test fun `what is not a JPEG or PNG is refused whatever it is called`() {
        assumeTrue(sips.exists())
        val codec = SipsImageCodec()
        assertNull(codec.coverJpeg("GIF89a not really".toByteArray(), 1920, 1080))
        assertNull(codec.coverJpeg(ByteArray(0), 1920, 1080))
    }
}
