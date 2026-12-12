package family.tracker.core

fun labMapChecks(test: (String, () -> Unit) -> Unit) {
    fun LabMap.update(slot: Long = 0, server: Long? = 100_000, cached: Boolean = false, pending: Boolean = false) =
        peer(slot, 500, 100_000, server, cached, pending)
    test("lab map starts empty") { check(LabMap().markers(0).isEmpty()) }
    test("lab map rechecks only confirmed small clock offsets") {
        check(labRecheckDelay(100, 600, false, false) == 600L)
        check(labRecheckDelay(100, 2101, false, false) == null)
        check(labRecheckDelay(100, 600, true, false) == null)
        check(labRecheckDelay(100, 600, false, true) == null)
        check(labRecheckDelay(100, 100, false, false) == null)
    }
    test("lab map recheck cannot extend first observation lease") {
        val map = LabMap()
        map.peer(1, 1100, 600, 500, false, false, firstSeen = 500)
        check(labPointNumber(map.markers(1100).single()) == 2)
        check(map.markers(120500).isEmpty())
    }
    test("lab map replaces peer instead of retaining trail") {
        val map = LabMap()
        val points = (0L..3L).map { map.update(it); map.markers(500).single().point }
        check(points.distinct().size == 4)
        check(points.all { labOverview.screen(it).let { p -> p.x in 0.0..1.0 && p.y in 0.0..1.0 } })
    }
    test("lab map hides invalid and disabled slots") {
        val map = LabMap()
        for (slot in listOf(-1L, 4L, Long.MAX_VALUE)) {
            map.update(); map.update(slot); check(map.markers(500).isEmpty())
        }
    }
    test("lab map drops cached and pending data") {
        val map = LabMap()
        map.update(); map.update(cached = true); check(map.markers(500).isEmpty())
        map.update(); map.update(pending = true); check(map.markers(500).isEmpty())
    }
    test("lab map drops missing and future timestamps") {
        val map = LabMap()
        map.update(); map.update(server = null); check(map.markers(500).isEmpty())
        map.update(); map.update(server = 100_001); check(map.markers(500).isEmpty())
    }
    test("lab map includes server age in stale and expiry boundaries") {
        val map = LabMap()
        map.update(server = 10_001)
        check(!map.markers(500).single().stale)
        check(map.markers(501).single().stale)
        check(map.markers(30_500).single().stale)
        check(map.markers(30_501).isEmpty())
    }
    test("lab map ack never extends the send lease") {
        val map = LabMap()
        map.acknowledged(2, 50)
        check(map.markers(120_050).isEmpty())
    }
    test("lab map same slot retains separate identities") {
        val map = LabMap()
        map.acknowledged(0, 0); map.update()
        check(map.markers(500).map { it.member } == listOf(PreviewMember.A, PreviewMember.B))
        map.hidePeer()
        check(map.markers(500).single().member == PreviewMember.A)
    }
    test("lab map clears both on lost authorization") {
        val map = LabMap()
        map.acknowledged(3, 0); map.update(); map.clear()
        check(map.markers(500).isEmpty())
    }
    test("lab map fails closed on clock rollback") {
        val map = LabMap()
        map.update(); check(map.markers(499).isEmpty()); check(map.markers(500).isEmpty())
    }
}
