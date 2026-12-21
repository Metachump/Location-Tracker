package family.tracker.core

fun main() {
    val engine = TrackingEngine()
    var count = 0
    fun test(name:String, f:()->Unit) { f(); count++; println("PASS $name") }
    fun input(t:Long,a:Activity=Activity.UNKNOWN,fix:Fix?=null) = Input(t,true,a,fix)
    fun fix(t:Long,lat:Double=0.0,accuracy:Double=5.0,speed:Double?=null)=Fix(lat,0.0,accuracy,t,speed)
    fun start(a:Activity=Activity.DRIVING)=engine.step(State(),input(0,a,fix(0)))
    fun settled():State { val s=engine.step(State(),input(0,Activity.STILL,fix(0)));return engine.step(s.state,input(180,Activity.STILL,fix(180))).state }
    test("disabled by default; no location request or report") { val d=engine.step(State(),Input(0,false,Activity.DRIVING,fix(0))); check(d.report==null && !d.requestFreshFix && d.cadence.accuracy==Accuracy.NONE) }
    test("start requests fresh fix if unavailable") { val d=engine.step(State(),input(0)); check(d.requestFreshFix && d.report?.capturedFix==null && d.state.awaitingFix) }
    test("first fresh fix recorded immediately") { val d=start();check(d.report?.appendHistory==true && d.state.mode==Mode.DRIVING) }
    test("driving defaults 5s sample / 15s upload") { check(start().cadence==Cadence(5,15,Accuracy.HIGH)) }
    test("walking defaults 15s sample / 30s upload") { check(start(Activity.WALKING).cadence==Cadence(15,30,Accuracy.BALANCED)) }
    test("cycling active cadence") { check(start(Activity.CYCLING).state.mode==Mode.ACTIVE) }
    test("driving traffic stop does not downgrade immediately") { val d=engine.step(start().state,input(30,Activity.STILL)); check(d.state.mode==Mode.DRIVING) }
    test("180 seconds of STILL settles") { check(settled().mode==Mode.STATIONARY) }
    test("stationary upload every ten minutes") { val d=engine.step(settled(),input(181,Activity.STILL));check(d.cadence.uploadSec==600L && d.report==null) }
    test("known place reduces cadence") { val d=engine.step(settled(),input(181,Activity.STILL).copy(knownPlace=true));check(d.state.mode==Mode.KNOWN_PLACE && d.cadence.uploadSec==900L) }
    test("known place does not override movement") { val d=engine.step(settled(),input(181,Activity.WALKING).copy(knownPlace=true)); check(d.state.mode==Mode.WALKING) }
    test("movement resumes immediately") { val d=engine.step(settled(),input(181,Activity.DRIVING,fix(181)));check(d.report!=null && d.state.mode==Mode.DRIVING) }
    test("quiet requires configured window and dwell") { val d=engine.step(settled(),input(7200,Activity.STILL).copy(quietWindow=true));check(d.state.mode==Mode.QUIET && d.cadence.uploadSec==1800L) }
    test("extended still alone does not infer sleep") { val d=engine.step(settled(),input(7200,Activity.STILL));check(d.state.mode==Mode.STATIONARY) }
    test("geofence exit wakes tracking with fresh request") { val d=engine.step(settled(),input(181,Activity.STILL).copy(placeEvent=PlaceEvent.EXIT));check(d.state.mode==Mode.ACQUIRING && d.requestFreshFix) }
    test("five-minute live boost expires") { val d=engine.step(settled(),input(181,Activity.STILL).copy(requestLive=true));check(d.state.mode==Mode.LIVE && d.cadence.uploadSec==5L);check(engine.step(d.state,input(481,Activity.STILL)).state.mode==Mode.STATIONARY) }
    test("cancel live") { val d=engine.step(settled(),input(181,Activity.STILL).copy(requestLive=true));check(engine.step(d.state,input(182,Activity.STILL).copy(cancelLive=true)).state.mode==Mode.STATIONARY) }
    test("low battery moving rate floor") { val d=engine.step(State(),input(0,Activity.DRIVING).copy(batteryPercent=10));check(d.cadence.uploadSec==60L && d.cadence.accuracy==Accuracy.BALANCED) }
    test("charging restores normal moving rate") { check(engine.step(State(),input(0,Activity.DRIVING).copy(batteryPercent=10,charging=true)).cadence.uploadSec==15L) }
    test("pause clears local engine state and suppresses output") { val d=engine.step(start().state,Input(1,false,Activity.DRIVING,fix(1)));check(d.state.lastLocation==null && d.report==null && !d.requestFreshFix) }
    test("resume without old location") { val s=engine.step(start().state,Input(1,false)).state;val d=engine.step(s,input(2));check(d.report?.capturedFix==null && d.requestFreshFix) }
    test("stale coordinates not represented as fresh") { val d=engine.step(State(),input(100,Activity.DRIVING,fix(0)));check(d.report?.capturedFix==null && d.requestFreshFix) }
    test("future fix rejected") { check(engine.step(State(),input(1,Activity.DRIVING,fix(2))).report?.capturedFix==null) }
    test("inaccurate fix rejected") { check(engine.step(State(),input(0,Activity.DRIVING,fix(0,accuracy=101.0))).report?.capturedFix==null) }
    test("NaN coordinate rejected") { check(engine.step(State(),input(0,Activity.DRIVING,fix(0,lat=Double.NaN))).report?.capturedFix==null) }
    test("same coordinates do not duplicate history") { val d=engine.step(start().state,input(15,Activity.DRIVING,fix(15)));check(d.report!=null && !d.report.appendHistory) }
    test("meaningful movement writes history") { val d=engine.step(start().state,input(15,Activity.DRIVING,fix(15,0.001)));check(d.report?.appendHistory==true) }
    test("GPS jitter below accuracy does not write history") { val d=engine.step(start().state,input(15,Activity.DRIVING,fix(15,0.0004,accuracy=50.0)));check(d.report?.appendHistory==false) }
    test("repeat fix becomes heartbeat only") { val d=engine.step(start().state,input(15,Activity.DRIVING,fix(0)));check(d.report?.capturedFix==null && d.state.lastLocation?.capturedSec==0L) }
    test("awaiting fresh fix publishes on callback before next cadence") { val d=engine.step(State(),input(0,Activity.DRIVING));val e=engine.step(d.state,input(1,Activity.DRIVING,fix(1)));check(e.report?.capturedFix!=null && !e.state.awaitingFix) }
    test("no normal upload before cadence") { check(engine.step(start().state,input(5,Activity.DRIVING,fix(5,0.01))).report==null) }
    test("accurate speed overrides STILL") { check(engine.step(State(),input(0,Activity.STILL,fix(0,speed=10.0))).state.mode==Mode.DRIVING) }
    test("unknown does not establish inactivity") { val d=engine.step(start().state,input(1000));check(d.state.mode==Mode.DRIVING) }
    test("out-of-order event rejected") { check(runCatching{engine.step(start().state.copy(lastEventSec=2),input(1))}.isFailure) }
    test("responsive preset") { check(TrackingEngine(Config.responsive()).step(State(),input(0,Activity.DRIVING)).cadence.uploadSec==5L) }
    test("invalid settings rejected") { check(runCatching{Config(drivingSec=0)}.isFailure) }
    test("distance sanity") { check(distanceMeters(fix(0),fix(0,0.001)) in 110.0..112.0) }
    with(FamilyPage) {
        test("family tab order") {
            check(tabs == listOf(FamilyPage.MAP, FamilyPage.PLACES, FamilyPage.HISTORY, FamilyPage.SETTINGS))
        }
        test("busy tracking always takes precedence") {
            FamilyPage.entries.forEach { check(it.visible(true).isTracking && it.back(true) == null) }
        }
        test("idle pages restore without redirect") {
            FamilyPage.entries.forEach { check(FamilyPage.valueOf(it.name).visible(false) == it) }
        }
        test("places simulator returns to places") { check(FamilyPage.PLACES_SIMULATOR.back(false) == FamilyPage.PLACES) }
        test("settings tools return to settings") {
            check(FamilyPage.SIMULATOR.back(false) == FamilyPage.SETTINGS)
            check(FamilyPage.SETTINGS_TRACKING.back(false) == FamilyPage.SETTINGS)
        }
        test("map tracking returns to map and root delegates Back") {
            check(FamilyPage.MAP_TRACKING.back(false) == FamilyPage.MAP)
            check(FamilyPage.MAP.back(false) == null)
            tabs.drop(1).forEach { check(it.back(false) == FamilyPage.MAP) }
        }
    }
    IdentityPresentationChecks.run { name, check -> test(name) { check.run() } }
    ConnectedIdentityChecks.run { name, check -> test(name) { check.run() } }
    localTrialChecks(::test)
    localSessionChecks(::test)
    phase3Checks(::test)
    syntheticSyncChecks(::test)
    labResourceChecks(::test)
    labListenerChecks(::test)
    labReportScheduleChecks(::test)
    familyMapPreviewChecks(::test)
    geographicMapChecks(::test)
    reportFreshnessChecks(::test)
    labMapChecks(::test)
    syntheticOutboxChecks(::test)
    peerReceiptChecks(::test)
    geofenceChecks(::test)
    println("$count checks passed")
}
