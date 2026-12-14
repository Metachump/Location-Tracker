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
}
