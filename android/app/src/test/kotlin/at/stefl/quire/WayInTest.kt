package at.stefl.quire

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WayInTest {
    @Test
    fun actions() {
        assertEquals(WayIn.SCAN, WayIn.of("at.stefl.quire.action.SCAN"))
        assertEquals(WayIn.IMPORT, WayIn.of("at.stefl.quire.action.IMPORT"))
        assertNull(WayIn.of("android.intent.action.MAIN"))
        assertNull(WayIn.of(null))
    }

    @Test
    fun scanOpensTheCamera() {
        assertEquals(listOf(Screen.Home, Screen.Camera()), WayIn.screens(WayIn.SCAN, false))
    }

    @Test
    fun anUnfinishedScanIsAddedTo() {
        assertEquals(
            listOf(Screen.Home, Screen.Pages, Screen.Camera()),
            WayIn.screens(WayIn.SCAN, true),
        )
        assertEquals(listOf(Screen.Home, Screen.Pages), WayIn.screens(WayIn.IMPORT, true))
    }

    @Test
    fun importStaysOnHomeUnderThePicker() {
        assertEquals(listOf(Screen.Home), WayIn.screens(WayIn.IMPORT, false))
    }
}
