package dev.jw.tvhome.search

import java.text.Normalizer

/** Text clean-up shared by the query parser and the title matcher. Plain Kotlin, no Android. */
object Text {

    private val UNITS = mapOf(
        "zero" to 0, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6,
        "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12,
        "thirteen" to 13, "fourteen" to 14, "fifteen" to 15, "sixteen" to 16, "seventeen" to 17,
        "eighteen" to 18, "nineteen" to 19,
    )
    private val TENS = mapOf(
        "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50,
        "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90,
    )
    private val ORDINAL_UNITS = mapOf(
        "first" to 1, "second" to 2, "third" to 3, "fourth" to 4, "fifth" to 5, "sixth" to 6,
        "seventh" to 7, "eighth" to 8, "ninth" to 9, "tenth" to 10, "eleventh" to 11, "twelfth" to 12,
        "thirteenth" to 13, "fourteenth" to 14, "fifteenth" to 15, "sixteenth" to 16,
        "seventeenth" to 17, "eighteenth" to 18, "nineteenth" to 19,
    )
    private val ORDINAL_TENS = mapOf(
        "twentieth" to 20, "thirtieth" to 30, "fortieth" to 40, "fiftieth" to 50,
    )
    private val DIGIT_ORDINAL = Regex("^(\\d+)(st|nd|rd|th)$")

    /**
     * Lower case, accents and punctuation removed, "+" read as "plus" and "&" as "and".
     * "Disney+" -> "disney plus", "Gilmore Girl's" -> "gilmore girls", "twenty-one" -> "twenty one".
     */
    fun clean(input: String): String {
        val plain = Normalizer.normalize(input, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        return plain.lowercase()
            .replace("+", " plus ")
            .replace("&", " and ")
            .replace(Regex("['’‘`]"), "")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
    }

    /**
     * Spoken numbers to digits, ordinals included: "season two episode three" -> "season 2 episode 3",
     * "twenty first" -> "21", "3rd" -> "3". Expects [clean] output.
     */
    fun digits(cleaned: String): String {
        val words = cleaned.split(' ').filter { it.isNotEmpty() }
        val out = ArrayList<String>(words.size)
        var i = 0
        while (i < words.size) {
            val w = words[i]
            val tens = TENS[w]
            if (tens != null) {
                val next = words.getOrNull(i + 1)
                val unit = next?.let { UNITS[it] ?: ORDINAL_UNITS[it] }
                if (unit != null && unit in 1..9) {
                    out += (tens + unit).toString()
                    i += 2
                    continue
                }
                out += tens.toString()
                i++
                continue
            }
            val n = UNITS[w] ?: ORDINAL_UNITS[w] ?: ORDINAL_TENS[w]
                ?: DIGIT_ORDINAL.matchEntire(w)?.groupValues?.get(1)?.toInt()
            out += n?.toString() ?: w
            i++
        }
        return out.joinToString(" ")
    }

    /** [clean] then [digits]. */
    fun normalize(input: String): String = digits(clean(input))

    private val STOP = setOf("the", "a", "an", "and", "of")

    /**
     * Comparable tokens: normalized, articles dropped, a trailing plural "s" dropped
     * ("Gilmore Girl" and "Gilmore Girls" give the same tokens).
     */
    fun tokens(input: String): List<String> =
        normalize(input).split(' ')
            .filter { it.isNotEmpty() && it !in STOP }
            .map(::stem)

    fun stem(word: String): String =
        if (word.length > 3 && word.endsWith("s") && !word.endsWith("ss")) word.dropLast(1) else word
}
