package family.tracker.core

/** Session-only fictional stop indices. No device coordinates or wall clock. */
data class DemoVisit(val crossing: DemoCrossing, val observedSeconds: Long?)

data class DemoMoment(
    val seconds: Long,
    val stop: Int,
    val insideSince: Map<String, Long>,
    val visits: List<DemoVisit>
) {
    val point get() = fictionalRoute[stop]
}

class DemoHistory private constructor(private val moments: List<DemoMoment>) {
    constructor() : this(emptyList())

    // Adjacent trips share a single endpoint so replay starts where the previous trip ended.
    val tripCount get() = if (moments.isEmpty()) 0 else (moments.size + 2) / 4
    fun trip(index: Int): List<DemoMoment> {
        require(index in 0 until tripCount)
        return moments.drop(index * 4).take(5)
    }

    fun advance(places: List<DemoPlace>, before: PreviewPlayback, after: PreviewPlayback): DemoHistory {
        val start = before.currentPartnerPoint() ?: return DemoHistory()
        if (after.currentPartnerPoint() == null || after.scenario != before.scenario ||
            after.seconds < before.seconds) return DemoHistory()
        if (after.lastSample == before.lastSample && after.step == before.step) return this
        if (!before.canMove || after != before.nextSample()) return DemoHistory()
        val previous = moments.lastOrNull()
        val base = if (previous?.stop == before.step && previous.seconds == before.lastSample) moments
            else listOf(DemoMoment(before.lastSample, before.step,
                places.filter { it.contains(start) }.associate { it.name to before.lastSample }, emptyList()))
        val inside = base.last().insideSince.toMutableMap()
        val visits = demoCrossings(places, before, after).map { event ->
            if (event.arrived) {
                inside[event.place] = event.seconds
                DemoVisit(event, null)
            } else {
                DemoVisit(event, inside.remove(event.place)?.let { event.seconds - it })
            }
        }
        return DemoHistory(base + DemoMoment(after.lastSample, after.step, inside, visits))
    }
}
