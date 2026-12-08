package dev.jw.tvhome.search

/**
 * What someone asked for.
 * [title] is the spoken title with numbers as digits ("toy story 3"); [titleWords] keeps them as words
 * ("toy story three"), because the catalog search finds some titles only one way ("Rogue One").
 */
data class SpokenQuery(
    val title: String,
    val titleWords: String,
    val season: Int?,
    val episode: Int?,
    /** An app the person named ("... on Disney plus"), if any. */
    val app: StreamingApp?,
)

/**
 * Turns a transcript like "Put on Stranger Things Season 4 Episode 1." or
 * "play bluey on disney plus" into a [SpokenQuery].
 */
object QueryParser {

    private val LEAD = Regex(
        "^(?:(?:hey|ok|okay|um|uh|so)\\s+)*" +
            "(?:(?:can|could|would) you\\s+|please\\s+|i (?:want|wanna|would like) to\\s+|lets\\s+|let us\\s+)?" +
            "(?:play|watch|put on|find|search for|search|look up|look for|show me|resume|start watching|i want)\\b\\s*",
    )
    private val KIND = Regex("^(?:the )?(?:movie|film|show|tv show|series|cartoon)\\s+(?=\\S)")
    private val TRAIL = Regex("\\s+(?:please|for me|now|right now|thanks|thank you)$")

    // Season and episode, matched on digit text ("season 2 episode 3").
    private val SXE = Regex("\\bs\\s?(\\d{1,2})\\s?e\\s?(\\d{1,3})\\b")
    private val SEASON_EP = Regex("\\b(?:season|series) (\\d{1,2})(?: and)? (?:episode|ep|part) (\\d{1,3})\\b")
    private val EP_OF_SEASON = Regex("\\b(?:episode|ep) (\\d{1,3}) (?:of|from|in) (?:the )?(?:season|series) (\\d{1,2})\\b")
    private val NTH_EP_OF_NTH_SEASON = Regex("\\b(?:the )?(\\d{1,3}) episode (?:of|from|in) (?:the )?(\\d{1,2}) season(?: of)?\\b")
    private val NTH_EP_OF_SEASON = Regex("\\b(?:the )?(\\d{1,3}) episode (?:of|from|in) (?:season|series) (\\d{1,2})(?: of)?\\b")
    private val SEASON_ONLY = Regex("\\b(?:season|series) (\\d{1,2})\\b|\\b(\\d{1,2}) season\\b")
    private val EPISODE_ONLY = Regex("\\b(?:episode|ep) (\\d{1,3})\\b")

    fun parse(transcript: String): SpokenQuery {
        val words = Text.clean(transcript)
        var text = Text.digits(words)
        text = text.replace(LEAD, "")
        text = text.replace(TRAIL, "")

        var season: Int? = null
        var episode: Int? = null
        fun take(regex: Regex, seasonGroup: Int, episodeGroup: Int): Boolean {
            val m = regex.find(text) ?: return false
            season = m.groupValues[seasonGroup].toInt()
            episode = m.groupValues[episodeGroup].toInt()
            text = text.removeRange(m.range)
            return true
        }
        take(SXE, 1, 2) || take(SEASON_EP, 1, 2) || take(EP_OF_SEASON, 2, 1) ||
            take(NTH_EP_OF_NTH_SEASON, 2, 1) || take(NTH_EP_OF_SEASON, 2, 1)
        if (season == null) {
            SEASON_ONLY.find(text)?.let { m ->
                season = (m.groupValues[1].ifEmpty { m.groupValues[2] }).toInt()
                text = text.removeRange(m.range)
            }
        }
        if (episode == null) {
            EPISODE_ONLY.find(text)?.let { m ->
                episode = m.groupValues[1].toInt()
                text = text.removeRange(m.range)
            }
        }
        text = squash(text)

        // "... on Disney plus", "... in Netflix", "... from the Hulu app"
        var app: StreamingApp? = null
        for ((name, candidate) in Providers.spokenNames) {
            val m = Regex("\\s+(?:on|in|from|with|using|over on) (?:the )?${Regex.escape(name)}(?: app)?$").find(text)
            if (m != null && m.range.first > 0) {
                app = candidate
                text = text.removeRange(m.range)
                break
            }
        }
        text = squash(text.replace(TRAIL, "").replace(KIND, ""))
        // Dangling joiners left after removing season/episode words: "the office season 2 of" etc.
        text = squash(text.replace(Regex("\\s+(?:of|from|in|and)$"), "").replace(Regex("^(?:of|from|in|for)\\s+"), ""))

        return SpokenQuery(
            title = text,
            titleWords = wordForm(text, words),
            season = season,
            episode = episode,
            app = app,
        )
    }

    private fun squash(s: String) = s.replace(Regex("\\s+"), " ").trim()

    /**
     * The title with digits turned back into the words that were spoken, when the transcript
     * had words for them ("toy story 3" -> "toy story three"). Digits the transcript wrote as
     * digits stay digits.
     */
    private fun wordForm(title: String, spokenWords: String): String {
        if (title.none { it.isDigit() }) return title
        val spoken = spokenWords.split(' ')
        return title.split(' ').joinToString(" ") { token ->
            if (token.all { it.isDigit() } && token !in spoken) {
                spoken.firstOrNull { Text.digits(it) == token } ?: token
            } else {
                token
            }
        }
    }
}
