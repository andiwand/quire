package at.stefl.quire

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The cases of spec/names.md; the iOS app has the same ones. */
class DocumentNameTest {
    private val day = LocalDate.of(2026, 12, 21)

    private fun line(text: String, top: Float, height: Float, left: Float = 0.1f) =
        TextLine(text, left = left, top = top, width = 0.5f, height = height)

    @Test
    fun wienEnergie() {
        // A letter: the logo text largest at the top, the heading below, the rest small.
        val lines =
            listOf(
                line("Wien Energie", top = 0.06f, height = 0.04f),
                line("Thomas-Klestil-Platz 14, 1030 Wien", top = 0.11f, height = 0.012f),
                line("Rechnung", top = 0.13f, height = 0.025f),
                line("Kundennummer 1234567890", top = 0.2f, height = 0.012f),
                line("Wien, 21. Dezember 2026", top = 0.22f, height = 0.012f),
            )
        assertEquals("2026-12-21 Wien Energie Rechnung", DocumentName.suggest(day, lines))
    }

    @Test
    fun noTextIsScan() {
        assertEquals("2026-12-21 Scan", DocumentName.suggest(day, null))
        assertEquals("2026-12-21 Scan", DocumentName.suggest(day, emptyList()))
    }

    @Test
    fun onlyTheUpperSixtyPercent() {
        val lines = listOf(line("Unterschrift", top = 0.8f, height = 0.1f))
        assertEquals("2026-12-21 Scan", DocumentName.suggest(day, lines))
    }

    @Test
    fun theTallestLineWinsAndTheUpperQuarterCountsMore() {
        val lines =
            listOf(
                line("Kleiner Kopf oben", top = 0.05f, height = 0.03f),
                line("Grosse Mitte hier", top = 0.4f, height = 0.035f),
            )
        // 0.03 × 1.2 = 0.036 beats 0.035.
        assertEquals("2026-12-21 Kleiner Kopf oben", DocumentName.suggest(day, lines))
    }

    @Test
    fun aLineFarAwayIsNotAdded() {
        val lines =
            listOf(
                line("Bescheid", top = 0.1f, height = 0.03f),
                line("Finanzamt", top = 0.5f, height = 0.02f),
            )
        assertEquals("2026-12-21 Bescheid", DocumentName.suggest(day, lines))
    }

    @Test
    fun smallPrintIsNotAdded() {
        val lines =
            listOf(
                line("Stadtwerke Beispiel", top = 0.06f, height = 0.04f),
                line("Kundenservice Postfach 7", top = 0.11f, height = 0.012f),
            )
        assertEquals("2026-12-21 Stadtwerke Beispiel", DocumentName.suggest(day, lines))
    }

    @Test
    fun noiseIsDropped() {
        assertTrue(DocumentName.isNoise("max.muster@example.com"))
        assertTrue(DocumentName.isNoise("www.wienenergie.at"))
        assertTrue(DocumentName.isNoise("Tel. 0800 500 800"))
        assertTrue(DocumentName.isNoise("IBAN AT61 1904 3002 3457 3201"))
        assertTrue(DocumentName.isNoise("21.12.2026"))
        assertTrue(DocumentName.isNoise("Wien, 21. Dezember 2026"))
        assertTrue(DocumentName.isNoise("Rechnungsnr. 2026-004711"))
        assertFalse(DocumentName.isNoise("Rechnung"))
        assertFalse(DocumentName.isNoise("Jahresabrechnung 2026"))
    }

    @Test
    fun wordsAreCleaned() {
        assertEquals(listOf("Rechnung"), DocumentName.cleanWords("RECHNUNG:"))
        assertEquals(listOf("ORF", "GIS"), DocumentName.cleanWords("ORF GIS"))
        assertEquals(listOf("Müller", "Söhne"), DocumentName.cleanWords("Müller & Söhne"))
        assertEquals(listOf("Teil", "2"), DocumentName.cleanWords("Teil 2 a"))
        assertEquals(listOf("Miet-Vertrag"), DocumentName.cleanWords("Miet-Vertrag-"))
    }

    @Test
    fun atMostFiveWords() {
        val lines =
            listOf(line("Eins Zwei Drei Vier Fünf Sechs Sieben", top = 0.1f, height = 0.03f))
        assertEquals("2026-12-21 Eins Zwei Drei Vier Fünf", DocumentName.suggest(day, lines))
    }

    @Test
    fun theUsersNameIsMadeSafe() {
        assertEquals("a b c d", DocumentName.clean("  a/b\\c:  *d?  "))
        assertEquals("Brief", DocumentName.clean("Brief.pdf"))
        assertEquals("x y", DocumentName.clean("x\ny\t"))
        assertEquals(120, DocumentName.clean("a".repeat(200)).length)
    }

    @Test
    fun aTakenNameGetsANumber() {
        val taken = setOf("2026-12-21 Scan.pdf", "2026-12-21 Scan 2.pdf")
        assertEquals(
            "2026-12-21 Scan 3.pdf",
            DocumentName.firstFree("2026-12-21 Scan") { it in taken },
        )
        assertEquals("Neu.pdf", DocumentName.firstFree("Neu") { it in taken })
    }
}
