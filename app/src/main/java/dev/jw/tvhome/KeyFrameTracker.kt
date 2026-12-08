package dev.jw.tvhome

/**
 * Bookkeeping for [LatencyProbe], kept free of Android so it can be tested: which frames belong to which
 * key press. Keys arrive on the main thread and frames on the probe's thread, hence the lock.
 */
class KeyFrameTracker(private val windowMs: Long = 500) {

    data class Report(
        val code: Int,
        val eventMs: Long,
        /** Key created -> key reached the window. */
        val dispatchMs: Long,
        /** Key created -> first frame after it finished; null when nothing was drawn. */
        val firstFrameMs: Long?,
        val frames: Int,
        val slowestFrameMs: Long,
    )

    private class Pending(val seq: Int, val code: Int, val eventMs: Long, val dispatchedMs: Long) {
        var firstDoneMs = -1L
        var frames = 0
        var slowestMs = 0L
        fun report() = Report(
            code, eventMs, dispatchedMs - eventMs,
            if (firstDoneMs < 0) null else firstDoneMs - eventMs, frames, slowestMs,
        )
    }

    private val lock = Any()
    private var pending: Pending? = null
    private var seq = 0

    /** A new key. Returns the report of the key before it (closed now) and this key's number. */
    fun key(code: Int, eventMs: Long, dispatchedMs: Long): Pair<Report?, Int> = synchronized(lock) {
        val previous = pending?.report()
        val p = Pending(++seq, code, eventMs, dispatchedMs)
        pending = p
        previous to p.seq
    }

    /** A finished frame: intended vsync and total duration, both in ns on the uptime clock. */
    fun frame(intendedVsyncNs: Long, totalNs: Long) = synchronized(lock) {
        val p = pending ?: return
        if (intendedVsyncNs < p.eventMs * 1_000_000) return
        val doneMs = (intendedVsyncNs + totalNs) / 1_000_000
        if (doneMs - p.eventMs > windowMs) return
        if (p.firstDoneMs < 0) p.firstDoneMs = doneMs
        p.frames++
        p.slowestMs = maxOf(p.slowestMs, totalNs / 1_000_000)
    }

    /** Closes key [number] if it is still the open one (no newer key came). */
    fun close(number: Int): Report? = synchronized(lock) {
        val p = pending ?: return null
        if (p.seq != number) return null
        pending = null
        p.report()
    }
}
