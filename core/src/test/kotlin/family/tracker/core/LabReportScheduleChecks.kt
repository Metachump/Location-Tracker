package family.tracker.core

fun labReportScheduleChecks(test: (String, () -> Unit) -> Unit) {
    val enabled = LabReportSchedule(0)
    val still = enabled.acknowledged(5_000, 60)
    val settled = still.acknowledged(65_000, 60)
    test("callbacks never push back the first sample") {
        check(enabled.delayMs(4_999, 60) == 1L)
        check(enabled.delayMs(5_000, 60) == 0L)
    }
    test("two stationary acknowledgements extend only the next reporting interval") {
        check(still.delayMs(5_000, 60) == 60_000L)
        check(settled.delayMs(139_999, 60) == 1L)
        check(settled.delayMs(140_000, 60) == 0L)
    }
    test("motion change wakes a settled sender at the publication floor") {
        for (mode in listOf(15L, 30L)) {
            check(settled.delayMs(69_999, mode) == 1L)
            check(settled.delayMs(70_000, mode) == 0L)
            check(settled.delayMs(90_000, mode) == 0L)
            val moving = settled.acknowledged(90_000, mode)
            check(moving.delayMs(90_000, mode) == mode * 1000L)
            check(moving.acknowledged(95_000, 60).delayMs(95_000, 60) == 60_000L)
        }
    }
    test("late tick sends once and never plays back missed intervals") {
        check(settled.delayMs(184_999, 60) == 0L && !settled.expired(184_999))
        check(settled.acknowledged(184_999, 60).delayMs(184_999, 60) == 75_000L)
        check(settled.expired(185_000))
        check(settled.expired(64_999))
    }
    test("stationary silence loses motion then location even without a callback") {
        val map = LabMap()
        map.peer(1, 0, 100, 100, false, false, motion = "STILL")
        check(map.readings(75_000).single().reportedMotion == "Stationary")
        check(!map.readings(90_000).single().canFollow)
        check(map.readings(90_000).single().reportedMotion == null)
        check(map.readings(120_000).isEmpty())
    }
    test("cache fallback clears a settled point and cannot revive it") {
        val map = LabMap()
        map.peer(1, 0, 100, 100, false, false, motion = "STILL")
        map.peer(1, 500, 600, 100, true, false, motion = "STILL")
        check(map.readings(500).isEmpty())
        check(map.readings(1_000).isEmpty())
    }
}
