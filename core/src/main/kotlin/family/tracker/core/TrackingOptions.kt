package family.tracker.core

/** User preferences only; no consent, locations, or session data are persisted. */
data class TrackingOptions(
    val config: Config = Config(),
    val quietEnabled: Boolean = false,
    val quietStartHour: Int = 23,
    val quietEndHour: Int = 7
) {
    init {
        require(quietStartHour in 0..23 && quietEndHour in 0..23 && quietStartHour != quietEndHour)
        require(config.drivingSec in 5..300 && config.walkingSec in 5..300 && config.activeSec in 5..300)
        require(config.stationarySec in 60..3600 && config.quietSec in 60..7200 && config.quietSec >= config.stationarySec)
        require(config.lowBatteryPercent in 5..50)
    }
    fun inQuietWindow(hour: Int): Boolean {
        require(hour in 0..23)
        return quietEnabled && if (quietStartHour < quietEndHour) hour in quietStartHour until quietEndHour
        else hour >= quietStartHour || hour < quietEndHour
    }
    companion object {
        fun saver() = TrackingOptions(Config(stationarySec = 900, knownPlaceSec = 900, quietSec = 3600,
            walkingSec = 60, activeSec = 30, drivingSec = 30))
        fun responsive() = TrackingOptions(Config.responsive())
    }
}

/** Confidence-aware activity evidence, independent of the original policy. Times are monotonic ms. */
class MotionFusion {
    private var sensor = Activity.UNKNOWN
    private var sensorAt = -1L
    private var speedCandidate = Activity.UNKNOWN
    private var speedAt = -1L
    private var speedCount = 0
    private var confirmedSpeed = Activity.UNKNOWN
    private var confirmedAt = -1L
    fun sensor(value: Activity, at: Long, confidence: Int, transition: Boolean) {
        if (value == Activity.UNKNOWN || (!transition && confidence < 75)) return
        sensor = value; sensorAt = at
        // A credible new classification invalidates older GPS evidence, not newer evidence.
        if (value != Activity.STILL && transition) {
            if (at >= confirmedAt) { confirmedSpeed = Activity.UNKNOWN; confirmedAt = -1L }
            if (at >= speedAt) { speedCandidate = Activity.UNKNOWN; speedCount = 0; speedAt = -1L }
        }
    }
    fun gps(fix: Fix, at: Long) {
        val speed = fix.speedMps ?: return
        val uncertainty = fix.speedAccuracyMps ?: return
        if (!speed.isFinite() || !uncertainty.isFinite() || uncertainty < 0 || speed < 0 || fix.accuracyMeters > 30) return
        val lower = speed - uncertainty
        val candidate = when {
            uncertainty <= 2 && lower >= 8 -> Activity.DRIVING
            uncertainty <= 0.75 && lower >= 1.5 -> Activity.WALKING
            else -> Activity.UNKNOWN
        }
        if (candidate == Activity.UNKNOWN) { speedCandidate = candidate; speedCount = 0; speedAt = at; return }
        speedCount = if (candidate == speedCandidate && at - speedAt in 1..30_000) speedCount + 1 else 1
        speedCandidate = candidate; speedAt = at
        if (speedCount >= 2) { confirmedSpeed = candidate; confirmedAt = at }
    }
    fun effective(now: Long): Pair<Activity, String> {
        val freshSensor = sensorAt >= 0 && now - sensorAt in 0..180_000
        val freshGps = confirmedAt >= 0 && now - confirmedAt in 0..45_000
        // GPS driving can override STILL. GPS walking must not downgrade a credible driving/cycling/running signal.
        if (freshGps && (!freshSensor || sensor == Activity.STILL || (confirmedSpeed == Activity.DRIVING && sensor == Activity.WALKING)))
            return confirmedSpeed to "Two accurate GPS speed observations"
        if (freshSensor) return sensor to "Recent confident activity recognition"
        return Activity.UNKNOWN to "No recent reliable motion evidence; reacquiring"
    }
}
