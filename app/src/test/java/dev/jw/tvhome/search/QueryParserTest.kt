package dev.jw.tvhome.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QueryParserTest {

    private fun check(said: String, title: String, season: Int? = null, episode: Int? = null, app: String? = null) {
        val q = QueryParser.parse(said)
        assertEquals("title for \"$said\"", title, q.title)
        assertEquals("season for \"$said\"", season, q.season)
        assertEquals("episode for \"$said\"", episode, q.episode)
        assertEquals("app for \"$said\"", app, q.app?.key)
    }

    // Transcripts as Moonshine base wrote them on the Mac (see tv-launcher/VOICE.md).
    @Test fun moonshineTranscripts() {
        check("Paw Patrol Christmas.", "paw patrol christmas")
        check("Gilmore Girl Season 2 Episode 3.", "gilmore girl", 2, 3)
        check("The office.", "the office")
        check("Play Bluey on Disney+.", "bluey", app = "disney")
        check("Put on Stranger Things Season 4 Episode 1.", "stranger things", 4, 1)
        check("Watch the Mandalorian", "the mandalorian")
        check("Toy Story Three.", "toy story 3")
        check("Bluey Christmas.", "bluey christmas")
    }

    @Test fun spokenNumbers() {
        check("gilmore girls season two episode three", "gilmore girls", 2, 3)
        check("gilmore girls s2e3", "gilmore girls", 2, 3)
        check("gilmore girls S02E03", "gilmore girls", 2, 3)
        check("gilmore girls season 2, episode 3", "gilmore girls", 2, 3)
        check("episode three of season two of gilmore girls", "gilmore girls", 2, 3)
        check("the third episode of the second season of gilmore girls", "gilmore girls", 2, 3)
        check("grey's anatomy season twenty one episode four", "greys anatomy", 21, 4)
        check("the office season three", "the office", 3, null)
        check("bluey episode twelve", "bluey", null, 12)
    }

    @Test fun titleWithoutEpisodeHasNone() {
        val q = QueryParser.parse("The Office")
        assertNull(q.season)
        assertNull(q.episode)
        assertNull(q.app)
    }

    @Test fun appNames() {
        check("stranger things on netflix", "stranger things", app = "netflix")
        check("can you play the office on peacock please", "the office", app = "peacock")
        check("i want to watch the last of us on hbo max", "the last of us", app = "max")
        check("put on the masters on youtube tv", "the masters", app = "youtubetv")
        check("reacher on amazon prime video", "reacher", app = "prime")
        // "on" inside a title is not an app.
        check("once upon a time", "once upon a time")
        check("love on the spectrum", "love on the spectrum")
    }

    @Test fun keepsBothNumberForms() {
        val q = QueryParser.parse("Toy Story Three.")
        assertEquals("toy story 3", q.title)
        assertEquals("toy story three", q.titleWords)
        assertEquals("rogue one", QueryParser.parse("rogue one").titleWords)
        assertEquals("ocean 11", QueryParser.parse("ocean 11").titleWords)
    }

    @Test fun movieWord() {
        check("play the movie frozen", "frozen")
        check("watch the show bluey", "bluey")
        check("watchmen", "watchmen")
    }
}
