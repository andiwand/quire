package at.stefl.quire.upload

import java.time.Duration

/** When a failed upload is tried again (spec/places.md): 30 s, 2 min, 10 min, then every hour. */
object RetrySchedule {
    private val DELAYS =
        listOf(Duration.ofSeconds(30), Duration.ofMinutes(2), Duration.ofMinutes(10))
    private val THEN: Duration = Duration.ofHours(1)

    /**
     * How often a server may answer but not take the file (the folder gone and not made again, the
     * server full, another answer) before the upload stops and Home says why. No network, a timeout
     * or a 5xx is tried again without end: they pass by themselves.
     */
    const val MAX_REFUSALS = 5

    /** The wait after the failure of try number [failures] (1 for the first failure). */
    fun delay(failures: Int): Duration = DELAYS.getOrNull(failures.coerceAtLeast(1) - 1) ?: THEN

    /** True if the upload stops after [refusals] answers that did not take the file. */
    fun givesUp(refusals: Int): Boolean = refusals >= MAX_REFUSALS
}
