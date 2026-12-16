package family.tracker.core

/** Test-only consent generation. A late enable response cannot undo a local stop. */
class SyntheticShareGate {
    class Ticket internal constructor()
    private var pending: Ticket? = null
    private var enabled = false
    @Synchronized fun beginEnable(): Ticket {
        enabled = false
        return Ticket().also { pending = it }
    }
    @Synchronized fun confirmEnable(ticket: Ticket): Boolean {
        if (ticket !== pending) return false
        pending = null
        enabled = true
        return true
    }
    @Synchronized fun stop(): Boolean {
        val before = enabled
        pending = null
        enabled = false
        return before
    }
    @Synchronized fun isEnabled() = enabled
}

enum class SyntheticCadence(val seconds: Long) { STILL(60), WALKING(5), DRIVING(5) }
fun syntheticReportDue(nowMs: Long, lastMs: Long?, mode: SyntheticCadence): Boolean =
    lastMs == null || (nowMs >= lastMs && nowMs-lastMs >= mode.seconds*1000)
fun nextSyntheticSlot(current: Int, mode: SyntheticCadence): Int {
    require(current in 0..3)
    return if(mode==SyntheticCadence.STILL) current else (current+1)%4
}
