package family.tracker.core

fun labResourceChecks(test: (String, () -> Unit) -> Unit) {
    test("phase4.4 stationary peer uses fifteen second polling") { check(labPollIntervalMs("active", 100_000, null)==15_000L) }
    test("phase4.4 changed peer temporarily accelerates polling") { check(labPollIntervalMs("active", 40_000, 20_000)==5_000L) }
    test("phase4.4 peer acceleration expires") { check(labPollIntervalMs("active", 50_000, 20_000)==15_000L) }
    test("phase4.4 pending invitation uses thirty second polling") { check(labPollIntervalMs("pending", 0, null)==30_000L) }
    test("phase4.4 revoked or absent group does not poll") { check(labPollIntervalMs("revoked", 0, null)==null && labPollIntervalMs(null,0,null)==null) }
    test("phase4.4 due publication can wake before slow peer poll") { check(labNextTickDelayMs("active", 14_000, null,true,0,SyntheticCadence.DRIVING,0)==5_000L) }
    test("phase4.4 next wake cannot postpone session expiry") { check(labNextTickDelayMs("active", LAB_SESSION_LIMIT_MS-1000,null,false,null,SyntheticCadence.STILL,0)==1000L) }
    test("phase4.4 signed in without group only wakes for expiry") { check(labNextTickDelayMs(null,1000,null,false,null,SyntheticCadence.STILL,0)==LAB_SESSION_LIMIT_MS-1000) }
    test("phase4.4 session expiry boundary and rollback fail closed") { check(!labSessionExpired(LAB_SESSION_LIMIT_MS-1,0) && labSessionExpired(LAB_SESSION_LIMIT_MS,0) && labSessionExpired(0,1)) }
    test("phase4.4 read failure backoff is bounded") { check(listOf(0,1,2,3,99).map(::labReadBackoffMs)==listOf(0L,15_000L,30_000L,60_000L,60_000L)) }
    test("phase4.4 peer display expires independently of sample lease") { check(labPeerDisplayFresh(19_999,0) && !labPeerDisplayFresh(20_000,0) && !labPeerDisplayFresh(0,null) && !labPeerDisplayFresh(0,1)) }
}
