package at.stefl.quire

import java.time.LocalDate

/**
 * The file name of a document (spec/names.md): `<date> <words>.pdf`. The same rules are in
 * ios/Quire/Document/DocumentName.swift, with the same test cases.
 */
object DocumentName {
    /** The longest name before `.pdf`. */
    const val MAX_LENGTH = 120

    private const val MAX_WORDS = 5

    /**
     * The suggested name without `.pdf`: the day of the scan and up to 5 words from [lines], the
     * text of the first page; "Scan" without words.
     */
    fun suggest(date: LocalDate, lines: List<TextLine>?): String {
        val words = lines?.let(::words).orEmpty()
        return clean("$date ${words.ifEmpty { listOf("Scan") }.joinToString(" ")}")
    }

    /**
     * Makes a name safe for every file system: the characters `/ \ : * ? " < > |` and control
     * characters become a space, runs of spaces one, trimmed, and at most 120 characters. A `.pdf`
     * the user typed is dropped, because it is added when saving.
     */
    fun clean(name: String): String {
        val withoutPdf = if (name.endsWith(".pdf", ignoreCase = true)) name.dropLast(4) else name
        val spaced = withoutPdf.map { if (it in FORBIDDEN || it.isISOControl()) ' ' else it }
        val single = String(spaced.toCharArray()).trim().replace(Regex(" {2,}"), " ")
        return single.take(MAX_LENGTH).trim()
    }

    /** The file name of the [n]th try: [name] itself for n = 1, then ` 2`, ` 3`… before `.pdf`. */
    fun numbered(name: String, n: Int): String = if (n <= 1) "$name.pdf" else "$name $n.pdf"

    /** The first file name of [name] for which [exists] is false. */
    inline fun firstFree(name: String, exists: (String) -> Boolean): String =
        generateSequence(1) { it + 1 }.map { numbered(name, it) }.first { !exists(it) }

    /** Up to 5 words from the recognised lines of the first page (spec/names.md, steps 1–6). */
    fun words(lines: List<TextLine>): List<String> {
        // 1 and 2: the upper 60 %, at least 3 letters, no noise.
        val candidates = lines.filter { line ->
            line.top < 0.6f && line.text.count { it.isLetter() } >= 3 && !isNoise(line.text)
        }
        // 3: the tallest wins; the upper quarter gets a bonus.
        val ranked = candidates.sortedByDescending { it.height * if (it.top < 0.25f) 1.2f else 1f }
        val best = ranked.firstOrNull() ?: return emptyList()
        val chosen = mutableListOf(best)
        // 4: a line of fewer than 3 words gets the next best line near it, if it is not small
        // print.
        if (cleanWords(best.text).size < 3) {
            ranked
                .drop(1)
                .firstOrNull {
                    kotlin.math.abs(it.top - best.top) <= 2 * best.height &&
                        it.height >= 0.6f * best.height
                }
                ?.let { chosen += it }
        }
        // 5 and 6, in reading order.
        return chosen.sortedBy { it.top }.flatMap { cleanWords(it.text) }.take(MAX_WORDS)
    }

    /**
     * Step 5: letters, digits, `-` and `&`; no single characters except digits; no trailing
     * punctuation; a word in capitals longer than 3 letters is Capitalised.
     */
    fun cleanWords(text: String): List<String> =
        text.split(Regex("\\s+")).mapNotNull { raw ->
            val word =
                raw.filter { it.isLetterOrDigit() || it == '-' || it == '&' }
                    .trimEnd('-', '&')
                    .trimStart('-')
            when {
                word.isEmpty() -> null
                word.length == 1 && !word[0].isDigit() -> null
                word.count { it.isLetter() } > 3 &&
                    word.filter { it.isLetter() }.all { it.isUpperCase() } ->
                    word.take(1) + word.drop(1).lowercase()
                else -> word
            }
        }

    /**
     * Step 2: more digits than letters, an e-mail or web address, a phone number, an IBAN, or a
     * date alone.
     */
    fun isNoise(text: String): Boolean {
        val digits = text.count { it.isDigit() }
        val letters = text.count { it.isLetter() }
        if (digits > letters) return true
        val lower = text.lowercase()
        return NOISE.any { it.containsMatchIn(lower) } || isDateAlone(lower)
    }

    /**
     * A line made only of a date: numbers, month names and their punctuation, maybe with a place
     * before a comma ("Wien, 21. Dezember 2026") or a filler word ("am", "on", "Datum").
     */
    private fun isDateAlone(lower: String): Boolean {
        val words = lower.split(Regex("[\\s,]+")).filter { it.isNotEmpty() }
        if (words.none { word -> word.any { it.isDigit() } }) return false
        val rest =
            words
                .map { it.trim { c -> !c.isLetterOrDigit() } }
                .filterNot { word ->
                    word.isEmpty() ||
                        word.all { it.isDigit() || it in ".-/" } ||
                        word in MONTHS ||
                        word in FILLERS ||
                        (word.endsWith("th") && word.dropLast(2).all { it.isDigit() })
                }
        if (rest.isEmpty()) return true
        val placeFirst =
            lower.substringBefore(',', "").let { it.isNotEmpty() && it.none(Char::isDigit) }
        return rest.size == 1 && placeFirst
    }

    private const val FORBIDDEN = "/\\:*?\"<>|"

    private val NOISE =
        listOf(
            Regex("""[\w.+-]+@[\w-]+\.[\w.-]+"""), // e-mail
            Regex(
                """(https?://|www\.)\S+|\b[\w-]+\.(com|org|net|at|de|ch|eu|io|gv\.at)\b"""
            ), // web
            Regex("""^\s*(tel|telefon|phone|fax|mobil)\b"""), // phone
            Regex("""\+?\d[\d\s/()-]{6,}\d"""), // a phone number inside the text
            Regex("""\b[a-z]{2}\d{2}(\s?[a-z0-9]{4}){3,}"""), // IBAN
        )

    private val MONTHS =
        setOf(
            "jan",
            "january",
            "januar",
            "jänner",
            "jaenner",
            "feb",
            "february",
            "februar",
            "mar",
            "march",
            "mär",
            "märz",
            "maerz",
            "apr",
            "april",
            "may",
            "mai",
            "jun",
            "june",
            "juni",
            "jul",
            "july",
            "juli",
            "aug",
            "august",
            "sep",
            "sept",
            "september",
            "oct",
            "october",
            "okt",
            "oktober",
            "nov",
            "november",
            "dec",
            "december",
            "dez",
            "dezember",
        )

    private val FILLERS = setOf("am", "on", "the", "den", "vom", "of", "datum", "date")
}
