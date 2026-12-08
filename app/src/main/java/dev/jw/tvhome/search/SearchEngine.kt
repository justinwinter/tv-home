package dev.jw.tvhome.search

import java.io.IOException

/** One way to watch a result: an installed app and the links to try in it, best first. */
data class WatchOption(val app: StreamingApp, val links: List<String>)

/** One row on the results screen. */
data class SearchResult(
    val title: String,
    /** "Season 2 · Episode 3 · Red Light on the Wedding Night", "2019", ... */
    val detail: String,
    /** Installed apps that have it, the one the person named first. Empty: none of the TV's apps have it. */
    val options: List<WatchOption>,
    /** An episode none of the apps link to directly: the options open the show instead. */
    val opensShow: Boolean = false,
    /** Poster (2:3) and backdrop (16:9) URLs; an episode uses its show's. */
    val poster: String? = null,
    val backdrop: String? = null,
)

data class SearchOutcome(
    val query: SpokenQuery,
    val results: List<SearchResult>,
    /** Set when the catalog could not be reached; the screen then offers the apps' own search. */
    val offline: Boolean = false,
)

/**
 * Transcript in, rows out: parse what was said, look it up, pick the episode if one was asked for,
 * and keep only apps installed on this TV.
 */
class SearchEngine(private val catalog: Catalog, private val installedPackages: Set<String>) {

    fun search(transcript: String): SearchOutcome {
        val query = QueryParser.parse(transcript)
        if (query.title.isBlank()) return SearchOutcome(query, emptyList())

        val titles = try {
            lookUp(query)
        } catch (e: IOException) {
            return SearchOutcome(query, emptyList(), offline = true)
        }

        val ranked = withoutShowDuplicates(titles)
            .map { it to Fuzzy.match(query.title, it.title) }
            .filter { it.second.score >= MIN_SCORE }
            .sortedByDescending { it.second.score } // stable: ties keep the catalog's popularity order
        if (ranked.isEmpty()) return SearchOutcome(query, emptyList())

        val results = ArrayList<SearchResult>()
        // Episodes come from the best-matching show, even when a movie matches the words better
        // ("Paw Patrol Christmas": the show's Christmas episodes, and the movie "A Paw Patrol Christmas").
        ranked.firstOrNull { it.first.kind == Kind.SHOW && it.second.score >= SHOW_FOR_EPISODES }?.let { (show, m) ->
            results += episodeResults(show, query, m.leftover)
        }
        for ((title, _) in ranked.take(MAX_TITLES)) {
            results += SearchResult(title.title, titleDetail(title), options(title.offers, query.app), poster = title.poster, backdrop = title.backdrop)
        }
        // Something the TV can play goes above something it can't; otherwise keep the order.
        return SearchOutcome(query, results.sortedBy { it.options.isEmpty() })
    }

    /**
     * Drops a "movie" with the same title and year as a show in the same answer: the catalog sometimes
     * lists a show twice ("PAW Patrol · Movie · 2013" beside the show), and the copy is never what was meant.
     */
    private fun withoutShowDuplicates(titles: List<CatalogTitle>): List<CatalogTitle> {
        fun key(t: CatalogTitle) = t.title.lowercase().filter { it.isLetterOrDigit() } to t.year
        val shows = titles.filter { it.kind == Kind.SHOW }.map(::key).toSet()
        return titles.filterNot { it.kind == Kind.MOVIE && key(it) in shows }
    }

    /** Searches with digits ("toy story 3") and, when different, with the spoken words ("rogue one"). */
    private fun lookUp(query: SpokenQuery): List<CatalogTitle> {
        val first = catalog.search(query.title)
        if (query.titleWords == query.title) return first
        val second = try {
            catalog.search(query.titleWords)
        } catch (e: IOException) {
            emptyList()
        }
        return (first + second).distinctBy { it.id }
    }

    private fun episodeResults(show: CatalogTitle, query: SpokenQuery, leftover: List<String>): List<SearchResult> {
        val episodeWords = leftover.filter { it.any(Char::isLetter) }
        if (query.season == null && query.episode == null && episodeWords.isEmpty()) return emptyList()
        val episodes = try {
            catalog.episodes(show.id)
        } catch (e: IOException) {
            return emptyList()
        }
        val picked: List<CatalogEpisode> = when {
            query.episode != null -> {
                val season = query.season ?: 1
                listOfNotNull(episodes.firstOrNull { it.season == season && it.number == query.episode })
            }
            query.season != null -> listOfNotNull(
                episodes.filter { it.season == query.season }.minByOrNull { it.number },
            )
            else -> {
                val words = episodeWords.joinToString(" ")
                episodes
                    .map { it to episodeScore(words, it.title) }
                    .filter { it.second >= MIN_EPISODE_SCORE }
                    .sortedByDescending { it.second }
                    .take(MAX_EPISODES)
                    .map { it.first }
            }
        }
        val showOptions by lazy { options(show.offers, query.app) }
        return picked.map { ep ->
            val direct = options(ep.offers, query.app)
            SearchResult(
                title = show.title,
                detail = listOf("Season ${ep.season}", "Episode ${ep.number}", ep.title)
                    .filter { it.isNotBlank() }.joinToString(" · "),
                options = direct.ifEmpty { showOptions },
                opensShow = direct.isEmpty() && showOptions.isNotEmpty(),
                poster = show.poster,
                backdrop = show.backdrop,
            )
        }
    }

    /** How much of the extra spoken words ("christmas") the episode title contains. */
    private fun episodeScore(words: String, episodeTitle: String): Double {
        val want = Text.tokens(words)
        val have = Text.tokens(episodeTitle)
        if (want.isEmpty() || have.isEmpty()) return 0.0
        return want.sumOf { w -> have.maxOf { Fuzzy.similarity(w, it) }.takeIf { it >= 0.8 } ?: 0.0 } / want.size
    }

    private fun titleDetail(title: CatalogTitle): String =
        listOfNotNull(if (title.kind == Kind.SHOW) "Show" else "Movie", title.year?.toString()).joinToString(" · ")

    /** Installed apps that stream it (subscription, free or with ads; never rent/buy), deduplicated. */
    private fun options(offers: List<Offer>, preferred: StreamingApp?): List<WatchOption> {
        val byApp = LinkedHashMap<StreamingApp, MutableList<String>>()
        offers
            .filter { it.monetization in STREAMING }
            .sortedBy { STREAMING.indexOf(it.monetization) }
            .forEach { offer ->
                val app = Providers.forCatalogName(offer.service) ?: return@forEach
                if (app.packages.none { it in installedPackages }) return@forEach
                val links = byApp.getOrPut(app) { mutableListOf() }
                Providers.linkCandidates(app, offer.url).forEach { if (it !in links) links += it }
            }
        return byApp.map { (app, links) -> WatchOption(app, links) }
            .sortedBy { if (it.app == preferred) 0 else 1 }
    }

    companion object {
        private val STREAMING = listOf("FLATRATE", "FREE", "ADS")
        private const val MIN_SCORE = 0.55
        private const val SHOW_FOR_EPISODES = 0.75
        private const val MIN_EPISODE_SCORE = 0.8
        private const val MAX_TITLES = 4
        private const val MAX_EPISODES = 3
    }
}
