package family.tracker.core

/** In-memory adapter for one explicitly started session. All calls must be serialized. */
class LocalSession(private val config: Config, val startedMillis: Long) {
    private val engine = TrackingEngine(config)
    private var state = State()
    private var evidenceMillis = startedMillis - 1
    private var lastCaptureMillis = startedMillis - 1
    private var lastNowMillis = startedMillis
    var activity = Activity.UNKNOWN
        private set
    var active = true
        private set
    var acceptedSamples = 0L
        private set
    var rejectedSamples = 0L
        private set
    var reports = 0L
        private set
    var historyPoints = 0L
        private set
    var latestFix: Fix? = null
        private set

    /** Ignore events from before consent, the future, or older than the latest evidence. */
    fun activityEvent(value: Activity, eventMillis: Long, nowMillis: Long): Boolean {
        if (!active || eventMillis < startedMillis || eventMillis <= evidenceMillis ||
            eventMillis > nowMillis || nowMillis - eventMillis > 120_000) return false
        evidenceMillis = eventMillis
        activity = value
        return true
    }

    fun step(nowMillis: Long, battery: Int, charging: Boolean,
             fix: Fix? = null, captureMillis: Long? = null): Decision? {
        if (!active || nowMillis < lastNowMillis) return null
        lastNowMillis = nowMillis
        val accepted = if (fix != null) {
            if (captureMillis != null && captureMillis >= startedMillis &&
                captureMillis > lastCaptureMillis && captureMillis <= nowMillis &&
                nowMillis - captureMillis <= config.maxFixAgeSec * 1000 &&
                fix.capturedSec == captureMillis / 1000 && fix.valid(nowMillis / 1000, config)) {
                lastCaptureMillis = captureMillis
                acceptedSamples++
                latestFix = fix
                fix
            } else { rejectedSamples++; null }
        } else null
        val decision = engine.step(state, Input(nowMillis / 1000, true, activity, accepted,
            batteryPercent = battery.coerceIn(0, 100), charging = charging))
        state = decision.state
        if (decision.report != null) reports++
        if (decision.report?.appendHistory == true) historyPoints++
        return decision
    }

    fun stop() {
        active = false
        state = State()
        latestFix = null
        activity = Activity.UNKNOWN
        acceptedSamples = 0
        rejectedSamples = 0
        reports = 0
        historyPoints = 0
    }
}
