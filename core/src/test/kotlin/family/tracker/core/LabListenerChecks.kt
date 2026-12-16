package family.tracker.core

fun labListenerChecks(test: (String, () -> Unit) -> Unit) {
    test("listener rejects cache and pending writes") { check(labSampleRemainingMs(1000,500,true,false)==0L); check(labSampleRemainingMs(1000,500,false,true)==0L) }
    test("listener rejects missing and future timestamps") { check(labSampleRemainingMs(1000,null,false,false)==0L); check(labSampleRemainingMs(1000,1001,false,false)==0L) }
    test("listener limits display to remaining lease") { check(labSampleRemainingMs(100000,50000,false,false)==70000L) }
    test("listener expires sample exactly at lease end") { check(labSampleRemainingMs(120001,1,false,false)==0L) }
    test("listener session cap and monotonic clock reversal") { check(labListenerExpired(LAB_LISTENER_SESSION_MS,0)); check(labListenerExpired(0,1)); check(!labListenerExpired(1000,0)) }
    test("listener idle requires no recurring peer reads") { check(labListenerTickDelay(1000,0,Long.MAX_VALUE,false,null,SyntheticCadence.STILL)==LAB_LISTENER_SESSION_MS-1000) }
    test("listener retry takes precedence over idle session expiry") { check(labListenerTickDelay(1000,0,31000,false,null,SyntheticCadence.STILL)==30000L) }
    test("listener publication cadence independent of subscription") { check(labListenerTickDelay(1000,0,Long.MAX_VALUE,true,0,SyntheticCadence.DRIVING)==4000L) }
    test("listener due report is not postponed by peer callbacks") { check(labListenerTickDelay(16000,0,Long.MAX_VALUE,true,0,SyntheticCadence.DRIVING)==0L) }
    test("listener start budget rejects exhausted or invalid counts") { check(labCanStartListener(255)); check(!labCanStartListener(256)); check(!labCanStartListener(-1)) }
    test("listener new enable respects scheduling floor") { check(labListenerTickDelay(1000,0,Long.MAX_VALUE,true,null,SyntheticCadence.DRIVING)==5000L) }
    test("adaptive listener honors retry and disconnected state") {
        val plan = LabReportSchedule(0).acknowledged(5000, SyntheticCadence.STILL).acknowledged(65000, SyntheticCadence.STILL)
        fun delay(sharing: Boolean, retry: Long, mode: SyntheticCadence) =
            labListenerTickDelay(66000, 0, retry, sharing, 65000, mode, plan)
        check(delay(true, Long.MAX_VALUE, SyntheticCadence.STILL) == 74000L)
        check(delay(true, Long.MAX_VALUE, SyntheticCadence.WALKING) == 4000L)
        check(delay(true, 68000, SyntheticCadence.STILL) == 2000L)
        check(delay(false, Long.MAX_VALUE, SyntheticCadence.DRIVING) == LAB_LISTENER_SESSION_MS - 66000)
    }
}
