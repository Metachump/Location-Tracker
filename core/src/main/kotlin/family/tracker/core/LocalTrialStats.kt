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

/** Fixed fields only. No fix objects, free-form messages, transition history or absolute times. */
fun LocalTrialStats.testLog(
    nowMs: Long, battery: Int?, samples: Long, rejected: Long, reports: Long,
    mode: Mode, cadence: Cadence?, transitionReady: Boolean, periodicReady: Boolean,
    fixAccuracy: Double?, fixElapsedMillis: Long?
): String = buildString {
    appendLine("Pixel Trial v1")
    appendLine("Elapsed seconds: ${(nowMs - startedMs).coerceAtLeast(0) / 1000}")
    appendLine("First accepted fix ms: ${firstFixMs ?: "waiting"}")
    appendLine("Latest accuracy m: ${fixAccuracy?.takeIf { it.isFinite() } ?: "unknown"}")
    appendLine("Fix age seconds: ${fixElapsedMillis?.let { (nowMs - it).coerceAtLeast(0) / 1000 } ?: "unknown"}")
    appendLine("Accepted: $samples")
    appendLine("Rejected: $rejected")
    appendLine("Local reports: $reports")
    appendLine("Mode: ${mode.name}")
    appendLine("Sample target seconds: ${cadence?.sampleSec ?: "unknown"}")
    appendLine("Report target seconds: ${cadence?.uploadSec ?: "unknown"}")
    appendLine("Motion transitions registered: $transitionReady")
    appendLine("Periodic activity registered: $periodicReady")
    appendLine("Battery start percent: ${initialPercent ?: "unknown"}")
    appendLine("Battery latest percent: ${battery ?: "unknown"}")
    appendLine("Power connected or unknown during run: $powerObserved")
    appendLine("Whole-phone charge used uAh: ${usedMicroAh ?: "unavailable"}")
}
