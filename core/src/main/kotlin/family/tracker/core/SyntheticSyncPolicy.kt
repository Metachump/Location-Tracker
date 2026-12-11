package family.tracker.core

/** Test-only consent generation. A late enable response cannot undo a local stop. */
class SyntheticShareGate {
    private var generation=0L
    private var enabled=false
    @Synchronized fun beginEnable(): Long { enabled=false; return ++generation }
    @Synchronized fun confirmEnable(ticket: Long): Boolean {
        if(ticket!=generation) return false
        enabled=true; return true
    }
    @Synchronized fun stop(): Boolean { val before=enabled; enabled=false; generation++; return before }
    @Synchronized fun isEnabled() = enabled
}

enum class SyntheticCadence(val seconds: Long) { STILL(60), WALKING(30), DRIVING(15) }
fun syntheticReportDue(nowMs: Long, lastMs: Long?, mode: SyntheticCadence): Boolean =
    lastMs == null || (nowMs >= lastMs && nowMs-lastMs >= mode.seconds*1000)
fun nextSyntheticSlot(current: Int, mode: SyntheticCadence): Int {
    require(current in 0..3)
    return if(mode==SyntheticCadence.STILL) current else (current+1)%4
}
