package dev.jw.tvhome

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val DAY = UsageRanking.DAY_MS
private const val NOW = 100 * DAY + 12 * 3_600_000L

/** UsageStats stand-in: [events] when permitted, null when not. Records what it was asked. */
private class FakeUsage(var events: List<Launch>?) : UsageSource {
    var asked = 0
    var since = 0L
    override fun launches(since: Long, until: Long): List<Launch>? {
        asked++
        this.since = since
        return events?.filter { it.at in since..until }
    }
}

private class MemStore : RankStore {
    override var order: List<String> = emptyList()
    override var lastRankAt = 0L
    override var lastScanAt = 0L
    override var ledger: Map<String, Int> = emptyMap()
}

/** [pkg] opened [n] times, one per day, [daysAgo] days back, each launch broken up by a visit to Home. */
private fun opens(pkg: String, n: Int, daysAgo: Int = 1): List<Launch> =
    (0 until n).flatMap { i ->
        val at = NOW - daysAgo * DAY + i * 60_000L
        listOf(Launch(pkg, at), Launch("dev.jw.tvhome", at + 1_000L))
    }

class UsageRankingTest {
    private val base = listOf("youtube", "netflix", "disney", "hbo", "hulu", "prime", "peacock")
    private var clock = NOW

    private fun order(usage: FakeUsage, store: MemStore = MemStore()) = RowOrder(usage, store) { clock }

    @Test
    fun rowIsOrderedByLaunchesMostUsedFirst() {
        val usage = FakeUsage(opens("peacock", 12) + opens("netflix", 8) + opens("disney", 3) + opens("youtube", 1))
        val shown = order(usage).refresh(base, onRow = false)
        assertEquals(listOf("peacock", "netflix", "disney", "youtube", "hbo", "hulu", "prime"), shown)
    }

    @Test
    fun recentUseCountsMoreThanOldUse() {
        // 6 launches long ago versus 4 this week: with a 10-day half-life the recent app leads.
        val usage = FakeUsage(opens("netflix", 6, daysAgo = 25) + opens("youtube", 4, daysAgo = 2))
        val shown = order(usage).refresh(base, onRow = false)
        assertEquals("youtube", shown[0])
        assertEquals("netflix", shown[1])
    }

    @Test
    fun anActivityHoppingWithinOneAppIsOneLaunch() {
        val hops = listOf(Launch("netflix", NOW - 100), Launch("netflix", NOW - 90), Launch("netflix", NOW - 80), Launch("hulu", NOW - 70))
        assertEquals(listOf("netflix", "hulu"), UsageRanking.collapse(hops).map { it.pkg })
    }

    @Test
    fun theRemoteButtonLaunchesCountLikeAnyOther() {
        // The YouTube and Netflix buttons start those apps outside Home; UsageStats still sees them come to the front.
        val usage = FakeUsage(opens("com.google.android.youtube.tv", 9) + opens("com.netflix.ninja", 5))
        val b = listOf("com.netflix.ninja", "com.google.android.youtube.tv")
        assertEquals(b.reversed(), order(usage).refresh(b, onRow = false))
    }

    @Test
    fun aCloseRaceDoesNotSwapButAClearLeadDoes() {
        val store = MemStore()
        val usage = FakeUsage(opens("youtube", 10) + opens("netflix", 11)) // netflix leads by 10%
        val r = order(usage, store)
        assertEquals(listOf("youtube", "netflix"), r.refresh(listOf("youtube", "netflix"), onRow = false))
        clock += 2 * DAY
        usage.events = usage.events!! + opens("netflix", 14, daysAgo = 0) // now netflix leads by far more than 20%
        assertEquals(listOf("netflix", "youtube"), r.refresh(listOf("youtube", "netflix"), onRow = false))
    }

    @Test
    fun anOrderAlreadyOnScreenSurvivesALeadUnderTwentyPercent() {
        val store = MemStore().apply { order = listOf("netflix", "youtube"); ledger = emptyMap() }
        val usage = FakeUsage(opens("youtube", 11) + opens("netflix", 10)) // youtube leads by 10%
        assertEquals(listOf("netflix", "youtube"), order(usage, store).refresh(listOf("youtube", "netflix"), onRow = false))
    }

    @Test
    fun noPermissionKeepsTheFixedOrderAndStoresNothing() {
        val store = MemStore()
        val usage = FakeUsage(null)
        val r = order(usage, store)
        assertEquals(base, r.refresh(base, onRow = false))
        assertEquals(base, r.current(base))
        assertFalse(r.active)
        assertEquals(0L, store.lastRankAt)
        assertTrue(store.ledger.isEmpty())
    }

    @Test
    fun permissionArrivingLaterStartsRankingOnTheNextTry() {
        val usage = FakeUsage(null)
        val r = order(usage)
        assertEquals(base, r.refresh(base, onRow = false))
        usage.events = opens("hulu", 5)
        assertEquals("hulu", r.refresh(base, onRow = false)[0]) // no lastRankAt was stored, so it is not held back a day
    }

    @Test
    fun emptyDataKeepsTheFixedOrder() {
        val usage = FakeUsage(emptyList())
        val r = order(usage)
        assertEquals(base, r.refresh(base, onRow = false))
        assertFalse(r.active)
    }

    @Test
    fun theOrderNeverMovesWhileTheUserIsOnTheRow() {
        val usage = FakeUsage(opens("peacock", 9))
        val r = order(usage)
        assertEquals(base, r.refresh(base, onRow = true))
        assertEquals(0, usage.asked) // not even looked at
        assertEquals("peacock", r.refresh(base, onRow = false)[0])
    }

    @Test
    fun theOrderIsWorkedOutAtMostOnceADay() {
        val usage = FakeUsage(opens("peacock", 9))
        val r = order(usage)
        r.refresh(base, onRow = false)
        usage.events = usage.events!! + opens("hulu", 40, daysAgo = 0)
        clock += 3_600_000L
        assertEquals("peacock", r.refresh(base, onRow = false)[0])
        assertEquals(1, usage.asked)
        clock += DAY
        assertEquals("hulu", r.refresh(base, onRow = false)[0])
    }

    @Test
    fun launchesAreCountedOnceEvenWhenScansOverlapTheWindow() {
        val usage = FakeUsage(opens("netflix", 4))
        val store = MemStore()
        val r = order(usage, store)
        r.refresh(base, onRow = false)
        clock += DAY
        r.refresh(base, onRow = false)
        assertEquals(4, store.ledger.filterKeys { it.startsWith("netflix|") }.values.sum())
        assertEquals(NOW, usage.since) // the second scan began where the first ended
    }

    @Test
    fun daysOutsideThirtyFallOutOfTheCount() {
        val store = MemStore()
        val usage = FakeUsage(opens("netflix", 5, daysAgo = 29))
        val r = order(usage, store)
        r.refresh(base, onRow = false)
        clock += 3 * DAY
        r.refresh(base, onRow = false)
        assertTrue(store.ledger.isEmpty())
    }

    @Test
    fun appsThatLeaveOrJoinRowOneAreHandled() {
        val usage = FakeUsage(opens("peacock", 5))
        val r = order(usage)
        r.refresh(base, onRow = false)
        val edited = base - "hbo" + "newapp"
        assertEquals(listOf("peacock", "youtube", "netflix", "disney", "hulu", "prime", "newapp"), r.current(edited))
    }
}
