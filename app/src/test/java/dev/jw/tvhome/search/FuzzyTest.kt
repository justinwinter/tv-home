package dev.jw.tvhome.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FuzzyTest {

    @Test fun speechSlips() {
        assertEquals(1.0, Fuzzy.match("gilmore girl", "Gilmore Girls").score, 1e-9)
        assertEquals(1.0, Fuzzy.match("toy story three", "Toy Story 3").score, 1e-9)
        assertEquals(1.0, Fuzzy.match("disney plus", "Disney+").score, 1e-9)
        assertTrue(Fuzzy.match("the mandolorian", "The Mandalorian").score > 0.9)
    }

    @Test fun exactBeatsLonger() {
        val exact = Fuzzy.match("gilmore girl", "Gilmore Girls").score
        val longer = Fuzzy.match("gilmore girl", "Gilmore Girls: A Year in the Life").score
        assertTrue(exact > longer)
        val three = Fuzzy.match("toy story 3", "Toy Story 3").score
        val one = Fuzzy.match("toy story 3", "Toy Story").score
        assertTrue(three > one)
    }

    @Test fun leftoverWordsPointAtAnEpisode() {
        val m = Fuzzy.match("paw patrol christmas", "PAW Patrol")
        assertTrue(m.score > 0.8)
        assertEquals(listOf("christma"), m.leftover)
    }

    @Test fun unrelatedTitlesScoreLow() {
        assertTrue(Fuzzy.match("the office", "Happy Gilmore").score < 0.5)
        assertTrue(Fuzzy.match("bluey", "Stranger Things").score < 0.5)
    }
}
