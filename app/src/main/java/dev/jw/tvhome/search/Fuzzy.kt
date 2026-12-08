package dev.jw.tvhome.search

/**
 * How well a spoken title matches a catalog title. Tolerates speech-to-text slips
 * ("Gilmore Girl"), spoken numbers ("Toy Story Three") and extra words ("Paw Patrol Christmas").
 */
object Fuzzy {

    /**
     * @property score 0..1, 1 is an exact match.
     * @property leftover spoken words the title did not account for ("christmas" in
     *   "paw patrol christmas" against "PAW Patrol"); a hint at an episode name.
     */
    data class Match(val score: Double, val leftover: List<String>)

    fun match(spoken: String, title: String): Match {
        val q = Text.tokens(spoken)
        val t = Text.tokens(title)
        if (q.isEmpty() || t.isEmpty()) return Match(0.0, q)

        // Pair each title word with its closest unused spoken word.
        val used = BooleanArray(q.size)
        var titleHit = 0.0
        for (word in t) {
            var best = -1
            var bestSim = 0.0
            for (i in q.indices) {
                if (used[i]) continue
                val sim = similarity(word, q[i])
                if (sim > bestSim) {
                    bestSim = sim
                    best = i
                }
            }
            if (best >= 0 && bestSim >= WORD_MATCH) {
                used[best] = true
                titleHit += bestSim
            }
        }
        val titleCoverage = titleHit / t.size
        val spokenCoverage = titleHit / q.size
        val overlap = 0.6 * titleCoverage + 0.4 * spokenCoverage
        val whole = similarity(q.joinToString(" "), t.joinToString(" "))
        val leftover = q.filterIndexed { i, _ -> !used[i] }
        return Match(maxOf(overlap, whole), leftover)
    }

    /** Levenshtein similarity, 0..1. */
    fun similarity(a: String, b: String): Double {
        if (a == b) return 1.0
        val longest = maxOf(a.length, b.length)
        if (longest == 0) return 1.0
        return 1.0 - levenshtein(a, b).toDouble() / longest
    }

    private fun levenshtein(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            val swap = prev
            prev = cur
            cur = swap
        }
        return prev[b.length]
    }

    /** Two words count as the same word at this similarity ("girl"/"girls" is 1.0 after stemming). */
    private const val WORD_MATCH = 0.75
}
