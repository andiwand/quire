package at.stefl.quire.scan

import at.stefl.quire.store.Settings
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class LanguagesTest {
    @Test
    fun thePhonesLanguageAndEnglish() {
        assertEquals(setOf("fra", "eng"), Languages.initial(Locale.FRANCE))
        assertEquals(setOf("deu", "eng"), Languages.initial(Locale.forLanguageTag("de-AT")))
        assertEquals(setOf("nld", "eng"), Languages.initial(Locale.forLanguageTag("nl-BE")))
        assertEquals(setOf("por", "eng"), Languages.initial(Locale.forLanguageTag("pt-BR")))
        assertEquals(setOf("spa", "eng"), Languages.initial(Locale.forLanguageTag("es-MX")))
        assertEquals(setOf("ita", "eng"), Languages.initial(Locale.ITALY))
    }

    @Test
    fun englishAloneWhenThePhoneSpeaksAnotherLanguage() {
        assertEquals(setOf("eng"), Languages.initial(Locale.US))
        assertEquals(setOf("eng"), Languages.initial(Locale.JAPAN))
        assertEquals(setOf("eng"), Languages.initial(Locale.forLanguageTag("pl-PL")))
    }

    @Test
    fun theNamesAreInTheLanguageOfThePhone() {
        assertEquals("French", Languages.name("fra", Locale.US))
        assertEquals("Französisch", Languages.name("fra", Locale.GERMANY))
        assertEquals("Nederlands", Languages.name("nld", Locale.forLanguageTag("nl")))
        assertEquals(
            Languages.ALL.size,
            Languages.ALL.map { Languages.name(it, Locale.US) }.toSet().size,
        )
    }

    @Test
    fun aStoredChoiceStays() {
        assertEquals(setOf("deu"), Languages.chosen(listOf("deu"), Locale.FRANCE))
        assertEquals(setOf("eng", "nld"), Languages.chosen(listOf("eng", "nld"), Locale.ITALY))
        // No choice stored yet: the first choice.
        assertEquals(setOf("ita", "eng"), Languages.chosen(null, Locale.ITALY))
        // Codes the app does not have are dropped; none left is the first choice.
        assertEquals(setOf("deu"), Languages.chosen(listOf("deu", "xyz"), Locale.ITALY))
        assertEquals(setOf("ita", "eng"), Languages.chosen(listOf("xyz"), Locale.ITALY))
    }

    @Test
    fun theFirstChoiceFollowsThePhone() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("es-ES"))
            assertEquals(setOf("spa", "eng"), Settings().languages)
            Locale.setDefault(Locale.forLanguageTag("ko-KR"))
            assertEquals(setOf("eng"), Settings().languages)
        } finally {
            Locale.setDefault(before)
        }
    }
}
