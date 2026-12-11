package family.tracker.core

import kotlin.math.*

enum class Activity { UNKNOWN, STILL, WALKING, RUNNING, CYCLING, DRIVING }
enum class Mode { PAUSED, ACQUIRING, STATIONARY, KNOWN_PLACE, QUIET, WALKING, ACTIVE, DRIVING, LIVE }
enum class Accuracy { NONE, LOW, BALANCED, HIGH }
enum class PlaceEvent { NONE, ENTER, EXIT }
data class Cadence(val sampleSec: Long, val uploadSec: Long, val accuracy: Accuracy)
data class Config(
    val stationarySec: Long = 600, val knownPlaceSec: Long = 900,
    val quietSec: Long = 1800, val walkingSec: Long = 30,
    val activeSec: Long = 15, val drivingSec: Long = 15, val liveSec: Long = 5,
    val settleSec: Long = 180, val quietAfterSec: Long = 7200,
    val maxFixAgeSec: Long = 60, val maxAccuracyMeters: Double = 100.0,
    val historyDistanceMeters: Double = 25.0, val lowBatteryPercent: Int = 15
) {
    init {
        require(listOf(stationarySec,knownPlaceSec,quietSec,walkingSec,activeSec,drivingSec,liveSec,settleSec,quietAfterSec,maxFixAgeSec).all { it in 1..86400 })
        require(maxAccuracyMeters.isFinite() && maxAccuracyMeters > 0)
        require(historyDistanceMeters.isFinite() && historyDistanceMeters > 0)
        require(lowBatteryPercent in 0..100)
    }
    companion object { fun responsive() = Config(stationarySec=60, knownPlaceSec=60, walkingSec=10, drivingSec=5) }
}
data class Fix(val lat: Double, val lon: Double, val accuracyMeters: Double, val capturedSec: Long, val speedMps: Double? = null, val speedAccuracyMps: Double? = null) {
    fun valid(now: Long, config: Config): Boolean = lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0 && accuracyMeters.isFinite() && accuracyMeters in 0.0..config.maxAccuracyMeters && capturedSec in 0..now && now-capturedSec <= config.maxFixAgeSec
}
data class Input(
    val nowSec: Long, val sharing: Boolean, val activity: Activity = Activity.UNKNOWN,
    val fix: Fix? = null, val knownPlace: Boolean = false, val placeEvent: PlaceEvent = PlaceEvent.NONE,
    val quietWindow: Boolean = false, val batteryPercent: Int = 100,
    val charging: Boolean = false, val requestLive: Boolean = false, val cancelLive: Boolean = false
) { init { require(nowSec >= 0); require(batteryPercent in 0..100) } }
data class State(
    val mode: Mode = Mode.PAUSED, val lastEventSec: Long? = null,
    val motionMode: Mode = Mode.ACQUIRING, val stillSinceSec: Long? = null,
    val liveUntilSec: Long? = null, val lastReportSec: Long? = null,
    val lastLocation: Fix? = null, val lastHistory: Fix? = null,
    val awaitingFix: Boolean = false
)
data class Report(val capturedFix: Fix?, val observedSec: Long, val mode: Mode, val batteryPercent: Int, val appendHistory: Boolean)
data class Decision(val state: State, val cadence: Cadence, val requestFreshFix: Boolean, val report: Report?)

/** Pure policy. Times are monotonic seconds from the same boot; never use as wall timestamps.
 * Caller serializes events and atomically persists new state with any outbound report in its local queue.
 * A null capturedFix is a heartbeat only: it must not overwrite the last location or capture time.
 */
