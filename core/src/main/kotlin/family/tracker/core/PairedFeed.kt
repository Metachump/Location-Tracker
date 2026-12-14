package family.tracker.core

/** One foreground pairing. Durations measure observations on this phone's elapsed clock. */
data class PairedFeed(
    val places: List<DemoPlace> = defaultDemoPlaces(),
    val prefs: DemoPreferences = DemoPreferences(),
    val history: List<DemoMoment> = emptyList(),
    val alerts: List<DemoNotice> = emptyList(),
    private val sequence: Long = 0,
    private val started: Long = 0,
    private val lastSeen: Long = 0,
    private val freshUntil: Long = 0,
    private val stop: Int = -1,
    private val inside: Map<String, Long> = emptyMap()
) {
    val available get() = stop >= 0
    val summary get() = "Peer activity: ${history.size} samples · ${alerts.size} alerts"
    fun isInside(place: DemoPlace) = place.name in inside
    fun reset() = PairedFeed(places, prefs)
    fun clearActivity() = copy(history = emptyList(), alerts = emptyList(),
        inside = inside.mapValues { 0L }, started = lastSeen)
    fun edit(updated: List<DemoPlace>) = if (updated == places) this else PairedFeed(updated, prefs)
    fun configure(next: DemoPreferences) = if (!next.sharing) PairedFeed(places, next) else copy(
        prefs = next, history = if (next.history) history else emptyList(),
        alerts = alerts.filter { next.allows(it.type) },
        inside = if (next.history == prefs.history) inside else inside.mapValues { (lastSeen - started) / 1000 }
    )

    fun observe(peer: LabReading?, sharing: Boolean, now: Long): PairedFeed {
        if (!sharing || !prefs.sharing || peer == null || peer.marker.member != PreviewMember.B ||
            peer.marker.stale || peer.leaseAgeSeconds !in 0L..89L || now < 0) return reset()
        val seq = peer.sequence ?: return reset()
        val index = labPointNumber(peer.marker) - 1
        if (index !in fictionalRoute.indices || seq !in 1L..Int.MAX_VALUE.toLong()) return reset()
        if (available && (now < lastSeen || seq < sequence)) return reset()
        if (available && seq == sequence) return if (index == stop) this else reset()

        val continuous = available && seq == sequence + 1 && now < freshUntil
        val prior = if (continuous) this else reset()
        val origin = if (continuous) started else now
        val elapsed = (now - origin) / 1000
        val occupied = mutableMapOf<String, Long>()
        val visits = mutableListOf<DemoVisit>()
        val notices = mutableListOf<DemoNotice>()
        for (place in places) {
            val since = prior.inside[place.name]
            val present = place.contains(fictionalRoute[index])
            if (present) occupied[place.name] = since ?: elapsed
            if (!continuous || present == (since != null)) continue
            val crossing = DemoCrossing(place.name, present, elapsed)
            visits += DemoVisit(crossing, since?.let { elapsed - it })
            val kind = if (present) DemoNoticeType.ARRIVAL else DemoNoticeType.DEPARTURE
            if (prefs.allows(kind)) notices += DemoNotice(kind, elapsed, place.name)
        }
        val moment = DemoMoment(elapsed, index, occupied, visits)
        return copy(sequence = seq, started = origin, lastSeen = now, freshUntil = now + (90 - peer.leaseAgeSeconds) * 1000, stop = index, inside = occupied,
            history = if (prefs.history) (prior.history + moment).takeLast(24) else emptyList(),
            alerts = (notices + prior.alerts).take(12))
    }
}

/** Only for the existing bounded clock-skew re-read. Never a source of visible points. */
class RecheckFeed(private val prior: PairedFeed, private val sequence: Long, private val seen: Long) {
    fun expired(now: Long) = now < seen || now - seen >= 4000L
    fun resume(confirmed: Long?, firstSeen: Long, now: Long): PairedFeed? =
        prior.takeIf { confirmed == sequence && firstSeen == seen && !expired(now) }
}
