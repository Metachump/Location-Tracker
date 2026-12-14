package family.tracker.core

import kotlin.math.hypot

/** Fictional grid only. No addresses, device fixes or persistence. */
data class DemoPlace(val name: String, val stop: Int, val radius: Int = 12) {
    init {
        require(stop in fictionalRoute.indices && radius in 5..35)
    }
    val center get() = fictionalRoute[stop]

    fun contains(point: PreviewPoint): Boolean =
        hypot(point.x - center.x, point.y - center.y) <= radius / 100.0 + 1e-10
}

fun defaultDemoPlaces() = listOf(DemoPlace("Home", 0), DemoPlace("Work", 2))

fun PreviewPlayback.currentPartnerPoint(): PreviewPoint? {
    val state = previewMembers(scenario, lastSample, step).first { it.member == PreviewMember.B }
    val row = previewPresentation(state, seconds)
    return row.sample?.point?.takeIf { row.freshness == PreviewFreshness.CURRENT }
}

data class DemoCrossing(val place: String, val arrived: Boolean, val seconds: Long)

/** Only successive, current sample endpoints count. Animation frames are never inputs. */
fun demoCrossings(places: List<DemoPlace>, before: PreviewPlayback, after: PreviewPlayback): List<DemoCrossing> {
    if (!before.canMove || after != before.nextSample()) return emptyList()
    val start = before.currentPartnerPoint() ?: return emptyList()
    val end = after.currentPartnerPoint() ?: return emptyList()
    return places.mapNotNull { place ->
        val inside = place.contains(end)
        if (inside == place.contains(start)) null else DemoCrossing(place.name, inside, after.seconds)
    }
}
