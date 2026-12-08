package dev.jw.tvhome.art

import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/**
 * Mac stand-in for the TV's BitmapFactory codec, for the dev runner: it drives macOS's `sips`, because
 * the Android unit-test classpath has no javax.imageio. Judges the picture by what `sips` decodes it as
 * (JPEG or PNG; the TV also takes WebP), never by the name.
 */
class SipsImageCodec : ImageCodec {
    override fun coverJpeg(bytes: ByteArray, width: Int, height: Int): ByteArray? = withFile(bytes) { src, out ->
        val (w, h) = size(src) ?: return@withFile false
        val tooWide = w.toLong() * height > h.toLong() * width
        val resize = if (tooWide) listOf("--resampleHeight", "$height") else listOf("--resampleWidth", "$width")
        sips(listOf("-s", "format", "jpeg", "-s", "formatOptions", "85") + resize + listOf("--cropToHeightWidth", "$height", "$width", src, "--out", out))
    }

    override fun thumbnailJpeg(bytes: ByteArray, width: Int): ByteArray? = withFile(bytes) { src, out ->
        size(src) ?: return@withFile false
        sips(listOf("-s", "format", "jpeg", "-s", "formatOptions", "80", "--resampleWidth", "$width", src, "--out", out))
    }

    private fun withFile(bytes: ByteArray, block: (String, String) -> Boolean): ByteArray? {
        val dir = Files.createTempDirectory("sips").toFile()
        try {
            val src = File(dir, "in.bin").apply { writeBytes(bytes) }
            val out = File(dir, "out.jpg")
            return if (block(src.path, out.path) && out.exists()) out.readBytes() else null
        } finally {
            dir.deleteRecursively()
        }
    }

    /** Width and height if `sips` reads it as a JPEG or PNG within 60 megapixels, else null. */
    private fun size(path: String): Pair<Int, Int>? {
        val text = run(listOf("-g", "pixelWidth", "-g", "pixelHeight", "-g", "format", path)) ?: return null
        fun field(name: String) = Regex("$name: (\\S+)").find(text)?.groupValues?.get(1)
        val format = field("format")?.lowercase()
        val w = field("pixelWidth")?.toIntOrNull() ?: return null
        val h = field("pixelHeight")?.toIntOrNull() ?: return null
        if (format != "jpeg" && format != "png") return null
        if (w <= 0 || h <= 0 || w.toLong() * h > 60_000_000L) return null
        return w to h
    }

    private fun sips(args: List<String>): Boolean = run(args) != null

    private fun run(args: List<String>): String? {
        val process = ProcessBuilder(listOf("/usr/bin/sips") + args).redirectErrorStream(true).start()
        val output = process.inputStream.readBytes().toString(Charsets.UTF_8)
        if (!process.waitFor(30, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            return null
        }
        return if (process.exitValue() == 0 && !output.contains("Error")) output else null
    }
}
