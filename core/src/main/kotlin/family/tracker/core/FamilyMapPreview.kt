package family.tracker.core

import kotlin.math.hypot

/** Phase 5.1: fictional map-grid positions, not GPS coordinates. No I/O or persistence. */
data class PreviewPoint(val x: Double, val y: Double) {
    init { require(x.isFinite() && y.isFinite() && x in 0.0..1.0 && y in 0.0..1.0) }
}
enum class PreviewMember { A, B }
enum class PreviewMotion { STATIONARY, WALKING, DRIVING }
enum class PreviewAccess { SHARING, PAUSED, REVOKED, OFFLINE }
enum class PreviewFreshness { CURRENT, STALE, EXPIRED, PAUSED, REVOKED, OFFLINE, UNAVAILABLE }
data class PreviewSample(val point: PreviewPoint, val capturedSec: Long, val battery: Int,
    val motion: PreviewMotion, val accuracyGrid: Double) {
    init { require(capturedSec >= 0 && battery in 0..100 && accuracyGrid.isFinite() && accuracyGrid in 0.0..0.25) }
}
data class PreviewMemberState(val member: PreviewMember, val access: PreviewAccess, val sample: PreviewSample?)
data class PreviewPresentation(val member: PreviewMember, val freshness: PreviewFreshness,
    val sample: PreviewSample? = null, val ageSec: Long? = null)

/** Preview follows the lab's 120s display lease; not a production authorization mechanism. */
fun previewPresentation(state: PreviewMemberState, nowSec: Long): PreviewPresentation {
    val blocked = when(state.access) {
        PreviewAccess.PAUSED -> PreviewFreshness.PAUSED
        PreviewAccess.REVOKED -> PreviewFreshness.REVOKED
        PreviewAccess.OFFLINE -> PreviewFreshness.OFFLINE
        PreviewAccess.SHARING -> null
    }
    if (blocked != null) return PreviewPresentation(state.member, blocked)
    val sample = state.sample ?: return PreviewPresentation(state.member, PreviewFreshness.UNAVAILABLE)
    if (nowSec < sample.capturedSec) return PreviewPresentation(state.member, PreviewFreshness.UNAVAILABLE)
    val age = nowSec - sample.capturedSec
    if (age >= 120) return PreviewPresentation(state.member, PreviewFreshness.EXPIRED)
    val staleAt = if (sample.motion == PreviewMotion.STATIONARY) 90 else 45
    return PreviewPresentation(state.member, if(age >= staleAt) PreviewFreshness.STALE else PreviewFreshness.CURRENT, sample, age)
}

enum class PreviewScenario { BOTH_CURRENT, PARTNER_STALE, PARTNER_PAUSED, PARTNER_OFFLINE, PAIRING_REVOKED, PARTNER_WALKING }
/** All values are fictional and deterministically generated in memory. */
internal val fictionalRoute = listOf(PreviewPoint(.73,.48), PreviewPoint(.73,.76), PreviewPoint(.48,.76), PreviewPoint(.48,.48))

fun previewMembers(scenario: PreviewScenario, lastRouteSec: Long, routeStep: Int): List<PreviewMemberState> {
    require(lastRouteSec >= 0 && routeStep >= 0)
    val points = fictionalRoute
    val a = PreviewMemberState(PreviewMember.A, PreviewAccess.SHARING,
        PreviewSample(PreviewPoint(.22,.22), 0, 86, PreviewMotion.STATIONARY, .065))
    val access = when(scenario) {
        PreviewScenario.PARTNER_PAUSED -> PreviewAccess.PAUSED
        PreviewScenario.PARTNER_OFFLINE -> PreviewAccess.OFFLINE
        PreviewScenario.PAIRING_REVOKED -> PreviewAccess.REVOKED
        else -> PreviewAccess.SHARING
    }
    val b = PreviewMemberState(PreviewMember.B, access,
        PreviewSample(points[routeStep % points.size], if(scenario == PreviewScenario.PARTNER_STALE) 0 else lastRouteSec,
            64, if(scenario == PreviewScenario.PARTNER_WALKING) PreviewMotion.WALKING else PreviewMotion.DRIVING, .035))
    // Revocation hides both members in this fictional group. No hidden sample is kept by the presentation layer.
    return listOf(if(scenario == PreviewScenario.PAIRING_REVOKED) a.copy(access=PreviewAccess.REVOKED, sample=null) else a,
        if(access == PreviewAccess.SHARING) b else b.copy(sample=null))
}

data class PreviewViewport(val centerX: Double = .5, val centerY: Double = .5, val span: Double = 1.0) {
    init { require(span.isFinite() && span in .25..1.0 && centerX.isFinite() && centerY.isFinite() && centerX in span/2..1-span/2 && centerY in span/2..1-span/2) }
    fun project(point: PreviewPoint): Pair<Double,Double> = (point.x-centerX)/span+.5 to (point.y-centerY)/span+.5
    fun zoom(factor: Double): PreviewViewport {
        require(factor.isFinite() && factor > 0)
        return centered(centerX, centerY, (span*factor).coerceIn(.25,1.0))
    }
    companion object {
        fun centered(x: Double, y: Double, span: Double): PreviewViewport {
            require(x.isFinite() && y.isFinite() && span.isFinite() && span in .25..1.0)
            return PreviewViewport(x.coerceIn(span/2,1-span/2), y.coerceIn(span/2,1-span/2), span)
        }
        fun fit(members: List<PreviewPresentation>): PreviewViewport {
            val samples = members.mapNotNull { it.sample }
            if(samples.isEmpty()) return PreviewViewport()
            val left = samples.minOf { it.point.x-it.accuracyGrid }; val right = samples.maxOf { it.point.x+it.accuracyGrid }
            val top = samples.minOf { it.point.y-it.accuracyGrid }; val bottom = samples.maxOf { it.point.y+it.accuracyGrid }
            return centered((left+right)/2,(top+bottom)/2,(maxOf(right-left,bottom-top)+.16).coerceIn(.25,1.0))
        }
    }
}
fun previewHitTest(members: List<PreviewPresentation>, viewport: PreviewViewport, x: Double, y: Double,
                   radius: Double): PreviewMember? {
    if(!x.isFinite() || !y.isFinite() || x !in 0.0..1.0 || y !in 0.0..1.0 || !radius.isFinite() || radius <= 0) return null
    return members.mapNotNull { member -> member.sample?.let {
        val (px,py) = viewport.project(it.point)
        if(px !in 0.0..1.0 || py !in 0.0..1.0) null else member.member to hypot(px-x,py-y)
    }}.filter { it.second <= radius }.minByOrNull { it.second }?.first
}

/** A stale sample may be inspected, but only a current sample can be followed. */
data class PreviewFocus(val member: PreviewMember? = null, val following: Boolean = false) {
    fun resolve(rows: List<PreviewPresentation>): PreviewFocus {
        val row = rows.singleOrNull { it.member == member } ?: return PreviewFocus()
        if (row.sample == null) return PreviewFocus()
        return when (row.freshness) {
            PreviewFreshness.CURRENT -> this
            PreviewFreshness.STALE -> PreviewFocus(member)
            else -> PreviewFocus()
        }
    }

    fun select(target: PreviewMember, rows: List<PreviewPresentation>) =
        PreviewFocus(target, following && target == member).resolve(rows)
}
