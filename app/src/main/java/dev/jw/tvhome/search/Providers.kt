package dev.jw.tvhome.search

/** A streaming app we can open: its spoken names, its TV package(s), and the catalog's names for it. */
data class StreamingApp(
    val key: String,
    val label: String,
    val packages: List<String>,
    /** How people say it, already passed through [Text.normalize]. */
    val spoken: List<String>,
    /** JustWatch package technicalName values that mean this app. */
    val catalogNames: Set<String>,
)

object Providers {

    val ALL: List<StreamingApp> = listOf(
        StreamingApp(
            "netflix", "Netflix", listOf("com.netflix.ninja"),
            listOf("netflix"),
            setOf("netflix", "netflixbasicwithads", "netflixkids"),
        ),
        StreamingApp(
            "prime", "Prime Video", listOf("com.amazon.amazonvideo.livingroom"),
            listOf("amazon prime video", "amazon prime", "prime video", "amazon", "prime"),
            setOf("amazonprime", "amazonprimevideowithads"),
        ),
        StreamingApp(
            "disney", "Disney+", listOf("com.disney.disneyplus"),
            listOf("disney plus", "disney"),
            setOf("disneyplus"),
        ),
        StreamingApp(
            "hulu", "Hulu", listOf("com.hulu.livingroomplus"),
            listOf("hulu"),
            setOf("hulu"),
        ),
        StreamingApp(
            "max", "HBO Max", listOf("com.wbd.stream"),
            listOf("hbo max", "hbo", "max"),
            setOf("max", "hbomax"),
        ),
        StreamingApp(
            "peacock", "Peacock", listOf("com.peacocktv.peacockandroid"),
            listOf("peacock"),
            setOf("peacocktv", "peacocktvpremium"),
        ),
        StreamingApp(
            "youtubetv", "YouTube TV", listOf("com.google.android.youtube.tvunplugged"),
            listOf("youtube tv"),
            setOf("youtubetv"),
        ),
        StreamingApp(
            "youtube", "YouTube", listOf("com.google.android.youtube.tv"),
            listOf("youtube"),
            setOf("youtube", "youtubefree", "youtubepremium"),
        ),
        StreamingApp(
            "tubi", "Tubi", listOf("com.tubitv"),
            listOf("tubi", "tubie", "tooby", "tubey"),
            setOf("tubitv"),
        ),
        StreamingApp(
            "paramount", "Paramount+", listOf("com.cbs.ott"),
            listOf("paramount plus", "paramount"),
            setOf("paramountplus", "paramountplusessential", "paramountpluspremium"),
        ),
        StreamingApp(
            "pluto", "Pluto TV", listOf("tv.pluto.android"),
            listOf("pluto tv", "pluto"),
            setOf("plutotv"),
        ),
    )

    private val byCatalogName: Map<String, StreamingApp> =
        ALL.flatMap { app -> app.catalogNames.map { it to app } }.toMap()

    fun byKey(key: String): StreamingApp? = ALL.firstOrNull { it.key == key }

    fun forCatalogName(technicalName: String): StreamingApp? = byCatalogName[technicalName]

    /** Spoken names, longest first, so "youtube tv" wins over "youtube" and "hbo max" over "max". */
    val spokenNames: List<Pair<String, StreamingApp>> =
        ALL.flatMap { app -> app.spoken.map { it to app } }.sortedByDescending { it.first.length }

    /**
     * Links to try, best first, for a catalog web URL in this app. The Android side opens the first one
     * the app's activities accept, and falls back to just opening the app.
     */
    fun linkCandidates(app: StreamingApp, url: String): List<String> {
        val clean = withoutTracking(url)
        return when (app.key) {
            "prime" -> listOf(clean, clean.replace("://watch.amazon.com/", "://app.primevideo.com/"))
            "max" -> listOf(clean, clean.replace("://play.hbomax.com/", "://play.max.com/"))
            else -> listOf(clean)
        }.distinct()
    }

    /** Drops utm_* tracking parameters the catalog adds to some links. */
    fun withoutTracking(url: String): String {
        val q = url.indexOf('?')
        if (q < 0) return url
        val kept = url.substring(q + 1).split('&').filter { it.isNotEmpty() && !it.startsWith("utm_") }
        return if (kept.isEmpty()) url.substring(0, q) else url.substring(0, q) + "?" + kept.joinToString("&")
    }
}
