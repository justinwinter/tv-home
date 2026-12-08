package dev.jw.tvhome.search

import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * The whole search path (parser, catalog client, real HTTP, disk cache, matcher, app filter) against a
 * local stand-in for JustWatch that serves answers recorded from the real endpoint on 2026-12-04.
 */
class SearchEngineTest {

    @get:Rule val temp = TemporaryFolder()

    private lateinit var server: MockWebServer
    private val calls = AtomicInteger()
    @Volatile private var mode = "ok" // ok | error | slow

    /** Apps on the living-room TV (TCL 55A400U), 2026-12-04. */
    private val installed = setOf(
        "com.netflix.ninja", "com.amazon.amazonvideo.livingroom", "com.google.android.youtube.tv",
        "com.google.android.youtube.tvunplugged", "com.disney.disneyplus", "com.wbd.stream",
        "com.hulu.livingroomplus", "com.tubitv", "com.peacocktv.peacockandroid",
    )

    @Before fun start() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                calls.incrementAndGet()
                when (mode) {
                    "error" -> return MockResponse().setResponseCode(500)
                    "slow" -> return answer(request).setHeadersDelay(1500, TimeUnit.MILLISECONDS)
                }
                return answer(request)
            }
        }
        server.start()
    }

    private fun answer(request: RecordedRequest): MockResponse {
        val vars = JSONObject(request.body.readUtf8()).getJSONObject("variables")
        val name = if (vars.has("id")) {
            "episodes-${vars.getString("id")}"
        } else {
            "search-" + vars.getJSONObject("filter").getString("searchQuery").replace(' ', '-')
        }
        val body = javaClass.getResourceAsStream("/justwatch/$name.json")?.readBytes()
            ?: """{"data":{"popularTitles":{"edges":[]}}}""".toByteArray()
        return MockResponse().setBody(Buffer().write(body))
    }

    @After fun stop() = server.shutdown()

    private fun engine(readTimeoutMs: Int = 6000): SearchEngine {
        val http = CachingPost(HttpJsonPost(readTimeoutMs = readTimeoutMs), temp.root)
        val catalog = JustWatchCatalog(http, endpoint = server.url("/graphql").toString())
        return SearchEngine(catalog, installed)
    }

    private fun apps(r: SearchResult) = r.options.map { it.app.key }

    @Test fun gilmoreGirlsSeason2Episode3OpensTheEpisode() {
        val top = engine().search("Gilmore Girl Season 2 Episode 3.").results.first()
        assertEquals("Gilmore Girls", top.title)
        assertEquals("Season 2 · Episode 3 · Red Light on the Wedding Night", top.detail)
        assertFalse(top.opensShow)
        assertTrue(apps(top).containsAll(listOf("hulu", "prime")))
        val hulu = top.options.first { it.app.key == "hulu" }
        assertEquals("https://www.hulu.com/watch/5008306d-4cc0-4913-b04d-4260efbccfdc", hulu.links.first())
    }

    @Test fun pawPatrolChristmasFindsChristmasEpisodes() {
        val results = engine().search("Paw Patrol Christmas.").results
        val top = results.first()
        assertEquals("PAW Patrol", top.title)
        assertTrue(top.detail, top.detail.contains("Christmas"))
        // No installed app links the episode itself, so its buttons open the show.
        assertTrue(top.opensShow)
        assertTrue(apps(top).contains("netflix"))
        // The movie "A Paw Patrol Christmas" is only on Paramount+ (not installed): listed, but last.
        val movie = results.first { it.title == "A Paw Patrol Christmas" }
        assertTrue(movie.options.isEmpty())
        assertTrue(results.indexOf(movie) > results.indexOfLast { it.options.isNotEmpty() })
    }

    @Test fun theOfficeIsOnPeacock() {
        val top = engine().search("The office.").results.first()
        assertEquals("The Office", top.title)
        assertEquals("peacock", apps(top).first())
    }

    @Test fun namedAppComesFirst() {
        val top = engine().search("Play Bluey on Disney+.").results.first()
        assertEquals("Bluey", top.title)
        assertEquals("disney", apps(top).first())
    }

    @Test fun strangerThingsEpisodeOnNetflix() {
        val top = engine().search("Put on Stranger Things Season 4 Episode 1.").results.first()
        assertEquals("Stranger Things", top.title)
        assertTrue(top.detail, top.detail.startsWith("Season 4 · Episode 1"))
        assertEquals(listOf("netflix"), apps(top))
    }

    @Test fun spokenNumberInTitle() {
        val top = engine().search("Toy Story Three.").results.first()
        assertEquals("Toy Story 3", top.title)
        assertEquals("disney", apps(top).first())
    }

    @Test fun neverOffersRentOrBuyOrAppsNotInstalled() {
        val all = listOf("Paw Patrol Christmas.", "The office.", "Watch the Mandalorian", "Bluey Christmas.")
            .flatMap { engine().search(it).results }
        val keys = all.flatMap { r -> r.options.map { it.app } }.toSet()
        assertTrue(keys.all { app -> app.packages.any { it in installed } })
    }

    @Test fun serverErrorMeansOffline() {
        mode = "error"
        val outcome = engine().search("The office.")
        assertTrue(outcome.offline)
        assertTrue(outcome.results.isEmpty())
        assertEquals("the office", outcome.query.title)
    }

    @Test fun slowServerTimesOutAsOffline() {
        mode = "slow"
        val outcome = engine(readTimeoutMs = 300).search("The office.")
        assertTrue(outcome.offline)
    }

    @Test fun cachedAnswerSurvivesAnOutage() {
        val e = engine()
        assertEquals("The Office", e.search("The office.").results.first().title)
        val before = calls.get()
        assertEquals("The Office", e.search("The office.").results.first().title)
        assertEquals("second search comes from the cache", before, calls.get())
        mode = "error"
        assertEquals("The Office", engine().search("The office.").results.first().title)
    }

    @Test fun movieCopyOfAShowIsDropped() {
        // JustWatch answered "paw patrol" on the TV (2026-12-05) with the show and a "movie" of the same
        // title and year; only the show should be listed. A real movie with another year stays.
        val netflix = listOf(Offer("FLATRATE", "netflix", "https://www.netflix.com/title/80083193"))
        val catalog = object : Catalog {
            override fun search(query: String) = listOf(
                CatalogTitle("ts1", Kind.SHOW, "PAW Patrol", 2013, netflix),
                CatalogTitle("tm1", Kind.MOVIE, "PAW Patrol", 2013, emptyList()),
                CatalogTitle("tm2", Kind.MOVIE, "PAW Patrol: The Movie", 2021, emptyList()),
            )
            override fun episodes(showId: String) = emptyList<CatalogEpisode>()
        }
        val results = SearchEngine(catalog, installed).search("Paw Patrol").results
        assertEquals(1, results.count { it.title == "PAW Patrol" })
        assertEquals("Show · 2013", results.first { it.title == "PAW Patrol" }.detail)
        assertTrue(results.any { it.title == "PAW Patrol: The Movie" })
    }
}
