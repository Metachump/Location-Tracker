package family.tracker.core
fun syntheticSyncChecks(test: (String, () -> Unit) -> Unit) {
    test("phase4 lab consent disabled until acknowledged") { val gate=SyntheticShareGate(); check(!gate.isEnabled()); val t=gate.beginEnable(); check(!gate.isEnabled());check(gate.confirmEnable(t)&&gate.isEnabled()) }
    test("phase4 lab late enable cannot override stop") { val gate=SyntheticShareGate();val t=gate.beginEnable();gate.stop();check(!gate.confirmEnable(t)&&!gate.isEnabled()) }
    test("phase4 lab old generation cannot enable new session") { val gate=SyntheticShareGate();val old=gate.beginEnable();val fresh=gate.beginEnable();check(!gate.confirmEnable(old));check(gate.confirmEnable(fresh));check(gate.stop()&&!gate.isEnabled()) }
    test("phase4 lab initial sample due and monotonic cadence enforced") { check(syntheticReportDue(0,null,SyntheticCadence.STILL));check(!syntheticReportDue(10,20,SyntheticCadence.DRIVING));check(!syntheticReportDue(14999,0,SyntheticCadence.DRIVING));check(syntheticReportDue(15000,0,SyntheticCadence.DRIVING)) }
    test("phase4 lab stationary reports less frequently than moving") { check(!syntheticReportDue(30000,0,SyntheticCadence.STILL));check(syntheticReportDue(30000,0,SyntheticCadence.WALKING));check(syntheticReportDue(60000,0,SyntheticCadence.STILL)) }
    test("phase4 lab only four synthetic samples and no motion while still") { check(nextSyntheticSlot(3,SyntheticCadence.DRIVING)==0);check(nextSyntheticSlot(2,SyntheticCadence.STILL)==2);check(runCatching{nextSyntheticSlot(4,SyntheticCadence.WALKING)}.isFailure) }
}
