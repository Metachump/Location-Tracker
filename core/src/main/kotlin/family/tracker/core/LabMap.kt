package family.tracker.core

/** Only a small clock offset on a confirmed event warrants a single recheck. */
fun labRecheckDelay(wall: Long, stamp: Long?, cached: Boolean, pending: Boolean): Long? {
    if (cached || pending || stamp == null || wall < 0 || stamp <= wall) return null
    return (stamp - wall).takeIf { it <= 2_000 }?.plus(100)
}

/** One slot per member, held only in the foreground. Deadlines use elapsed time. */
data class LabReading(val marker: GeoMarker, val leaseAgeSeconds: Long, val sequence: Long? = null) {
    val canFollow get() = !marker.stale
}

class LabMap {
    private data class Sample(val slot: Int, val received: Long, val deadline: Long, val sequence: Long? = null)
    private val samples = mutableMapOf<PreviewMember, Sample>()

    fun clear() = samples.clear()
    fun hidePeer() { samples.remove(PreviewMember.B) }

    fun peer(slot: Long?, now: Long, wallNow: Long, serverTime: Long?, cached: Boolean, pending: Boolean,
             firstSeen: Long = now, sequence: Long? = null) {
        hidePeer()
        val remaining = labSampleRemainingMs(wallNow, serverTime, cached, pending)
        if (slot != null && slot in 0L..3L && remaining > 0) {
            val deadline = minOf(now + remaining, firstSeen + LAB_SAMPLE_LEASE_MS)
            if (firstSeen <= now && now < deadline) samples[PreviewMember.B] = Sample(slot.toInt(), now, deadline, sequence)
        }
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
            // Slots have no confirmed motion metadata. Never infer stillness from repeats.
            val visibility = reportVisibility(age, sample.deadline - now)
            if (visibility == ReportVisibility.HIDDEN) return@mapNotNull null
            val stale = visibility == ReportVisibility.LAST_KNOWN
            LabReading(GeoMarker(member, fictionalRoute[sample.slot].fictionalGeoPoint(), 0.0, stale),
                age / 1000L, sample.sequence)
        }
    }
}

fun labPointNumber(marker: GeoMarker): Int =
    fictionalRoute.indexOfFirst { it.fictionalGeoPoint() == marker.point } + 1

// Fit the entire fictional route so motion remains visible even with just one member.
val labOverview = GeoCamera.fit(fictionalRoute.map {
    GeoMarker(PreviewMember.B, it.fictionalGeoPoint(), 0.0, false)
})
