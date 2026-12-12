package family.tracker.lab

import family.tracker.core.GeoMarker
import family.tracker.core.LAB_SAMPLE_LEASE_MS
import family.tracker.core.LabMap

/** Signed-out scenarios only. No account state or device positions enter this trial. */
internal class StreetMarkerTrial {
    private val map = LabMap()
    private var elapsed = 0L

    fun start() {
        clear()
        val serverTime = 1_000L
        map.acknowledged(slot = 0, sent = elapsed)
        map.peer(slot = 1, now = elapsed, wallNow = serverTime, serverTime = serverTime,
            cached = false, pending = false)
    }

    fun pausePeer() = map.hidePeer()

    fun expire() {
        elapsed += LAB_SAMPLE_LEASE_MS
        map.markers(elapsed)
    }

    fun clear() {
        map.clear()
        elapsed = 0L
    }

    fun markers(): List<GeoMarker> = map.markers(elapsed)
}
