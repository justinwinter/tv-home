package dev.jw.tvhome.art

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FileArtStoreTest {
    @Test fun `starts on Church with rotation on and the four built-ins`() {
        val store = newStore()
        assertEquals("church-el-rio-de-luz", store.current())
        assertTrue(store.rotation())
        assertEquals(4, store.list().size)
        assertTrue(store.list().all { it.builtIn })
    }

    @Test fun `choices survive a restart`() {
        val dir = tempDir()
        newStore(dir).apply { setCurrent("bierstadt-lake-lucerne"); setRotation(false) }
        val again = newStore(dir)
        assertEquals("bierstadt-lake-lucerne", again.current())
        assertFalse(again.rotation())
    }

    @Test fun `an unknown id is refused`() {
        val store = newStore()
        assertFalse(store.setCurrent("nope"))
        assertFalse(store.setCurrent("../settings"))
        assertEquals(BuiltIns.DEFAULT_ID, store.current())
    }

    @Test fun `uploads are added, can be picked, and can be deleted`() {
        val store = newStore()
        val added = store.addUpload("photo".toByteArray()) as UploadResult.Added
        assertFalse(added.item.builtIn)
        assertEquals(5, store.list().size)
        assertEquals(added.item.id, store.list().last().id)
        assertTrue(store.setCurrent(added.item.id))
        assertArrayEquals("cover:photo".toByteArray(), store.sourceBytes(added.item.id))
        assertTrue(store.thumbnail(added.item.id)!!.isNotEmpty())

        assertTrue(store.delete(added.item.id))
        assertEquals(4, store.list().size)
        assertEquals(BuiltIns.DEFAULT_ID, store.current()) // deleting the current one falls back to the default
        assertNull(store.thumbnail(added.item.id))
    }

    @Test fun `an upload sent with a credit keeps it across a restart, and loses it when deleted`() {
        val dir = tempDir()
        val credit = Credit("Red School House (Country Scene)", "George Henry Durrie", "1858", "The Met", "Public domain")
        val added = newStore(dir).addUpload("photo".toByteArray(), credit) as UploadResult.Added
        assertEquals("Red School House (Country Scene)", added.item.title)

        val again = newStore(dir).list().single { it.id == added.item.id } // read back from disk
        assertEquals("George Henry Durrie", again.artist)
        assertEquals("1858", again.year)
        assertEquals("The Met", again.source)
        assertEquals("Public domain", again.licence)
        assertFalse(again.builtIn)

        assertTrue(newStore(dir).delete(added.item.id))
        assertEquals(emptyList<String>(), dir.listFiles { f -> f.name.startsWith(added.item.id) }.orEmpty().map(File::getName))
    }

    @Test fun `an upload without a credit is still Your picture`() {
        val store = newStore()
        val plain = store.addUpload("photo".toByteArray()) as UploadResult.Added
        val blank = store.addUpload("photo2".toByteArray(), Credit("  ")) as UploadResult.Added
        assertEquals("Your picture", plain.item.title)
        assertEquals("Your picture", blank.item.title)
        assertEquals("", blank.item.artist)
    }

    @Test fun `credit text is cleaned and capped`() {
        val c = Credit("  Title\nwith\u0000breaks  ", "A".repeat(500))
        assertEquals("Titlewithbreaks", c.title)
        assertEquals(Credit.MAX, c.artist.length)
    }

    @Test fun `something that does not decode is not saved`() {
        val dir = tempDir()
        val store = newStore(dir)
        assertTrue(store.addUpload("BAD data".toByteArray()) is UploadResult.BadImage)
        assertEquals(4, store.list().size)
        assertEquals(emptyList<String>(), dir.listFiles { f -> f.name.startsWith("u") }.orEmpty().map(File::getName))
    }

    @Test fun `built-ins cannot be deleted`() {
        val store = newStore()
        assertFalse(store.delete(BuiltIns.DEFAULT_ID))
        assertEquals(4, store.list().size)
    }

    @Test fun `a thumbnail is made once and then served from the cache`() {
        val dir = tempDir()
        val store = newStore(dir)
        val first = store.thumbnail("cole-view-of-florence")!!
        assertTrue(File(dir, "thumbs/cole-view-of-florence.jpg").exists())
        assertArrayEquals(first, store.thumbnail("cole-view-of-florence"))
    }

    @Test fun `listeners hear about a change`() {
        val store = newStore()
        val heard = mutableListOf<String>()
        store.addListener { heard += it }
        store.setCurrent("inness-tiber-perugia")
        assertEquals(listOf("inness-tiber-perugia"), heard)
    }
}
