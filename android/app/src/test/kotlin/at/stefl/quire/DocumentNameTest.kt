package at.stefl.quire

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class DocumentNameTest {
    @Test
    fun withoutTitle() {
        assertEquals("2026-12-21 Scan", DocumentName.make(LocalDate.of(2026, 12, 21)))
    }

    @Test
    fun titleWhitespaceIsTidied() {
        assertEquals(
            "2027-01-05 Wien Energie Rechnung",
            DocumentName.make(LocalDate.of(2027, 1, 5), "  Wien Energie\nRechnung "),
        )
    }
}
