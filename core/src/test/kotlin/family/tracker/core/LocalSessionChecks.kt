package family.tracker.core

fun localSessionChecks(test: (String, () -> Unit) -> Unit) {
    fun session() = LocalSession(Config(), 100_000)
    fun fix(ms: Long, accuracy: Double = 5.0, speed: Double? = null) = Fix(0.0, 0.0, accuracy, ms / 1000, speed)
    test("adapter starts acquiring without fabricated position") {
        val s = session(); val d = s.step(100_000, 80, false)!!
        check(d.state.mode == Mode.ACQUIRING && d.requestFreshFix && s.latestFix == null)
    }
    test("adapter rejects pre-consent activity and fix") {
        val s = session(); check(!s.activityEvent(Activity.DRIVING, 99_999, 100_000))
        s.step(100_000, 80, false, fix(99_999), 99_999); check(s.latestFix == null && s.rejectedSamples == 1L)
    }
    test("adapter rejects future, stale and duplicate activity events") {
        val s = session(); check(!s.activityEvent(Activity.STILL, 101_000, 100_000))
        check(!s.activityEvent(Activity.STILL, 100_000, 221_000))
        check(s.activityEvent(Activity.DRIVING, 221_000, 221_000))
        check(!s.activityEvent(Activity.STILL, 221_000, 221_001))
        check(!s.activityEvent(Activity.STILL, 220_000, 221_001)); check(s.activity == Activity.DRIVING)
    }
    test("adapter settles stationary and escalates on movement") {
        val s = session(); s.activityEvent(Activity.STILL, 100_000, 100_000)
        s.step(100_000, 80, false); check(s.step(280_000, 80, false)!!.cadence.sampleSec == 600L)
        s.activityEvent(Activity.WALKING, 281_000, 281_000)
        val d = s.step(281_000, 80, false)!!; check(d.state.mode == Mode.WALKING && d.requestFreshFix && d.cadence.sampleSec == 15L)
    }
    test("adapter retains driving through short stop") {
        val s = session(); s.activityEvent(Activity.DRIVING, 100_000, 100_000); s.step(100_000, 80, false)
        s.activityEvent(Activity.STILL, 110_000, 110_000); check(s.step(110_000, 80, false)!!.state.mode == Mode.DRIVING)
        check(s.step(289_000, 80, false)!!.state.mode == Mode.DRIVING)
    }
    test("adapter preserves low battery and charging policy") {
        val s = session(); s.activityEvent(Activity.DRIVING, 100_000, 100_000)
        check(s.step(100_000, 15, false)!!.cadence.sampleSec == 60L)
        check(s.step(101_000, 15, true)!!.cadence.sampleSec == 5L)
    }
    test("adapter rejects stale, future and inaccurate fixes") {
        val s = session(); s.step(200_000, 80, false, fix(100_000), 100_000)
        s.step(200_000, 80, false, fix(200_001), 200_001)
        s.step(200_000, 80, false, fix(200_000, 101.0), 200_000)
        check(s.rejectedSamples == 3L && s.latestFix == null)
    }
    test("adapter accepts fresh fix and rejects duplicate capture") {
        val s = session(); s.step(100_000, 80, false, fix(100_000), 100_000)
        s.step(101_000, 80, false, fix(100_000), 100_000)
        check(s.acceptedSamples == 1L && s.rejectedSamples == 1L && s.historyPoints == 1L)
    }
    test("adapter rejects mismatched capture time") {
        val s = session(); s.step(102_000, 80, false, fix(101_000), 102_000)
        check(s.latestFix == null && s.rejectedSamples == 1L)
    }
    test("adapter does not regress time") {
        val s = session(); s.step(102_000, 80, false); check(s.step(101_000, 80, false) == null)
    }
    test("adapter stop clears data and rejects late callbacks") {
        val s = session(); s.step(100_000, 80, false, fix(100_000), 100_000); s.stop()
        check(s.latestFix == null && s.acceptedSamples == 0L && !s.active)
        check(s.step(101_000, 80, false, fix(101_000), 101_000) == null)
        check(!s.activityEvent(Activity.DRIVING, 101_000, 101_000))
    }
    test("adapter new session does not reuse previous fixes") {
        val s = session(); s.step(100_000, 80, false, fix(100_000), 100_000); s.stop()
        val next = LocalSession(Config.responsive(), 200_000)
        check(next.latestFix == null && next.reports == 0L)
        next.activityEvent(Activity.DRIVING, 200_000, 200_000)
        check(next.step(200_000, 80, false)!!.cadence.uploadSec == 5L)
    }
}
