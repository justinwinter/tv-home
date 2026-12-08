package dev.jw.tvhome.art

import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * A tiny LAN web server. One thread sits blocked in accept() (no idle CPU); each request runs on a
 * short-lived worker that exits when it is done. No outbound connections.
 */
class ArtServer(
    private val port: Int,
    private val http: ArtHttp,
    private val bindTo: InetAddress? = null, // null: every interface (the TV); the Mac dev runner binds loopback
    private val log: (String) -> Unit = {},
) {
    @Volatile private var socket: ServerSocket? = null

    private val workers = ThreadPoolExecutor(4, 4, 20, TimeUnit.SECONDS, LinkedBlockingQueue(32)) { r ->
        Thread(r, "art-worker").apply { isDaemon = true }
    }.apply { allowCoreThreadTimeOut(true) }

    /** The port actually bound (differs from the one asked for only when that was 0, in tests). */
    val boundPort: Int get() = socket?.localPort ?: -1

    /** Binds and starts listening. False (and a log line) if the port is taken. Safe to call again. */
    @Synchronized
    fun start(): Boolean {
        if (socket != null) return true
        val server = try {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(bindTo, port))
            }
        } catch (e: Exception) {
            log("art server: cannot listen on $port: ${e.message}")
            return false
        }
        socket = server
        Thread({ acceptLoop(server) }, "art-accept").apply { isDaemon = true }.start()
        return true
    }

    @Synchronized
    fun stop() {
        socket?.close()
        socket = null
        workers.shutdownNow()
    }

    private fun acceptLoop(server: ServerSocket) {
        while (!server.isClosed) {
            val client = try {
                server.accept()
            } catch (e: Exception) {
                if (!server.isClosed) log("art server: accept failed: ${e.message}")
                break
            }
            try {
                workers.execute { handle(client) }
            } catch (_: RejectedExecutionException) {
                client.close()
            }
        }
    }

    private fun handle(client: Socket) {
        client.use {
            try {
                it.soTimeout = 15_000
                http.serve(it.getInputStream().buffered(), it.getOutputStream(), it.inetAddress)
            } catch (e: Exception) {
                log("art server: request failed: ${e.message}")
            }
        }
    }
}
