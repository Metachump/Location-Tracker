package family.tracker.core

fun geofenceChecks(test: (String, () -> Unit) -> Unit) {
    val tracker = GeofenceTracker()
    val home = listOf(GeofencePlace("home", 0.0, 0.0, 100.0))
    fun go(s: GeofenceState, t: Long, lat: Double, acc: Double = 10.0, now: Long = t, places: List<GeofencePlace> = home) =
        tracker.step(s, places, Fix(lat, 0.0, acc, t), now)
    val seeded = go(GeofenceState(), 0, 0.0).first
    val away = 0.01
    val departure = GeofenceAlert("home", GeofenceKind.DEPARTURE, 40)
    test("geofence first sighting sets state silently") {
        val (s, a) = go(GeofenceState(), 0, 0.0)
        check(a.isEmpty() && s.inside["home"] == true)
        check(go(GeofenceState(), 0, away).let { it.second.isEmpty() && it.first.inside["home"] == false })
    }
    test("geofence departure needs consecutive fixes and dwell") {
        val (s1, a1) = go(seeded, 10, away)
        val (s2, a2) = go(s1, 20, away)
        val (s3, a3) = go(s2, 40, away)
        check(a1.isEmpty() && a2.isEmpty())
        check(a3 == listOf(departure) && s3.inside["home"] == false && s3.candidates.isEmpty())
    }
    test("geofence single outlier does not alert and restarts confirmation") {
        val (s1, a1) = go(seeded, 10, away)
        val (s2, a2) = go(s1, 20, 0.0)
        val (s3, a3) = go(s2, 30, away)
        check(a1.isEmpty() && a2.isEmpty() && a3.isEmpty())
        check(s2.candidates.isEmpty() && s3.candidates["home"]?.count == 1)
    }
    test("geofence ambiguous boundary fix changes nothing") {
        val (s1, _) = go(seeded, 10, away)
        val (s2, a2) = go(s1, 20, 0.0009, acc = 50.0)
        check(a2.isEmpty() && s2.candidates == s1.candidates && s2.inside == s1.inside)
    }
    test("geofence ignores repeated older future stale and inaccurate fixes") {
        val (s1, _) = go(seeded, 10, away)
        check(go(s1, 10, away).first == s1)
        check(go(s1, 5, away).first == s1)
        check(go(s1, 30, away, now = 20).first == s1)
        check(go(s1, 20, away, now = 500).first == s1)
        check(go(s1, 20, away, acc = 101.0).first == s1)
        check(go(s1, 20, Double.NaN).first == s1)
    }
    test("geofence cooldown holds a flapping arrival then releases once") {
        val dep = go(go(go(seeded, 10, away).first, 20, away).first, 40, away).first
        val (s1, a1) = go(dep, 50, 0.0)
        val (s2, a2) = go(s1, 90, 0.0)
        val (s3, a3) = go(s2, 170, 0.0)
        val (_, a4) = go(s3, 180, 0.0)
        check(a1.isEmpty() && a2.isEmpty())
        check(a3 == listOf(GeofenceAlert("home", GeofenceKind.ARRIVAL, 170)))
        check(a4.isEmpty())
    }
    test("geofence long gap discards pending confirmation") {
        val (s1, _) = go(seeded, 10, away)
        val (s2, a2) = go(s1, 1000, away)
        val (s3, a3) = go(s2, 1010, away)
        val (_, a4) = go(s3, 1040, away)
        check(a2.isEmpty() && s2.candidates["home"]?.count == 1 && a3.isEmpty())
        check(a4 == listOf(GeofenceAlert("home", GeofenceKind.DEPARTURE, 1040)))
    }
    test("geofence places are independent and removed places drop state") {
        val work = GeofencePlace("work", 0.01, 0.0, 100.0)
        val both = listOf(home.first(), work)
        val s0 = go(GeofenceState(), 0, 0.0, places = both).first
        check(s0.inside == mapOf("home" to true, "work" to false))
        check(go(s0, 10, 0.0, places = emptyList()).first.inside.isEmpty())
    }
    test("geofence rejects invalid places and settings") {
        check(runCatching { GeofencePlace("", 0.0, 0.0, 100.0) }.isFailure)
        check(runCatching { GeofencePlace("x", 91.0, 0.0, 100.0) }.isFailure)
        check(runCatching { GeofencePlace("x", 0.0, 0.0, 5.0) }.isFailure)
        check(runCatching { GeofenceConfig(confirmFixes = 0) }.isFailure)
        check(runCatching { go(seeded, 10, 0.0, places = home + home) }.isFailure)
    }
}
