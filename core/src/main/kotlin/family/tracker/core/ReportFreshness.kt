package family.tracker.core

enum class ReportVisibility { CURRENT, LAST_KNOWN, HIDDEN }

// Only an explicitly confirmed stationary cadence can widen the last-known window.
enum class ReportWindow(val hideAfterMs: Long) {
    STANDARD(120_000), STILL_10_MIN(720_000), STILL_15_MIN(1_020_000)
}

/**
 * Ages and remaining authorization are evaluated at the same elapsed-clock tick.
 * Age includes any delay before receipt. Never restart it on replay or reconnect.
 * A positive lease is necessary even for a last-known display.
 */
fun reportVisibility(
    ageMs: Long,
    leaseRemainingMs: Long,
    window: ReportWindow = ReportWindow.STANDARD,
    connected: Boolean = true,
    authorized: Boolean = true
): ReportVisibility = when {
    !authorized || !connected || leaseRemainingMs <= 0 || ageMs < 0 ||
        ageMs >= window.hideAfterMs -> ReportVisibility.HIDDEN
    ageMs >= 90_000 -> ReportVisibility.LAST_KNOWN
    else -> ReportVisibility.CURRENT
}
