package family.tracker.core

/** One foreground session. Only server acknowledgements advance this schedule. */
data class LabReportSchedule(
    val acknowledgedAt: Long,
    private val lastSeconds: Long? = null,
    private val repeatedStill: Boolean = false
) {
    fun acknowledged(now: Long, seconds: Long): LabReportSchedule {
        require(now >= acknowledgedAt)
        return LabReportSchedule(now, seconds, seconds == 60L && lastSeconds == 60L)
    }

    // The first sample and mode changes respect the same floor as regular writes.
    fun delayMs(now: Long, seconds: Long): Long {
        if (now < acknowledgedAt) return 0L // Wake the worker to close this session.
        val interval = when {
            lastSeconds != seconds -> LAB_PUBLICATION_FLOOR_MS
            repeatedStill -> 75_000L
            else -> seconds * 1000L
        }
        return (interval - (now - acknowledgedAt)).coerceAtLeast(0L)
    }

    fun expired(now: Long) = now < acknowledgedAt || now - acknowledgedAt >= LAB_SAMPLE_LEASE_MS
}
