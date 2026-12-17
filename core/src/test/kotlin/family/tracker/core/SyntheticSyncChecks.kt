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

    test("replacement: only freshly reauthenticated compare-and-set can rotate a device") {
        val old = VerifiedLabDevice("account", "phone-a", 1)
        val policy = DeviceReplacementPolicy(old)
        check(policy.replace(old, "phone-b", false) == null)
        check(policy.replace(old.copy(account = "other"), "phone-b", true) == null)
        check(policy.replace(old, old.device, true) == null)
        check(policy.isCurrent(old))
        val fresh = checkNotNull(policy.replace(old, "phone-b", true))
        check(fresh.generation == 2L && fresh.account == old.account)
        check(!policy.isCurrent(old) && policy.isCurrent(fresh))
        check(policy.replace(old, "phone-c", true) == null)
        check(!policy.stop(old))
    }
    test("replacement: old approval and queued publication cannot cross a device generation") {
        val old = VerifiedLabDevice("account", "phone-a", 1)
        val policy = DeviceReplacementPolicy(old)
        val approved = checkNotNull(policy.begin(old, "pair"))
        check(policy.confirm(approved) && policy.permitsPublish(old, "pair", approved))
        val pending = checkNotNull(policy.begin(old, "pair"))
        val fresh = checkNotNull(policy.replace(old, "phone-b", true))
        check(!policy.confirm(pending))
        check(policy.begin(old, "pair") == null)
        check(!policy.permitsPublish(old, "pair", approved))
        check(!policy.permitsPublish(fresh, "pair", approved))
        val newApproval = checkNotNull(policy.begin(fresh, "pair"))
        check(!policy.permitsPublish(fresh, "pair", newApproval))
        check(policy.confirm(newApproval))
        check(policy.permitsPublish(fresh, "pair", newApproval))
        check(!policy.permitsPublish(fresh, "other-pair", newApproval))
        check(!policy.confirm(pending) && !policy.confirm(newApproval))
        check(policy.stop(fresh) && !policy.permitsPublish(fresh, "pair", newApproval))
    }
    test("replacement: competing replacement requests consume one generation only") {
        val old = VerifiedLabDevice("account", "phone-a", 1)
        val policy = DeviceReplacementPolicy(old)
        val pool = java.util.concurrent.Executors.newFixedThreadPool(2)
        try {
            val start = java.util.concurrent.CountDownLatch(1)
            val candidates = listOf("phone-b", "phone-c").map { candidate ->
                pool.submit<VerifiedLabDevice?> {
                    start.await()
                    policy.replace(old, candidate, true)
                }
            }
            start.countDown()
            val winner = candidates.mapNotNull { it.get() }.single()
            check(winner.generation == 2L && policy.isCurrent(winner))
            check(!policy.isCurrent(old))
        } finally { pool.shutdownNow() }
    }
    test("replacement: restored identity and consent from an older epoch fail closed") {
        val first = VerifiedLabDevice("account", "phone-a", 1)
        val policy = DeviceReplacementPolicy(first)
        val old = checkNotNull(policy.begin(first, "pair"))
        check(policy.confirm(old))
        val second = checkNotNull(policy.replace(first, "phone-b", true))
        val third = checkNotNull(policy.replace(second, "phone-a", true))
        check(third.device == first.device && third.generation == 3L)
        check(!policy.isCurrent(first) && policy.begin(first, "pair") == null)
        check(!policy.permitsPublish(third, "pair", old))
        val restored = DeviceReplacementPolicy(third)
        check(!restored.confirm(old) && !restored.permitsPublish(third, "pair", old))
    }
}
