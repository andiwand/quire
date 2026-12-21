package at.stefl.quire.upload

import java.time.Duration

/** When a failed upload is tried again (spec/places.md): 30 s, 2 min, 10 min, then every hour. */
object RetrySchedule {
    private val DELAYS =
        listOf(Duration.ofSeconds(30), Duration.ofMinutes(2), Duration.ofMinutes(10))
    private val THEN: Duration = Duration.ofHours(1)

    /** The wait after the failure of try number [failures] (1 for the first failure). */
    fun delay(failures: Int): Duration = DELAYS.getOrNull(failures.coerceAtLeast(1) - 1) ?: THEN
}
