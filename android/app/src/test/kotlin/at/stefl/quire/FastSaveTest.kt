package at.stefl.quire

import at.stefl.quire.places.Place
import at.stefl.quire.places.PlaceKind
import at.stefl.quire.store.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FastSaveTest {
    private val cloud =
        Place("p1", PlaceKind.NEXTCLOUD, "Nextcloud", "https://c.test", "u", "Scans", "s")
    private val on =
        Settings(saveWithoutAsking = true, places = listOf(cloud), phoneFolder = "content://tree")

    @Test
    fun offOpensTheSheet() {
        assertNull(FastSave.target(on.copy(saveWithoutAsking = false, lastPlace = "p1"), true))
    }

    @Test
    fun theLastPlace() {
        assertEquals(Target.WebDavPlace(cloud), FastSave.target(on.copy(lastPlace = "p1"), false))
        assertEquals(Target.Phone, FastSave.target(on.copy(lastPlace = Settings.PHONE), true))
    }

    @Test
    fun thePhoneWhenNoneWasUsedOrTheLastIsGone() {
        assertEquals(Target.Phone, FastSave.target(on, true))
        assertEquals(Target.Phone, FastSave.target(on.copy(lastPlace = "gone"), true))
    }

    @Test
    fun theSheetWhenThePhoneHasNoFolder() {
        assertNull(FastSave.target(on.copy(phoneFolder = null), true))
        assertNull(FastSave.target(on.copy(lastPlace = "gone"), false))
        assertNull(FastSave.target(on.copy(lastPlace = Settings.PHONE), false))
    }
}
