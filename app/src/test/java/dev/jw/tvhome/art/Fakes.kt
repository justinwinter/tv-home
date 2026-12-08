package dev.jw.tvhome.art

import java.io.File
import java.nio.file.Files
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** A clock the test can move. */
class MutableClock(var instant: Instant) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId?): Clock = this
    override fun instant(): Instant = instant
}

/** "Decodes" anything that does not start with BAD. */
class FakeCodec : ImageCodec {
    override fun coverJpeg(bytes: ByteArray, width: Int, height: Int): ByteArray? =
        if (bytes.take(3) == "BAD".toByteArray().toList()) null else "cover:".toByteArray() + bytes

    override fun thumbnailJpeg(bytes: ByteArray, width: Int): ByteArray? = "thumb:${bytes.size}".toByteArray()
}

fun tempDir(): File = Files.createTempDirectory("art-test").toFile().also { it.deleteOnExit() }

fun newStore(dir: File = tempDir(), clock: Clock = MutableClock(Instant.parse("2026-12-04T15:00:00Z"))) =
    FileArtStore(dir, BuiltIns.all, { "pic:${it.id}".toByteArray() }, FakeCodec(), clock)
