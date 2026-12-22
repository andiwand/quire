package at.stefl.quire.scan

import java.util.Locale

/** The languages the text is read in on Android (spec/flow.md, Settings › Text). */
object Languages {
    /** The Tesseract codes of the models in the app, in the order of Settings › Text. */
    val ALL = listOf("eng", "deu", "fra", "spa", "ita", "por", "nld")

    /** The ISO 639-1 code of each model, for its name and the language of the phone. */
    private val ISO =
        mapOf(
            "eng" to "en",
            "deu" to "de",
            "fra" to "fr",
            "spa" to "es",
            "ita" to "it",
            "por" to "pt",
            "nld" to "nl",
        )

    /**
     * The choice before the user made one: the language of the phone ([phone]) if the app has it,
     * and English.
     */
    fun initial(phone: Locale): Set<String> {
        val code = ISO.entries.firstOrNull { it.value == phone.language }?.key
        return setOfNotNull(code, "eng")
    }

    /**
     * The languages to read in: the [stored] choice (codes the app does not have are dropped), or
     * when there is none (or none is left) the first choice for [phone] ([initial]).
     */
    fun chosen(stored: Collection<String>?, phone: Locale): Set<String> =
        stored?.filter { it in ALL }?.toSet()?.ifEmpty { null } ?: initial(phone)

    /** The name of the language [code] in the language of [display], as "Français" or "French". */
    fun name(code: String, display: Locale): String =
        Locale.forLanguageTag(ISO.getValue(code)).getDisplayLanguage(display).replaceFirstChar {
            it.titlecase(display)
        }
}
