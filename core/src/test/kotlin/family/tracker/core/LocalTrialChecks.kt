package family.tracker.core

fun localTrialChecks(test: (String, () -> Unit) -> Unit) {
    val start = LocalTrialStats(1000, 80, 4000000, false)
    test("trial first accepted fix measures elapsed wait once") {
        val waiting = start.observe(2000, 4000000, false, false)
        check(waiting.firstFixMs == null)
        val accepted = waiting.observe(4400, 3999000, false, true)
        check(accepted.observe(15000, 3995000, false, true).firstFixMs == 3400L)
    }
    test("trial computes whole-device charge delta from the starting sample") {
        check(start.observe(2300, 3985000, false, false).usedMicroAh == 15000L)
        check(start.observe(3000, 4000000, false, false).usedMicroAh == 0L)
    }
    test("trial suppresses unsupported increasing or absent readings") {
        for (charge in listOf(null, -1L, 0L, 4100000L, Long.MIN_VALUE))
            check(start.observe(2500, charge, false, true).usedMicroAh == null)
        check(LocalTrialStats(1000, null, null, false).observe(3000, 5, false, false).usedMicroAh == null)
    }
    test("trial power connection invalidates charge comparison for the session") {
        val charging = start.observe(4000, 3950000, true, true)
        check(charging.powerObserved && charging.usedMicroAh == null)
        check(charging.observe(8000, 3900000, false, true).usedMicroAh == null)
    }
    test("trial ignores elapsed time before the start and resets between sessions") {
        check(start.observe(999, 3900000, false, true) == start)
        val next = LocalTrialStats(10000, 72, 3900000, false)
        check(next.firstFixMs == null && next.usedMicroAh == null)
    }
    test("trial log supports waiting and excludes internal readings") {
        val log = start.testLog(3200, null, 0, 2, 0, Mode.ACQUIRING, null, false, false, null, null)
        check("First accepted fix ms: waiting" in log && "Rejected: 2" in log)
        check("1000" !in log && "4000000" !in log && "3200" !in log && "null" !in log)
        check(log.trimEnd().lines().size == 17)
    }
    test("trial log uses relative fix age and separates local reports from samples") {
        val log = start.observe(4400, 3999000, false, true).testLog(
            9400, 79, 3, 1, 2, Mode.WALKING, Cadence(5, 10, Accuracy.HIGH), true, true, 6.5, 4400)
        check("Elapsed seconds: 8" in log && "Fix age seconds: 5" in log)
        check("Accepted: 3" in log && "Local reports: 2" in log && "4400" !in log)
        check("Whole-phone charge used uAh: 1000" in log)
    }
}
