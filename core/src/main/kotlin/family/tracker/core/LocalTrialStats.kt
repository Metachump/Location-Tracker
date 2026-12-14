package family.tracker.core

/** Only elapsed durations and whole-device readings. No raw fix, identifiers or wall time. */
data class LocalTrialStats(
    val startedMs: Long,
    val initialPercent: Int?,
    private val initialCharge: Long?,
    val powerObserved: Boolean,
    val firstFixMs: Long? = null,
    val usedMicroAh: Long? = null
) {
    fun observe(nowMs: Long, charge: Long?, plugged: Boolean, accepted: Boolean): LocalTrialStats {
        if (nowMs < startedMs) return this
        val powered = powerObserved || plugged
        val used = if (!powered && initialCharge != null && initialCharge > 0 &&
            charge != null && charge in 1L..initialCharge) initialCharge - charge else null
        return copy(
            powerObserved = powered,
            firstFixMs = firstFixMs ?: if (accepted) nowMs - startedMs else null,
            usedMicroAh = used
        )
    }
}
