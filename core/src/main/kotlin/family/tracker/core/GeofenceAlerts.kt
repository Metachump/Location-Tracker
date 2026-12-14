package family.tracker.core

/** Pure policy. Callers supply places and fixes; nothing is stored, sent or logged here. */
enum class GeofenceKind { ARRIVAL, DEPARTURE }

data class GeofencePlace(val id: String, val lat: Double, val lon: Double, val radiusMeters: Double) {
    init {
        require(id.isNotBlank())
        require(lat.isFinite() && lat in -90.0..90.0 && lon.isFinite() && lon in -180.0..180.0)
        require(radiusMeters.isFinite() && radiusMeters in 25.0..5000.0)
    }
}

data class GeofenceAlert(val placeId: String, val kind: GeofenceKind, val capturedSec: Long)

data class GeofenceConfig(
    val confirmFixes: Int = 2,
    val minDwellSec: Long = 30,
    val cooldownSec: Long = 120,
    val maxGapSec: Long = 900,
    val maxAgeSec: Long = 120,
    val maxAccuracyMeters: Double = 100.0
) {
    init {
        require(confirmFixes in 1..10)
        require(minDwellSec in 0..3600 && cooldownSec in 0..86400)
        require(maxGapSec in 1..86400 && maxAgeSec in 1..86400)
        require(maxAccuracyMeters.isFinite() && maxAccuracyMeters > 0)
    }
}

data class GeofenceCandidate(val toInside: Boolean, val count: Int, val sinceSec: Long)

data class GeofenceState(
    val inside: Map<String, Boolean> = emptyMap(),
    val candidates: Map<String, GeofenceCandidate> = emptyMap(),
    val lastAlertSec: Map<String, Long> = emptyMap(),
    val lastFixSec: Long? = null
)

/**
 * Emits at most one alert per confirmed transition.
 * - The first sighting of a place sets its state silently, so starting up never alerts.
 * - A fix is confidently inside only if distance <= radius - accuracy, and confidently outside
 *   only if distance >= radius + accuracy. Anything between changes nothing.
 * - A transition needs confirmFixes consecutive confident fixes spanning minDwellSec.
 * - A confirmed transition is held until cooldownSec has passed since that place's last alert.
 * - Invalid, inaccurate, future, stale, repeated and older fixes are ignored.
 * - A gap longer than maxGapSec discards pending candidates instead of bridging missed time.
 * Times are monotonic seconds from the same boot, matching TrackingEngine.
 */
class GeofenceTracker(private val config: GeofenceConfig = GeofenceConfig()) {
    fun step(previous: GeofenceState, places: List<GeofencePlace>, fix: Fix, nowSec: Long): Pair<GeofenceState, List<GeofenceAlert>> {
        require(places.map { it.id }.distinct().size == places.size)
        val usable = fix.lat.isFinite() && fix.lon.isFinite() && fix.lat in -90.0..90.0 && fix.lon in -180.0..180.0 &&
            fix.accuracyMeters.isFinite() && fix.accuracyMeters in 0.0..config.maxAccuracyMeters &&
            fix.capturedSec in 0..nowSec && nowSec - fix.capturedSec <= config.maxAgeSec
        val last = previous.lastFixSec
        if (!usable || (last != null && fix.capturedSec <= last)) return previous to emptyList()
        val gapped = last != null && fix.capturedSec - last > config.maxGapSec
        val ids = places.map { it.id }.toSet()
        val inside = mutableMapOf<String, Boolean>()
        val candidates = mutableMapOf<String, GeofenceCandidate>()
        val lastAlert = previous.lastAlertSec.filterKeys { it in ids }.toMutableMap()
        val alerts = mutableListOf<GeofenceAlert>()
        for (place in places) {
            val distance = distanceMeters(Fix(place.lat, place.lon, 0.0, 0), fix)
            val sure: Boolean? = when {
                distance <= place.radiusMeters - fix.accuracyMeters -> true
                distance >= place.radiusMeters + fix.accuracyMeters -> false
                else -> null
            }
            val known = previous.inside[place.id]
            if (known == null) {
                if (sure != null) inside[place.id] = sure
                continue
            }
            inside[place.id] = known
            var candidate = if (gapped) null else previous.candidates[place.id]
            if (sure != null && sure == known) candidate = null
            else if (sure != null) {
                candidate = if (candidate != null && candidate.toInside == sure) candidate.copy(count = candidate.count + 1)
                else GeofenceCandidate(sure, 1, fix.capturedSec)
            }
            if (candidate != null) {
                val cooled = lastAlert[place.id]?.let { fix.capturedSec - it >= config.cooldownSec } ?: true
                if (candidate.count >= config.confirmFixes && fix.capturedSec - candidate.sinceSec >= config.minDwellSec && cooled) {
                    val kind = if (candidate.toInside) GeofenceKind.ARRIVAL else GeofenceKind.DEPARTURE
                    alerts += GeofenceAlert(place.id, kind, fix.capturedSec)
                    inside[place.id] = candidate.toInside
                    lastAlert[place.id] = fix.capturedSec
                    candidate = null
                }
            }
            if (candidate != null) candidates[place.id] = candidate
        }
        return GeofenceState(inside, candidates, lastAlert, fix.capturedSec) to alerts
    }
}
