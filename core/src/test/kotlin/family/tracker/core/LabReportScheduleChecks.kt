package family.tracker.core

fun labReportScheduleChecks(test: (String, () -> Unit) -> Unit) {
    val enabled = LabReportSchedule(0)
    val still = enabled.acknowledged(5_000, SyntheticCadence.STILL)
    val settled = still.acknowledged(65_000, SyntheticCadence.STILL)
    test("callbacks never push back the first sample") {
        check(enabled.delayMs(4_999, SyntheticCadence.STILL) == 1L)
        check(enabled.delayMs(5_000, SyntheticCadence.STILL) == 0L)
    }
    test("two stationary acknowledgements extend only the next reporting interval") {
        check(still.delayMs(5_000, SyntheticCadence.STILL) == 60_000L)
        check(settled.delayMs(139_999, SyntheticCadence.STILL) == 1L)
        check(settled.delayMs(140_000, SyntheticCadence.STILL) == 0L)
    }
    test("motion change wakes a settled sender at the publication floor") {
        for (mode in listOf(SyntheticCadence.WALKING, SyntheticCadence.DRIVING)) {
            check(settled.delayMs(69_999, mode) == 1L)
            check(settled.delayMs(70_000, mode) == 0L)
            check(settled.delayMs(90_000, mode) == 0L)
            val moving = settled.acknowledged(90_000, mode)
            check(moving.delayMs(90_000, mode) == 5_000L)
            check(moving.acknowledged(95_000, SyntheticCadence.STILL).delayMs(95_000, SyntheticCadence.STILL) == 60_000L)
        }
    }
    test("switching between moving modes respects the same floor") {
        val walking = settled.acknowledged(70_000, SyntheticCadence.WALKING)
        check(walking.delayMs(74_999, SyntheticCadence.DRIVING) == 1L)
        check(walking.delayMs(75_000, SyntheticCadence.DRIVING) == 0L)
        val driving = walking.acknowledged(75_000, SyntheticCadence.DRIVING)
        check(driving.delayMs(79_999, SyntheticCadence.WALKING) == 1L)
        check(driving.delayMs(80_000, SyntheticCadence.WALKING) == 0L)
    }
    test("late tick sends once and never plays back missed intervals") {
        check(settled.delayMs(184_999, SyntheticCadence.STILL) == 0L && !settled.expired(184_999))
        check(settled.acknowledged(184_999, SyntheticCadence.STILL).delayMs(184_999, SyntheticCadence.STILL) == 75_000L)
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
