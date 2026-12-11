package family.tracker.core

/** In-memory adapter for one explicitly started session. All calls must be serialized. */
class LocalSession(private val config: Config, val startedMillis: Long, private val enhanced: Boolean = false) {
    private val engine = TrackingEngine(config)
    private var state = State()
    private val fusion = MotionFusion()
    var effectiveActivity = Activity.UNKNOWN
        private set
    var explanation = "Waiting for motion evidence"
        private set
    private val transitions = mutableListOf<String>()
    fun recentTransitions(): List<String> = transitions.toList()
    fun projectedWrites(nowMillis: Long): Long? {
        val elapsed = nowMillis - startedMillis
        return if (!active || elapsed < 300_000) null else ((reports + historyPoints) * 86_400_000.0 / elapsed).toLong()
    }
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
    fun activityEvent(value: Activity, eventMillis: Long, nowMillis: Long, confidence: Int = 100, transition: Boolean = true): Boolean {
        if (!active || eventMillis < startedMillis || eventMillis <= evidenceMillis ||
            eventMillis > nowMillis || nowMillis - eventMillis > 120_000) return false
        evidenceMillis = eventMillis
        activity = value
        if (enhanced) fusion.sensor(value, eventMillis, confidence, transition)
        return true
    }

    fun step(nowMillis: Long, battery: Int, charging: Boolean,
             fix: Fix? = null, captureMillis: Long? = null, quietWindow: Boolean = false,
             requestLive: Boolean = false, cancelLive: Boolean = false): Decision? {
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
        if (enhanced && accepted != null && captureMillis != null && nowMillis - captureMillis <= 15_000)
            fusion.gps(accepted, captureMillis)
        val (motion, reason) = if (enhanced) fusion.effective(nowMillis) else activity to "Activity recognition"
        effectiveActivity = motion
        val previousMode = state.mode
        // Stale evidence must not leave the device indefinitely in a slow stationary mode.
        if (enhanced && motion == Activity.UNKNOWN && state.motionMode != Mode.ACQUIRING)
            state = state.copy(motionMode = Mode.ACQUIRING, stillSinceSec = null)
        // In enhanced mode only the fusion layer interprets GPS speed.
        val policyFix = if (enhanced) accepted?.copy(speedMps = null) else accepted
        val low = battery <= config.lowBatteryPercent && !charging
        val decision = engine.step(state, Input(nowMillis / 1000, true, motion, policyFix,
            quietWindow = quietWindow, batteryPercent = battery.coerceIn(0, 100), charging = charging,
            requestLive = requestLive, cancelLive = cancelLive || (enhanced && low)))
        state = decision.state
        explanation = when {
            enhanced && low -> "$reason; low battery cadence"
            state.mode == Mode.LIVE -> "Locally requested five-minute boost"
            state.mode == Mode.QUIET -> "$reason; quiet window and sustained stillness"
            motion == Activity.STILL && state.mode != Mode.STATIONARY && state.mode != Mode.KNOWN_PLACE -> "$reason; waiting for stationary dwell"
            else -> reason
        }
        if (previousMode != state.mode) {
            if (transitions.size >= 12) transitions.removeAt(0)
            transitions.add("+${(nowMillis-startedMillis)/1000}s $previousMode → ${state.mode}: $explanation")
        }
        if (decision.report != null) reports++
        if (decision.report?.appendHistory == true) historyPoints++
        return decision
    }

    fun stop() {
        active = false
        state = State()
        latestFix = null
        activity = Activity.UNKNOWN
        effectiveActivity = Activity.UNKNOWN
        explanation = "Stopped"
        transitions.clear()
        acceptedSamples = 0
        rejectedSamples = 0
        reports = 0
        historyPoints = 0
    }
}
