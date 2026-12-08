package dev.jw.tvhome

import kotlin.math.pow

/** One time an app came to the front: the package and the epoch millisecond. */
data class Launch(val pkg: String, val at: Long)

/**
 * Where launches come from. Android's UsageStats in the app; a fake in tests.
 * [launches] returns null when the app may not read usage (permission missing).
 */
interface UsageSource {
    fun launches(since: Long, until: Long): List<Launch>?
}

/** What survives between runs: the order on screen, when it was last worked out, and the daily launch counts. */
interface RankStore {
    var order: List<String>
    var lastRankAt: Long
    var lastScanAt: Long
    var ledger: Map<String, Int> // "pkg|epochDay" -> launches that day
}

/** The maths of ranking, with no Android in it. */
object UsageRanking {
    const val DAY_MS = 86_400_000L
    const val WINDOW_DAYS = 30
    const val HALF_LIFE_DAYS = 10.0

    /** A swap needs the lower app to lead by this much (20%). */
    const val MARGIN = 1.2

    /**
     * Android reports every activity of an app coming to the front. Going from one screen of an app to
     * another is not a new launch, so a run of the same package counts once.
     */
    fun collapse(events: List<Launch>): List<Launch> {
        val out = ArrayList<Launch>()
        for (e in events.sortedBy { it.at }) if (out.lastOrNull()?.pkg != e.pkg) out.add(e)
        return out
    }

    fun day(at: Long): Long = Math.floorDiv(at, DAY_MS)

    private fun key(pkg: String, day: Long) = "$pkg|$day"

    fun addToLedger(ledger: Map<String, Int>, launches: List<Launch>): Map<String, Int> {
        val out = HashMap(ledger)
        for (l in launches) out.merge(key(l.pkg, day(l.at)), 1, Int::plus)
        return out
    }

    /** Drops days that fell out of the window. */
    fun prune(ledger: Map<String, Int>, now: Long): Map<String, Int> {
        val oldest = day(now) - WINDOW_DAYS
        return ledger.filterKeys { it.substringAfterLast('|').toLongOrNull()?.let { d -> d > oldest } == true }
    }

    /** Launches per package, each weighted by 0.5 ^ (age in days / half-life): recent use counts more. */
    fun scores(ledger: Map<String, Int>, now: Long): Map<String, Double> {
        val today = day(now)
        val out = HashMap<String, Double>()
        for ((k, n) in ledger) {
            val pkg = k.substringBeforeLast('|')
            val d = k.substringAfterLast('|').toLongOrNull() ?: continue
            val age = (today - d).coerceAtLeast(0)
            if (age >= WINDOW_DAYS) continue
            out.merge(pkg, n * 0.5.pow(age / HALF_LIFE_DAYS), Double::plus)
        }
        return out
    }

    /**
     * Reorders [current] by [scores] without flicker: starting from the order now on screen, an app moves
     * above its neighbour only when it leads by [MARGIN] (an app with a score always beats one with none).
     */
    fun order(current: List<String>, scores: Map<String, Double>): List<String> {
        val list = current.toMutableList()
        fun s(i: Int) = scores[list[i]] ?: 0.0
        var moved = true
        var guard = list.size * list.size + 1
        while (moved && guard-- > 0) {
            moved = false
            for (i in 1 until list.size) {
                if (s(i) > 0.0 && s(i) >= s(i - 1) * MARGIN) {
                    list.add(i - 1, list.removeAt(i))
                    moved = true
                }
            }
        }
        return list
    }
}

/**
 * Row one's order. Shows the saved order until usage data is available, then follows it, but only
 * once a day and only when the user is not on the row, so the tiles never move under the remote.
 */
class RowOrder(
    private val usage: UsageSource,
    private val store: RankStore,
    private val now: () -> Long,
) {
    /** The order to draw for [base] (the apps in row one, in their saved order): the ranked order where known. */
    fun current(base: List<String>): List<String> = reconcile(store.order, base)

    /** True once a ranking has been stored: the saved order is then no longer what is shown. */
    val active: Boolean get() = store.lastRankAt > 0L

    /**
     * Re-ranks when a day has passed since the last time and [onRow] is false. Returns the order to draw.
     * Without permission, or with no launches at all, [base] is returned untouched.
     */
    fun refresh(base: List<String>, onRow: Boolean): List<String> {
        val t = now()
        val shown = reconcile(store.order, base)
        if (onRow || t - store.lastRankAt < UsageRanking.DAY_MS) return shown
        val since = maxOf(store.lastScanAt, t - UsageRanking.WINDOW_DAYS * UsageRanking.DAY_MS)
        val fresh = usage.launches(since, t) ?: return shown // no permission: keep what we have
        val ledger = UsageRanking.prune(UsageRanking.addToLedger(store.ledger, UsageRanking.collapse(fresh)), t)
        store.ledger = ledger
        store.lastScanAt = t
        val scores = UsageRanking.scores(ledger, t)
        if (scores.isEmpty()) return shown // empty data: fixed order
        val ranked = UsageRanking.order(shown, scores)
        store.order = ranked
        store.lastRankAt = t
        return ranked
    }

    /** The stored order, minus apps that left the row, plus apps that joined it (at the end, in [base] order). */
    private fun reconcile(stored: List<String>, base: List<String>): List<String> {
        if (stored.isEmpty()) return base
        val inRow = base.toSet()
        return stored.filter { it in inRow } + base.filter { it !in stored }
    }
}
