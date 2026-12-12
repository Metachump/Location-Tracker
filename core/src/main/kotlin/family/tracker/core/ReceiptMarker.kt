package family.tracker.core

import java.util.UUID

/** One foreground publisher. Serialize with journal operations and clear on lifecycle exit. */
class ReceiptMarker {
    private val map = LabMap()
    private var report: QueuedSyntheticReport? = null

    /** Called only after the receiver confirms the exact payload. */
    fun confirm(box: SyntheticOutbox, confirmed: QueuedSyntheticReport, now: SyntheticCaptureClock?): Boolean {
        if (!confirmed.isFreshAt(now) || box.pendingFor(confirmed.id.session) != confirmed) return false
        if (!box.acknowledge(confirmed.id)) return false
        report = confirmed
        map.acknowledged(confirmed.slot, checkNotNull(confirmed.captureClock).elapsedMs)
        return true
    }

    /** Supply null when foreground authorization or the active session is lost. */
    fun markers(authorizedSession: UUID?, now: SyntheticCaptureClock?): List<GeoMarker> {
        val current = report ?: return emptyList()
        if (current.id.session != authorizedSession || now == null || !current.isFreshAt(now)) {
            clear()
            return emptyList()
        }
        return map.markers(now.elapsedMs)
    }

    fun clear() {
        report = null
        map.clear()
    }
}
