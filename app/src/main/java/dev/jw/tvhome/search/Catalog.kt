package dev.jw.tvhome.search

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

data class Offer(
    /** FLATRATE, ADS, FREE, RENT, BUY, ... */
    val monetization: String,
    /** The catalog's name for the service, e.g. "netflix", "amazonprime". */
    val service: String,
    val url: String,
)

enum class Kind { MOVIE, SHOW }

data class CatalogTitle(
    val id: String,
    val kind: Kind,
    val title: String,
    val year: Int?,
    val offers: List<Offer>,
    /** Full image URLs, or null when the catalog has none. */
    val poster: String? = null,
    val backdrop: String? = null,
)

data class CatalogEpisode(val season: Int, val number: Int, val title: String, val offers: List<Offer>)

/** Where titles and "which app has it" come from. */
interface Catalog {
    /** Titles for a search, most popular first. */
    @Throws(IOException::class)
    fun search(query: String): List<CatalogTitle>

    /** Every episode of a show, with its own links. */
    @Throws(IOException::class)
    fun episodes(showId: String): List<CatalogEpisode>
}

/** Posts a JSON body and returns the response body. Throws IOException on network errors and non-2xx. */
fun interface JsonPost {
    @Throws(IOException::class)
    fun post(url: String, body: String): String
}

/**
 * JustWatch's public GraphQL endpoint (the one justwatch.com uses). Free and keyless, but unofficial:
 * it can change without notice. Attribution "Data from JustWatch" is shown on the results screen.
 */
class JustWatchCatalog(
    private val http: JsonPost,
    private val country: String = "US",
    private val endpoint: String = ENDPOINT,
) : Catalog {

    override fun search(query: String): List<CatalogTitle> {
        val vars = JSONObject()
            .put("country", country)
            .put("language", "en")
            .put("first", 8)
            .put("filter", JSONObject().put("searchQuery", query))
        val data = call(SEARCH, vars)
        val edges = data.getJSONObject("popularTitles").getJSONArray("edges")
        return (0 until edges.length()).mapNotNull { i ->
            val node = edges.getJSONObject(i).getJSONObject("node")
            val kind = when (node.optString("objectType")) {
                "MOVIE" -> Kind.MOVIE
                "SHOW" -> Kind.SHOW
                else -> return@mapNotNull null
            }
            val content = node.getJSONObject("content")
            CatalogTitle(
                id = node.getString("id"),
                kind = kind,
                title = content.getString("title"),
                year = content.optInt("originalReleaseYear").takeIf { it > 0 },
                offers = offers(node.optJSONArray("offers")),
                poster = image(content.optString("posterUrl"), POSTER_PROFILE),
                backdrop = image(content.optJSONArray("backdrops")?.optJSONObject(0)?.optString("backdropUrl"), BACKDROP_PROFILE),
            )
        }
    }

    override fun episodes(showId: String): List<CatalogEpisode> {
        val vars = JSONObject().put("id", showId).put("country", country).put("language", "en")
        val node = call(EPISODES, vars).optJSONObject("node") ?: return emptyList()
        val seasons = node.optJSONArray("seasons") ?: return emptyList()
        val out = ArrayList<CatalogEpisode>()
        for (s in 0 until seasons.length()) {
            val season = seasons.getJSONObject(s)
            val seasonNumber = season.getJSONObject("content").optInt("seasonNumber")
            val eps = season.optJSONArray("episodes") ?: continue
            for (e in 0 until eps.length()) {
                val ep = eps.getJSONObject(e)
                val c = ep.getJSONObject("content")
                out += CatalogEpisode(
                    season = seasonNumber,
                    number = c.optInt("episodeNumber"),
                    title = c.optString("title"),
                    offers = offers(ep.optJSONArray("offers")),
                )
            }
        }
        return out
    }

    private fun call(query: String, variables: JSONObject): JSONObject {
        val body = JSONObject().put("query", query).put("variables", variables).toString()
        val json = try {
            JSONObject(http.post(endpoint, body))
        } catch (e: org.json.JSONException) {
            throw IOException("catalog sent something that isn't JSON", e)
        }
        json.optJSONArray("errors")?.let { throw IOException("catalog error: ${it.optJSONObject(0)?.optString("message")}") }
        return json.optJSONObject("data") ?: throw IOException("catalog sent no data")
    }

    private fun offers(array: JSONArray?): List<Offer> {
        if (array == null) return emptyList()
        return (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            Offer(
                monetization = o.optString("monetizationType"),
                service = o.optJSONObject("package")?.optString("technicalName").orEmpty(),
                url = o.optString("standardWebURL"),
            )
        }.filter { it.url.isNotEmpty() && it.service.isNotEmpty() }.distinct()
    }

    companion object {
        const val ENDPOINT = "https://apis.justwatch.com/graphql"
        const val IMAGES = "https://images.justwatch.com"
        private const val POSTER_PROFILE = "s332"
        private const val BACKDROP_PROFILE = "s1440"

        /** "/poster/181076617/{profile}/paw-patrol.{format}" -> a full JPEG URL at [profile]. */
        fun image(path: String?, profile: String): String? {
            if (path.isNullOrBlank() || !path.startsWith("/")) return null
            return IMAGES + path.replace("{profile}", profile).replace("{format}", "jpg")
        }

        private const val SEARCH = """query S(${'$'}country: Country!, ${'$'}language: Language!, ${'$'}first: Int!, ${'$'}filter: TitleFilter) {
  popularTitles(country: ${'$'}country, first: ${'$'}first, filter: ${'$'}filter) { edges { node {
    id objectType
    content(country: ${'$'}country, language: ${'$'}language) { title originalReleaseYear posterUrl backdrops { backdropUrl } }
    offers(country: ${'$'}country, platform: WEB) { monetizationType standardWebURL package { technicalName } }
  } } } }"""

        private const val EPISODES = """query E(${'$'}id: ID!, ${'$'}country: Country!, ${'$'}language: Language!) {
  node(id: ${'$'}id) { ... on Show { seasons {
    content(country: ${'$'}country, language: ${'$'}language) { seasonNumber }
    episodes {
      content(country: ${'$'}country, language: ${'$'}language) { episodeNumber title }
      offers(country: ${'$'}country, platform: WEB) { monetizationType standardWebURL package { technicalName } }
    } } } } }"""
    }
}
