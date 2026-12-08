package dev.jw.tvhome.art

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

class DailyRuleTest {
    private val day1 = LocalDate.of(2026, 12, 4)

    @Test fun `same day does not advance, even long after 9`() {
        assertFalse(DailyRule.shouldAdvance(true, day1, LocalDateTime.of(2026, 12, 4, 21, 0)))
    }

    @Test fun `next day before 9 does not advance`() {
        assertFalse(DailyRule.shouldAdvance(true, day1, LocalDateTime.of(2026, 12, 5, 8, 59)))
    }

    @Test fun `next day from 9 on advances`() {
        assertTrue(DailyRule.shouldAdvance(true, day1, LocalDateTime.of(2026, 12, 5, 9, 0)))
        assertTrue(DailyRule.shouldAdvance(true, day1, LocalDateTime.of(2026, 12, 5, 22, 30)))
    }

    @Test fun `several days away still advances`() {
        assertTrue(DailyRule.shouldAdvance(true, day1, LocalDateTime.of(2026, 12, 9, 10, 0)))
    }

    @Test fun `rotation off never advances`() {
        assertFalse(DailyRule.shouldAdvance(false, day1, LocalDateTime.of(2026, 12, 20, 12, 0)))
    }

    @Test fun `no last change on record does not advance`() {
        assertFalse(DailyRule.shouldAdvance(true, null, LocalDateTime.of(2026, 12, 5, 12, 0)))
    }

    @Test fun `a clock that went backwards does not advance`() {
        assertFalse(DailyRule.shouldAdvance(true, LocalDate.of(2026, 12, 10), LocalDateTime.of(2026, 12, 5, 12, 0)))
    }

    @Test fun `the store advances once per day and wraps round the set`() {
        val clock = MutableClock(Instant.parse("2026-12-04T15:00:00Z")) // UTC, so local time is the same
        val store = newStore(clock = clock)
        val ids = BuiltIns.all.map { it.id }
        assertEquals(ids[0], store.current())

        assertFalse(store.advanceIfDue(LocalDateTime.of(2026, 12, 4, 16, 0))) // same day
        assertFalse(store.advanceIfDue(LocalDateTime.of(2026, 12, 5, 8, 0))) // before 9
        assertTrue(store.advanceIfDue(LocalDateTime.of(2026, 12, 5, 9, 5)))
        assertEquals(ids[1], store.current())
        assertFalse(store.advanceIfDue(LocalDateTime.of(2026, 12, 5, 20, 0))) // once only
        assertTrue(store.advanceIfDue(LocalDateTime.of(2026, 12, 6, 9, 0)))
        assertTrue(store.advanceIfDue(LocalDateTime.of(2026, 12, 7, 9, 0)))
        assertTrue(store.advanceIfDue(LocalDateTime.of(2026, 12, 8, 9, 0)))
        assertEquals(ids[0], store.current()) // wrapped
    }

    @Test fun `rotation off leaves the picture alone`() {
        val store = newStore()
        store.setRotation(false)
        assertFalse(store.advanceIfDue(LocalDateTime.of(2026, 12, 9, 12, 0)))
        assertEquals(BuiltIns.DEFAULT_ID, store.current())
    }

    @Test fun `a pick from the phone counts as today's change`() {
        val clock = MutableClock(Instant.parse("2026-12-05T07:30:00Z"))
        val store = newStore(clock = clock)
        store.setCurrent(BuiltIns.all[2].id)
        assertFalse(store.advanceIfDue(LocalDateTime.of(2026, 12, 5, 9, 30))) // picked this morning: it stays today
        assertTrue(store.advanceIfDue(LocalDateTime.of(2026, 12, 6, 9, 30)))
        assertEquals(BuiltIns.all[3].id, store.current())
    }
}
