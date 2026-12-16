package family.tracker.core

/** Only a small clock offset on a confirmed event warrants a single recheck. */
fun labRecheckDelay(wall: Long, stamp: Long?, cached: Boolean, pending: Boolean): Long? {
    if (cached || pending || stamp == null || wall < 0 || stamp <= wall) return null
    return (stamp - wall).takeIf { it <= 2_000 }?.plus(100)
}

/** One slot per member, held only in the foreground. Deadlines use elapsed time. */
data class LabReading(val marker: GeoMarker, val leaseAgeSeconds: Long, val sequence: Long? = null, val reportedMotion: String? = null) {
    val canFollow get() = !marker.stale
}

class LabMap {
    private data class Sample(val slot: Int, val received: Long, val deadline: Long, val sequence: Long? = null, val motion: String? = null)
    private val samples = mutableMapOf<PreviewMember, Sample>()

    // Keep only the current stream identity and counter across listener interruptions.
    // Clearing the display must not make an old report eligible again.
    private var stream: Pair<String, String>? = null
    private var highestSequence = 0L

    fun clear() = samples.clear()
    fun hidePeer() { samples.remove(PreviewMember.B) }

    fun peer(slot: Long?, now: Long, wallNow: Long, serverTime: Long?, cached: Boolean, pending: Boolean,
             firstSeen: Long = now, sequence: Long? = null, motion: String? = null,
             source: Pair<String, String>? = null, priorSequence: Long = 0L) {
        if (source != stream) {
            hidePeer()
            stream = source
            highestSequence = 0
        }
        val remaining = labSampleRemainingMs(wallNow, serverTime, cached, pending)
        val deadline = minOf(now + remaining, firstSeen + LAB_SAMPLE_LEASE_MS)
        if (slot == null || slot !in 0L..3L || firstSeen > now || now >= deadline) {
            hidePeer()
            return
        }
        if (source != null) {
            if (sequence == null || sequence !in 1L..Int.MAX_VALUE.toLong()) {
                hidePeer()
                return
            }
            highestSequence = maxOf(highestSequence, priorSequence)
            // Duplicates cannot renew a lease or restore a hidden point.
            if (sequence <= highestSequence) return
            highestSequence = sequence
        }
        samples[PreviewMember.B] = Sample(slot.toInt(), now, deadline, sequence, motion)
    }

    // Start the lease before the request. Network latency must never extend it.
    fun acknowledged(slot: Int, sent: Long) {
        require(slot in fictionalRoute.indices)
        samples[PreviewMember.A] = Sample(slot, sent, sent + LAB_SAMPLE_LEASE_MS)
    }

    fun markers(now: Long): List<GeoMarker> = readings(now).map { it.marker }

    fun readings(now: Long): List<LabReading> {
        samples.entries.removeAll { now < it.value.received || now >= it.value.deadline }
        return PreviewMember.values().mapNotNull { member ->
            val sample = samples[member] ?: return@mapNotNull null
            val age = LAB_SAMPLE_LEASE_MS - (sample.deadline - now)
            // A reported mode cannot extend the lease or prove continuing movement.
            val visibility = reportVisibility(age, sample.deadline - now)
            if (visibility == ReportVisibility.HIDDEN) return@mapNotNull null
            val stale = visibility == ReportVisibility.LAST_KNOWN
            LabReading(GeoMarker(member, fictionalRoute[sample.slot].fictionalGeoPoint(), 0.0, stale),
                age / 1000L, sample.sequence, if (stale) null else when (sample.motion) {
                    "STILL" -> "Stationary"
                    "WALKING" -> "Walking"
                    "DRIVING" -> "Driving"
                    else -> null
                })
        }
    }
}

fun labPointNumber(marker: GeoMarker): Int =
    fictionalRoute.indexOfFirst { it.fictionalGeoPoint() == marker.point } + 1

// Fit the entire fictional route so motion remains visible even with just one member.
val labOverview = GeoCamera.fit(fictionalRoute.map {
    GeoMarker(PreviewMember.B, it.fictionalGeoPoint(), 0.0, false)
})
