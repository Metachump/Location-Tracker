package family.tracker.core
fun syntheticSyncChecks(test: (String, () -> Unit) -> Unit) {
    test("phase4 lab consent disabled until acknowledged") { val gate=SyntheticShareGate(); check(!gate.isEnabled()); val t=gate.beginEnable(); check(!gate.isEnabled());check(gate.confirmEnable(t)&&gate.isEnabled()) }
    test("phase4 lab late enable cannot override stop") { val gate=SyntheticShareGate();val t=gate.beginEnable();gate.stop();check(!gate.confirmEnable(t)&&!gate.isEnabled()) }
    test("phase4 lab old generation cannot enable new session") { val gate=SyntheticShareGate();val old=gate.beginEnable();val fresh=gate.beginEnable();check(!gate.confirmEnable(old));check(gate.confirmEnable(fresh));check(gate.stop()&&!gate.isEnabled()) }
    test("walking and driving both become due at five seconds") {
        check(syntheticReportDue(0, null, SyntheticCadence.STILL))
        for (mode in listOf(SyntheticCadence.WALKING, SyntheticCadence.DRIVING)) {
            check(!syntheticReportDue(10, 20, mode))
            check(!syntheticReportDue(4999, 0, mode))
            check(syntheticReportDue(5000, 0, mode))
        }
    }
    test("phase4 lab stationary reports less frequently than moving") { check(!syntheticReportDue(30000,0,SyntheticCadence.STILL));check(syntheticReportDue(30000,0,SyntheticCadence.WALKING));check(syntheticReportDue(60000,0,SyntheticCadence.STILL)) }
    test("phase4 lab only four synthetic samples and no motion while still") { check(nextSyntheticSlot(3,SyntheticCadence.DRIVING)==0);check(nextSyntheticSlot(2,SyntheticCadence.STILL)==2);check(runCatching{nextSyntheticSlot(4,SyntheticCadence.WALKING)}.isFailure) }
    test("recreated sender requires its own one-time approval") {
        val old = SyntheticShareGate().beginEnable()
        val restarted = SyntheticShareGate()
        check(!restarted.isEnabled())
        val fresh = restarted.beginEnable()
        check(!restarted.confirmEnable(old) && !restarted.isEnabled())
        check(restarted.confirmEnable(fresh))
        check(!restarted.confirmEnable(fresh))
        check(restarted.stop() && !restarted.isEnabled())
    }

    test("connectivity: interruption invalidates pending approval and recovery stays off") {
        val gate = SyntheticShareGate()
        val pending = gate.beginEnable()
        gate.stop()
        check(!gate.confirmEnable(pending) && !gate.isEnabled())
        val fresh = gate.beginEnable()
        check(!gate.confirmEnable(pending) && !gate.isEnabled())
        check(gate.confirmEnable(fresh))
        gate.stop()
        check(!gate.confirmEnable(fresh) && !gate.isEnabled())
    }
}
