package dev.jw.tvhome.art

import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Properties

/**
 * The pictures and their settings, kept in [dir]: uploads as `<id>.jpg`, thumbnails in `thumbs/`,
 * choices in `settings.properties`. Plain Java I/O, so the same class runs on the TV and on the Mac.
 */
class FileArtStore(
    private val dir: File,
    private val builtIns: List<BuiltIn>,
    private val builtInBytes: (BuiltIn) -> ByteArray?,
    private val codec: ImageCodec,
    private val clock: Clock = Clock.systemDefaultZone(),
) : ArtStore {
    private val thumbs = File(dir, "thumbs")
    private val settingsFile = File(dir, "settings.properties")
    private val settings = Properties()
    private val listeners = ArrayList<(String) -> Unit>()
    private val matListeners = ArrayList<(Int) -> Unit>()

    init {
        dir.mkdirs()
        thumbs.mkdirs()
        if (settingsFile.exists()) settingsFile.inputStream().use { settings.load(it) }
        if (settings.getProperty(LAST_CHANGE) == null) {
            settings.setProperty(LAST_CHANGE, today().toString())
            save()
        }
    }

    @Synchronized fun addListener(listener: (String) -> Unit) {
        listeners += listener
    }

    @Synchronized fun addMatListener(listener: (Int) -> Unit) {
        matListeners += listener
    }

    @Synchronized override fun matColor(): Int =
        settings.getProperty(MAT_COLOR)?.let { MatShading.parseHex(it) } ?: Mat.DEFAULT_COLOR

    @Synchronized override fun setMatColor(color: Int) {
        val opaque = color or OPAQUE
        settings.setProperty(MAT_COLOR, MatShading.hex(opaque))
        save()
        matListeners.toList().forEach { it(opaque) }
    }

    @Synchronized override fun list(): List<ArtItem> {
        val uploads = dir.listFiles { f -> f.isFile && f.name.matches(UPLOAD_NAME) }.orEmpty()
            .sortedWith(compareBy({ it.lastModified() }, { it.name }))
            .map { uploadItem(it.nameWithoutExtension) }
        return builtIns.map { it.toItem() } + uploads
    }

    /** An upload with its credit, read from `<id>.credit.properties` when one was sent. */
    private fun uploadItem(id: String): ArtItem {
        val file = File(dir, "$id$CREDIT_SUFFIX")
        if (!file.exists()) return ArtItem(id, UNTITLED, "", "", "", "", builtIn = false)
        val p = Properties().apply { file.inputStream().use { load(it) } }
        fun get(key: String) = p.getProperty(key).orEmpty()
        return ArtItem(id, get("title").ifEmpty { UNTITLED }, get("artist"), get("year"), get("source"), get("licence"), builtIn = false)
    }

    @Synchronized override fun current(): String {
        val id = settings.getProperty(CURRENT)
        return if (id != null && list().any { it.id == id }) id else builtIns.first().id
    }

    @Synchronized override fun rotation(): Boolean = settings.getProperty(ROTATION)?.toBooleanStrictOrNull() ?: true

    @Synchronized override fun setRotation(on: Boolean) {
        settings.setProperty(ROTATION, on.toString())
        save()
    }

    @Synchronized override fun setCurrent(id: String): Boolean {
        if (list().none { it.id == id }) return false
        choose(id)
        return true
    }

    /** The first wake (or return to Home) at 09:00 or later on a new day moves to the next picture. */
    @Synchronized fun advanceIfDue(now: LocalDateTime = LocalDateTime.now(clock)): Boolean {
        val last = settings.getProperty(LAST_CHANGE)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        if (!DailyRule.shouldAdvance(rotation(), last, now)) return false
        val ids = list().map { it.id }
        val next = ids[(ids.indexOf(current()) + 1).mod(ids.size)]
        settings.setProperty(CURRENT, next)
        settings.setProperty(LAST_CHANGE, now.toLocalDate().toString())
        save()
        notifyChanged(next)
        return true
    }

    @Synchronized override fun thumbnail(id: String): ByteArray? {
        if (list().none { it.id == id }) return null // ids are only ever looked up in the list, never used as a path first
        val cached = File(thumbs, "$id.jpg")
        if (cached.exists()) return cached.readBytes()
        val source = sourceBytes(id) ?: return null
        val made = codec.thumbnailJpeg(source, THUMB_WIDTH) ?: return null
        cached.writeBytes(made)
        return made
    }

    /** The picture itself, for the screen to decode. */
    @Synchronized fun sourceBytes(id: String): ByteArray? {
        builtIns.firstOrNull { it.id == id }?.let { return builtInBytes(it) }
        if (list().none { it.id == id }) return null
        return File(dir, "$id.jpg").takeIf { it.exists() }?.readBytes()
    }

    @Synchronized override fun addUpload(bytes: ByteArray, credit: Credit?): UploadResult {
        if (list().count { !it.builtIn } >= MAX_UPLOADS) return UploadResult.TooMany
        val jpeg = codec.coverJpeg(bytes, TARGET_W, TARGET_H) ?: return UploadResult.BadImage
        var id: String
        do id = "u" + System.currentTimeMillis().toString(36) + (counter++).toString(36) while (File(dir, "$id.jpg").exists())
        // The credit goes first, so the picture never shows up without it.
        if (credit != null && !credit.isEmpty) {
            val p = Properties()
            p.setProperty("title", credit.title)
            p.setProperty("artist", credit.artist)
            p.setProperty("year", credit.year)
            p.setProperty("source", credit.source)
            p.setProperty("licence", credit.licence)
            File(dir, "$id$CREDIT_SUFFIX").outputStream().use { p.store(it, null) }
        }
        File(dir, "$id.jpg").writeBytes(jpeg)
        return UploadResult.Added(uploadItem(id))
    }

    @Synchronized override fun delete(id: String): Boolean {
        val item = list().firstOrNull { it.id == id } ?: return false
        if (item.builtIn) return false
        val wasCurrent = current() == id
        File(dir, "$id.jpg").delete()
        File(dir, "$id$CREDIT_SUFFIX").delete()
        File(thumbs, "$id.jpg").delete()
        if (wasCurrent) {
            settings.setProperty(CURRENT, builtIns.first().id)
            save()
            notifyChanged(builtIns.first().id)
        }
        return true
    }

    private fun choose(id: String) {
        settings.setProperty(CURRENT, id)
        settings.setProperty(LAST_CHANGE, today().toString()) // a pick from the phone counts as today's change
        save()
        notifyChanged(id)
    }

    private fun notifyChanged(id: String) = listeners.toList().forEach { it(id) }

    private fun today(): LocalDate = LocalDate.now(clock)

    private fun save() {
        val tmp = File(dir, "settings.properties.tmp")
        tmp.outputStream().use { settings.store(it, null) }
        if (!tmp.renameTo(settingsFile)) {
            settingsFile.delete()
            tmp.renameTo(settingsFile)
        }
    }

    companion object {
        const val THUMB_WIDTH = 480
        const val TARGET_W = 1920
        const val TARGET_H = 1080
        const val MAX_UPLOADS = 40
        private const val CURRENT = "current"
        private const val ROTATION = "rotation"
        private const val LAST_CHANGE = "lastChange"
        private const val MAT_COLOR = "matColor"
        private const val OPAQUE = 0xFF000000.toInt()
        private val UPLOAD_NAME = Regex("u[0-9a-z]+\\.jpg")
        private const val CREDIT_SUFFIX = ".credit.properties"
        private const val UNTITLED = "Your picture"
        private var counter = 0
    }
}
