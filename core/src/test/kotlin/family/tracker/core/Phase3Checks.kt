package family.tracker.core

fun phase3Checks(test: (String, () -> Unit) -> Unit) {
    fun session(c: Config = Config()) = LocalSession(c, 100_000, enhanced = true)
    fun fix(ms: Long, speed: Double?, speedAccuracy: Double? = 0.3, accuracy: Double = 5.0) =
        Fix(0.0, 0.0, accuracy, ms / 1000, speed, speedAccuracy)
    fun sample(s: LocalSession, ms: Long, speed: Double?, uncertainty: Double? = 0.3, accuracy: Double = 5.0) =
        s.step(ms, 80, false, fix(ms, speed, uncertainty, accuracy), ms)!!
    fun motion(s: LocalSession, ms: Long, a: Activity, confidence: Int = 100, transition: Boolean = true): Decision {
        check(s.activityEvent(a, ms, ms, confidence, transition)); return s.step(ms, 80, false)!!
    }
    test("phase3 presets preserve baseline and add saver") {
        check(TrackingOptions().config == Config()); check(TrackingOptions.responsive().config == Config.responsive())
        check(TrackingOptions.saver().config.drivingSec == 30L)
        check(TrackingOptions.saver().config.stationarySec == 900L)
    }
    test("phase3 settings reject invalid or incompatible intervals") {
        check(runCatching { TrackingOptions(Config(drivingSec = 1)) }.isFailure)
        check(runCatching { TrackingOptions(Config(stationarySec = 900, quietSec = 600)) }.isFailure)
        check(runCatching { TrackingOptions(Config(lowBatteryPercent = 90)) }.isFailure)
        check(runCatching { TrackingOptions(quietStartHour = 7, quietEndHour = 7) }.isFailure)
    }
    test("phase3 quiet window across midnight and exact endpoints") {
        val o = TrackingOptions(quietEnabled = true)
        check(o.inQuietWindow(23) && o.inQuietWindow(0) && o.inQuietWindow(6) && !o.inQuietWindow(7) && !o.inQuietWindow(22))
    }
    test("phase3 quiet window same day and disabled") {
        val o = TrackingOptions(quietEnabled = true, quietStartHour = 10, quietEndHour = 12)
        check(o.inQuietWindow(10) && !o.inQuietWindow(12) && !o.inQuietWindow(0))
        check(!o.copy(quietEnabled = false).inQuietWindow(11))
    }
    test("phase3 low confidence periodic evidence cannot trigger movement") {
        val s = session(); check(motion(s,100_000,Activity.DRIVING,60,false).state.mode == Mode.ACQUIRING)
        check(motion(s,101_000,Activity.DRIVING,80,false).state.mode == Mode.DRIVING)
    }
    test("phase3 confident transition escalates immediately") {
        val s = session(); check(motion(s,100_000,Activity.WALKING).state.mode == Mode.WALKING)
    }
    test("phase3 stale stationary evidence re-enters acquisition") {
        val s = session(); motion(s,100_000,Activity.STILL)
        motion(s,220_000,Activity.STILL,90,false)
        check(s.step(280_000,80,false)!!.state.mode == Mode.STATIONARY)
        check(s.step(401_000,80,false)!!.state.mode == Mode.ACQUIRING)
    }
    test("phase3 stale driving evidence re-enters acquisition") {
        val s = session(); motion(s,100_000,Activity.DRIVING)
        check(s.step(281_000,80,false)!!.state.mode == Mode.ACQUIRING)
    }
    test("phase3 single GPS spike cannot trigger driving") {
        val s = session(); motion(s,100_000,Activity.STILL)
        check(sample(s,101_000,20.0).state.mode != Mode.DRIVING)
    }
    test("phase3 two recent accurate speeds override STILL") {
        val s = session(); motion(s,100_000,Activity.STILL); sample(s,101_000,20.0)
        check(sample(s,106_000,20.0).state.mode == Mode.DRIVING)
        check(s.explanation.contains("GPS"))
        check(motion(s,107_000,Activity.STILL,90,false).state.mode == Mode.DRIVING)
    }
    test("phase3 GPS without speed uncertainty or positional accuracy cannot override") {
        val s = session(); sample(s,100_000,20.0,null); sample(s,105_000,20.0,null)
        sample(s,110_000,20.0,0.3,60.0)
        check(sample(s,115_000,20.0,0.3,60.0).state.mode == Mode.ACQUIRING)
    }
    test("phase3 two speed observations too far apart cannot confirm") {
        val s = session(); sample(s,100_000,20.0)
        check(sample(s,131_000,20.0).state.mode == Mode.ACQUIRING)
    }
    test("phase3 GPS driving speed does not override credible cycling") {
        val s = session(); motion(s,100_000,Activity.CYCLING); sample(s,101_000,20.0)
        check(sample(s,106_000,20.0).state.mode == Mode.ACTIVE)
    }
    test("phase3 low speed cannot downgrade a vehicle at a traffic light") {
        val s = session(); motion(s,100_000,Activity.DRIVING); motion(s,101_000,Activity.STILL)
        check(sample(s,102_000,0.0).state.mode == Mode.DRIVING)
        check(s.step(200_000,80,false)!!.state.mode == Mode.DRIVING)
    }
    test("phase3 quiet cadence requires sustained still and exits with motion") {
        val s = session(); motion(s,100_000,Activity.STILL)
        for (t in 160_000L..7_300_000L step 60_000) motion(s,t,Activity.STILL,90,false)
        check(s.step(7_300_000,80,false,quietWindow=true)!!.state.mode == Mode.QUIET)
        check(motion(s,7_301_000,Activity.WALKING).state.mode == Mode.WALKING)
    }
    test("phase3 locally requested boost expires and low battery cancels") {
        val s = session(); motion(s,100_000,Activity.STILL)
        check(s.step(101_000,80,false,requestLive=true)!!.state.mode == Mode.LIVE)
        check(s.step(102_000,10,false)!!.state.mode != Mode.LIVE)
        check(s.step(103_000,10,false,requestLive=true)!!.state.mode != Mode.LIVE)
        check(s.step(104_000,10,true,requestLive=true)!!.state.mode == Mode.LIVE)
        check(s.step(404_000,80,false)!!.state.mode != Mode.LIVE)
    }
    test("phase3 custom driving cadence and threshold") {
        val s = session(Config(drivingSec=20,lowBatteryPercent=25)); motion(s,100_000,Activity.DRIVING)
        check(s.step(101_000,30,false)!!.cadence.uploadSec == 20L)
        check(s.step(102_000,25,false)!!.cadence.uploadSec == 60L)
    }
    test("phase3 diagnostics bounded, projected writes delayed and cleared on stop") {
        val s = session(); motion(s,100_000,Activity.STILL)
        repeat(20) { i -> motion(s,101_000L+i*1000,if(i%2==0) Activity.WALKING else Activity.DRIVING) }
        check(s.recentTransitions().size == 12 && s.projectedWrites(120_000) == null)
        check(s.projectedWrites(400_000)!! > 0)
        s.stop(); check(s.recentTransitions().isEmpty() && s.projectedWrites(400_000) == null && s.effectiveActivity == Activity.UNKNOWN)
    }
    test("phase3 journey: still, walk, drive, traffic, arrival, still, walk") {
        val s = session(); motion(s,100_000,Activity.STILL)
        motion(s,220_000,Activity.STILL,90,false)
        check(s.step(280_000,80,false)!!.state.mode == Mode.STATIONARY)
        check(motion(s,281_000,Activity.WALKING).cadence.uploadSec == 30L)
        check(motion(s,300_000,Activity.DRIVING).cadence.uploadSec == 15L)
        motion(s,310_000,Activity.STILL); check(s.step(340_000,80,false)!!.state.mode == Mode.DRIVING)
        motion(s,350_000,Activity.DRIVING)
        motion(s,400_000,Activity.STILL); motion(s,520_000,Activity.STILL,90,false)
        check(s.step(580_000,80,false)!!.cadence.uploadSec == 600L)
        check(motion(s,581_000,Activity.WALKING).cadence.uploadSec == 30L)
    }
    test("phase3 explicit cancel ends boost; stopping prevents subsequent boost") {
        val s = session(); motion(s,100_000,Activity.WALKING)
        check(s.step(101_000,80,false,requestLive=true)!!.state.mode == Mode.LIVE)
        check(s.step(102_000,80,false,cancelLive=true)!!.state.mode == Mode.WALKING)
        s.stop(); check(s.step(103_000,80,false,requestLive=true) == null)
    }
    test("phase3 quiet exit without movement resumes ordinary stationary cadence") {
        val s = session(); motion(s,100_000,Activity.STILL)
        for (t in 160_000L..7_300_000L step 60_000) motion(s,t,Activity.STILL,90,false)
        check(s.step(7_300_000,80,false,quietWindow=true)!!.state.mode == Mode.QUIET)
        check(s.step(7_301_000,80,false,quietWindow=false)!!.state.mode == Mode.STATIONARY)
    }

}
