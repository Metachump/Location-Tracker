package family.tracker.core

const val LAB_LISTENER_RETRY_MS = 30_000L
const val LAB_LISTENER_SESSION_MS = 4L * 60 * 60 * 1000
const val LAB_LISTENER_START_LIMIT = 256L
fun labCanStartListener(starts: Long): Boolean = starts in 0 until LAB_LISTENER_START_LIMIT
const val LAB_SAMPLE_LEASE_MS = 120_000L

/** Convert a server timestamp to a conservative local display deadline. No cached/pending snapshots. */
fun labSampleRemainingMs(wallNow: Long, serverTime: Long?, cached: Boolean, pending: Boolean): Long {
    if (cached || pending || serverTime == null || serverTime < 0 || wallNow < serverTime) return 0
    return (LAB_SAMPLE_LEASE_MS - (wallNow-serverTime)).coerceAtLeast(0)
}
fun labListenerExpired(now: Long, started: Long): Boolean = now < started || now-started >= LAB_LISTENER_SESSION_MS
fun labListenerTickDelay(now: Long, started: Long, nextRetry: Long, sharing: Boolean,
                         lastSend: Long?, cadence: SyntheticCadence, schedule: LabReportSchedule? = null): Long {
    val expiry = if(labListenerExpired(now,started)) 0L else LAB_LISTENER_SESSION_MS-(now-started)
    val retry = if(nextRetry==Long.MAX_VALUE) Long.MAX_VALUE else (nextRetry-now).coerceAtLeast(0)
    val send = if(!sharing) Long.MAX_VALUE else if (schedule != null) schedule.delayMs(now, cadence.seconds.toLong())
        else if(lastSend==null) LAB_PUBLICATION_FLOOR_MS
        else (cadence.seconds*1000-(now-lastSend).coerceAtLeast(0)).coerceAtLeast(0)
    return minOf(expiry,retry,send)
}
