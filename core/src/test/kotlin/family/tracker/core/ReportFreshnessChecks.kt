package family.tracker.core

fun reportFreshnessChecks(test: (String, () -> Unit) -> Unit) {
    val still = ReportWindow.STILL_10_MIN
    val hidden = ReportVisibility.HIDDEN
    val last = ReportVisibility.LAST_KNOWN
    val current = ReportVisibility.CURRENT
    test("stationary reports never extend current status") {
        for (window in ReportWindow.values()) {
            check(reportVisibility(89_999, 1, window) == current)
            check(reportVisibility(90_000, 1, window) == last)
        }
    }
    test("unknown or moving reports expire at two minutes") {
        check(reportVisibility(119_999, 1) == last)
        check(reportVisibility(120_000, 1) == hidden)
    }
    test("missed stationary updates have at most two minutes of grace") {
        for ((window, interval) in listOf(still to 600_000L, ReportWindow.STILL_15_MIN to 900_000L)) {
            check(reportVisibility(interval, 200_000, window) == last)
            check(reportVisibility(interval + 119_999, 1, window) == last)
            check(reportVisibility(interval + 120_000, 1, window) == hidden)
        }
    }
    test("short server lease wins over longer stationary display") {
        check(reportVisibility(120_000, 0, still) == hidden)
        check(reportVisibility(1, -1, still) == hidden)
    }
    test("offline and revoked reports are hidden immediately") {
        for (age in listOf(1L, 600_000L)) {
            check(reportVisibility(age, 10, still, connected = false) == hidden)
            check(reportVisibility(age, 10, still, authorized = false) == hidden)
        }
    }
    test("new movement loses stationary grace and delayed reports stay old") {
        check(reportVisibility(180_000, 1, still) == last)
        check(reportVisibility(180_000, 1, ReportWindow.STANDARD) == hidden)
        check(reportVisibility(0, 1, ReportWindow.STANDARD) == current)
    }
    test("invalid and extreme ages fail closed") {
        check(reportVisibility(-1, 1, still) == hidden)
        check(reportVisibility(Long.MAX_VALUE, 1, still) == hidden)
    }
}
