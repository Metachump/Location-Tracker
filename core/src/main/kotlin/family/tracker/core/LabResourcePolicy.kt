package family.tracker.core

/** Development-only scheduler. Intervals are targets, not real-time guarantees. */
const val LAB_SESSION_LIMIT_MS = 55L * 60 * 1000
const val LAB_PUBLICATION_FLOOR_MS = 5_000L
const val LAB_PEER_DISPLAY_MS = 20_000L

fun labSessionExpired(now: Long, authenticatedAt: Long): Boolean =
    now < authenticatedAt || now - authenticatedAt >= LAB_SESSION_LIMIT_MS

fun labPollIntervalMs(groupStatus: String?, now: Long, lastPeerChange: Long?): Long? = when (groupStatus) {
    "pending" -> 30_000L
    "active" -> if (lastPeerChange != null && now >= lastPeerChange && now - lastPeerChange < 30_000L) 5_000L else 15_000L
    else -> null
}

fun labNextTickDelayMs(groupStatus: String?, now: Long, lastPeerChange: Long?, sharing: Boolean,
                       lastSend: Long?, cadence: SyntheticCadence, authenticatedAt: Long): Long {
    val expiry = if (labSessionExpired(now, authenticatedAt)) 0L else LAB_SESSION_LIMIT_MS - (now - authenticatedAt)
    val poll = labPollIntervalMs(groupStatus, now, lastPeerChange) ?: Long.MAX_VALUE
    val report = if (sharing && groupStatus == "active") {
        if (lastSend == null) LAB_PUBLICATION_FLOOR_MS
        else (cadence.seconds * 1000 - (now - lastSend).coerceAtLeast(0)).coerceAtLeast(LAB_PUBLICATION_FLOOR_MS)
    } else Long.MAX_VALUE
    return minOf(expiry, poll, report)
}

fun labPeerDisplayFresh(now: Long, checkedAt: Long?): Boolean =
    checkedAt != null && now >= checkedAt && now - checkedAt < LAB_PEER_DISPLAY_MS

/** Backoff only affects read attempts; a failed publication is never replayed. */
fun labReadBackoffMs(failures: Int): Long = when {
    failures <= 0 -> 0L
    failures == 1 -> 15_000L
    failures == 2 -> 30_000L
    else -> 60_000L
}
