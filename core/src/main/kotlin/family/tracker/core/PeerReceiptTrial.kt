package family.tracker.core

import java.util.UUID

/** One foreground viewer and pairing. The publisher must sample after receiving the challenge. */
class PeerReceiptTrial {
    data class Response(val challenge: UUID, val report: SyntheticReportId, val slot: Int)

    private var challenge: UUID? = null
    private var started = 0L
    private var last = 0L
    private var accepted: Response? = null

    /** Call before sending a request, with elapsed time on the viewer only. */
    fun begin(now: Long): UUID {
        clear()
        require(now >= 0)
        started = now
        last = now
        return UUID.randomUUID().also { challenge = it }
    }

    fun clear() {
        accepted = null
        challenge = null
    }

    fun receive(response: Response, now: Long, authorized: Boolean, cached: Boolean, pending: Boolean) {
        if (!authorized || cached || pending || response.slot !in fictionalRoute.indices ||
            response.report.sequence <= 0 || response.challenge != challenge ||
            (accepted != null && accepted != response) || !valid(now)) {
            clear()
            return
        }
        accepted = response
    }

    private fun valid(now: Long): Boolean {
        if (challenge == null || now < last || now - started >= LAB_SAMPLE_LEASE_MS) return false
        last = now
        return true
    }

    fun markers(now: Long, authorized: Boolean): List<GeoMarker> {
        if (!authorized || !valid(now)) {
            clear()
            return emptyList()
        }
        val response = accepted ?: return emptyList()
        return listOf(GeoMarker(PreviewMember.B, fictionalRoute[response.slot].fictionalGeoPoint(),
            0.0, now - started >= 90_000))
    }
}