class TrackingEngine(private val config: Config = Config()) {
    fun step(previous: State, input: Input): Decision {
        val now = input.nowSec
        require(previous.lastEventSec == null || now >= previous.lastEventSec) { "Reset state after reboot; reject out-of-order events" }
        if (!input.sharing) return Decision(State(lastEventSec=now), Cadence(0,0,Accuracy.NONE), false, null)
        val fix = input.fix?.takeIf { it.valid(now,config) }
        val speed = fix?.speedMps?.takeIf { it.isFinite() && it >= 0 && fix.accuracyMeters <= 30 && now-fix.capturedSec <= 15 }
        val resume = previous.mode == Mode.PAUSED
        var stillSince = previous.stillSinceSec
        var motion = previous.motionMode
        // High speed can override an inconsistent STILL classification; never infer inactivity from UNKNOWN alone.
        val movement = when {
            input.activity == Activity.DRIVING || (speed != null && speed >= 8) -> Mode.DRIVING
            input.activity == Activity.RUNNING || input.activity == Activity.CYCLING -> Mode.ACTIVE
            input.activity == Activity.WALKING || (speed != null && speed >= 1.5) -> Mode.WALKING
            else -> null
        }
        if (movement != null) { motion = movement; stillSince = null }
        else if (input.activity == Activity.STILL) {
            stillSince = stillSince ?: now
            if (now-stillSince >= config.settleSec) motion = Mode.STATIONARY
        } else { stillSince = null } // unknown never establishes a stationary dwell
        if (input.placeEvent == PlaceEvent.EXIT && movement == null) { motion = Mode.ACQUIRING; stillSince = null }
        val base = when {
            motion == Mode.STATIONARY && stillSince != null && input.quietWindow && now-stillSince >= config.quietAfterSec -> Mode.QUIET
            motion == Mode.STATIONARY && input.knownPlace && input.placeEvent != PlaceEvent.EXIT -> Mode.KNOWN_PLACE
            else -> motion
        }
        val liveUntil = when {
            input.cancelLive -> null
            input.requestLive && (input.batteryPercent > config.lowBatteryPercent || input.charging) -> now+300
            previous.liveUntilSec != null && now < previous.liveUntilSec -> previous.liveUntilSec
            else -> null
        }
        val mode = if (liveUntil != null) Mode.LIVE else base
        val low = input.batteryPercent <= config.lowBatteryPercent && !input.charging
        val cadence = cadence(mode,low)
        val changed = previous.mode != mode
        val event = input.placeEvent != PlaceEvent.NONE
        val due = previous.lastReportSec == null || now-previous.lastReportSec >= cadence.uploadSec
        val waiting = previous.awaitingFix || resume || changed || event
        // Reject repeated or older fixes as new locations; heartbeats may still report connectivity.
        val fresh = fix?.takeIf { (previous.lastLocation?.capturedSec ?: -1) < it.capturedSec && (!waiting || now-it.capturedSec <= 15) }
        val shouldReport = resume || changed || event || due || (previous.awaitingFix && fresh != null)
        val report = if (shouldReport) {
            val history = fresh != null && (previous.lastHistory == null ||
                distanceMeters(previous.lastHistory,fresh) >= max(config.historyDistanceMeters, max(previous.lastHistory.accuracyMeters,fresh.accuracyMeters))) &&
                (previous.lastHistory == null || fresh.capturedSec-previous.lastHistory.capturedSec >= historyInterval(mode))
            Report(fresh, now, mode, input.batteryPercent, history)
        } else null
        val awaiting = if (report?.capturedFix != null) false else waiting || due
        // Only request on a new trigger or scheduled report, not on every callback while waiting.
        val request = report != null && report.capturedFix == null && (resume || changed || event || due)
        return Decision(State(mode,now,motion,stillSince,liveUntil,if(report!=null)now else previous.lastReportSec,
            report?.capturedFix ?: previous.lastLocation, if(report?.appendHistory==true)report.capturedFix else previous.lastHistory,awaiting),cadence,request,report)
    }
    private fun historyInterval(mode: Mode): Long = when(mode) { Mode.LIVE,Mode.DRIVING,Mode.ACTIVE -> 15; Mode.WALKING -> 30; else -> 0 }
    private fun cadence(mode: Mode, low: Boolean): Cadence {
        val base = when(mode) {
            Mode.PAUSED -> Cadence(0,0,Accuracy.NONE)
            Mode.ACQUIRING -> Cadence(15,30,Accuracy.BALANCED)
            Mode.STATIONARY -> Cadence(config.stationarySec,config.stationarySec,Accuracy.LOW)
            Mode.KNOWN_PLACE -> Cadence(config.knownPlaceSec,config.knownPlaceSec,Accuracy.LOW)
            Mode.QUIET -> Cadence(config.quietSec,config.quietSec,Accuracy.LOW)
            Mode.WALKING -> Cadence(min(15,config.walkingSec),config.walkingSec,Accuracy.BALANCED)
            Mode.ACTIVE -> Cadence(min(5,config.activeSec),config.activeSec,Accuracy.HIGH)
            Mode.DRIVING -> Cadence(min(5,config.drivingSec),config.drivingSec,Accuracy.HIGH)
            Mode.LIVE -> Cadence(config.liveSec,config.liveSec,Accuracy.HIGH)
        }
        if (!low || mode == Mode.PAUSED) return base
        val moving = mode in setOf(Mode.ACQUIRING,Mode.WALKING,Mode.ACTIVE,Mode.DRIVING,Mode.LIVE)
        val floor = if(moving) 60L else 900L
        return Cadence(max(base.sampleSec,floor),max(base.uploadSec,floor),if(moving) Accuracy.BALANCED else Accuracy.LOW)
    }
}
fun distanceMeters(a: Fix,b: Fix): Double {
    val dLat = Math.toRadians(b.lat-a.lat); val dLon = Math.toRadians(b.lon-a.lon)
    val h = sin(dLat/2).pow(2)+cos(Math.toRadians(a.lat))*cos(Math.toRadians(b.lat))*sin(dLon/2).pow(2)
    return 6371000.0*2*asin(sqrt(h.coerceIn(0.0,1.0)))
}
