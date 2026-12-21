package at.stefl.quire.upload

import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RetryScheduleTest {
    @Test
    fun thirtySecondsTwoMinutesTenMinutesThenHourly() {
        assertEquals(Duration.ofSeconds(30), RetrySchedule.delay(1))
        assertEquals(Duration.ofMinutes(2), RetrySchedule.delay(2))
        assertEquals(Duration.ofMinutes(10), RetrySchedule.delay(3))
        assertEquals(Duration.ofHours(1), RetrySchedule.delay(4))
        assertEquals(Duration.ofHours(1), RetrySchedule.delay(40))
    }

    @Test
    fun givesUpAfterFiveRefusals() {
        assertFalse(RetrySchedule.givesUp(1))
        assertFalse(RetrySchedule.givesUp(4))
        assertTrue(RetrySchedule.givesUp(5))
    }
}
