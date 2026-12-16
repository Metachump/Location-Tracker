package family.tracker.core

/** One foreground session. Only server acknowledgements advance this schedule. */
data class LabReportSchedule(
    val acknowledgedAt: Long,
    private val lastMode: SyntheticCadence? = null,
    private val repeatedStill: Boolean = false
) {
    fun acknowledged(now: Long, mode: SyntheticCadence): LabReportSchedule {
        require(now >= acknowledgedAt)
        return LabReportSchedule(now, mode, mode == SyntheticCadence.STILL && lastMode == mode)
    }

    // The first sample and mode changes respect the same floor as regular writes.
    fun delayMs(now: Long, mode: SyntheticCadence): Long {
        if (now < acknowledgedAt) return 0L // Wake the worker to close this session.
        val interval = when {
            lastMode != mode -> LAB_PUBLICATION_FLOOR_MS
            repeatedStill -> 75_000L
            else -> mode.seconds * 1000L
        }
        return (interval - (now - acknowledgedAt)).coerceAtLeast(0L)
    }

    fun expired(now: Long) = now < acknowledgedAt || now - acknowledgedAt >= LAB_SAMPLE_LEASE_MS
}
