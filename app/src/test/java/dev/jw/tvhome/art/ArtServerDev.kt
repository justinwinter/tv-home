package dev.jw.tvhome.art

import java.io.File
import java.net.InetAddress
import java.nio.file.Files

/**
 * Try the phone picker on the Mac: the same page and the same server code as the TV, on
 * http://127.0.0.1:8765, against a temp folder pre-filled with the four pictures.
 * Run it with scripts/art-server-dev.sh (Ctrl-C to stop; the temp folder is deleted).
 */
fun main(args: Array<String>) {
    val root = File(args.firstOrNull() ?: ".")
    val port = args.getOrNull(1)?.toInt() ?: System.getenv("ART_PORT")?.toInt() ?: 8765
    val drawables = File(root, "app/src/main/res/drawable-nodpi")
    val pageFile = File(root, "app/src/main/assets/art/index.html")

    val temp = Files.createTempDirectory("art-server-dev").toFile()
    val builtInDir = File(temp, "builtin").apply { mkdirs() }
    BuiltIns.all.forEach { File(drawables, it.fileName).copyTo(File(builtInDir, it.fileName)) }
    Runtime.getRuntime().addShutdownHook(Thread { temp.deleteRecursively() })

    val store = FileArtStore(
        dir = File(temp, "art"),
        builtIns = BuiltIns.all,
        builtInBytes = { File(builtInDir, it.fileName).readBytes() },
        codec = SipsImageCodec(),
    )
    // The page is read on every request, so editing app/src/main/assets/art/index.html shows on reload.
    val server = ArtServer(port, ArtHttp(store, { pageFile.readBytes() }), InetAddress.getByName("127.0.0.1"), log = ::println)
    if (!server.start()) {
        System.err.println("Could not listen on 127.0.0.1:$port (is the dev server already running?)")
        kotlin.system.exitProcess(1)
    }
    println("Art picker: http://127.0.0.1:$port   (temp folder $temp; Ctrl-C to stop)")
    Thread.currentThread().join()
}
