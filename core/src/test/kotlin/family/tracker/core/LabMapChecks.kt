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
    test("confirmed motion changes even at the same slot and never extends freshness") {
        val map = LabMap()
        fun send(t: Long, mode: String?) =
            map.peer(1, t, 100_000, 100_000, false, false, sequence = t + 1, motion = mode)
        send(0, "STILL")
        check(map.readings(0).single().reportedMotion == "Stationary")
        send(1, "WALKING")
        check(map.readings(1).single().reportedMotion == "Walking")
        send(2, "DRIVING")
        check(map.readings(90_001).single().reportedMotion == "Driving")
        check(map.readings(90_002).single().reportedMotion == null)
        check(map.readings(120_002).isEmpty())
    }
    test("missing and unrecognized motion never imply stationary") {
        val map = LabMap()
        for (mode in listOf("STILL", null, "unknown")) {
            map.peer(1, 0, 100_000, 100_000, false, false, motion = mode)
            check(map.readings(0).single().reportedMotion == if (mode == "STILL") "Stationary" else null)
        }
        map.peer(1, 0, 100_000, 100_000, true, false, motion = "STILL")
        check(map.readings(0).isEmpty())
    }
    val source = "group" to "peer"
    fun LabMap.event(seq: Long?, now: Long, cached: Boolean = false, pending: Boolean = false,
                     key: Pair<String, String> = source, slot: Long = 1) =
        peer(slot, now, 100_000, 100_000, cached, pending, sequence = seq, source = key)

    test("reconnection waits for a new confirmed point after cache fallback") {
        val map = LabMap()
        map.event(4, 0)
        check(map.readings(0).single().sequence == 4L)
        map.event(5, 100, cached = true)
        map.event(4, 200)
        check(map.readings(200).isEmpty())
        map.event(5, 300)
        check(map.readings(300).single().sequence == 5L)
    }
    test("duplicate and reordered callbacks cannot refresh or replace a point") {
        val map = LabMap()
        map.event(8, 0)
        map.event(8, 89_999)
        map.event(7, 90_000, slot = 2)
        val row = map.readings(90_000).single()
        check(row.sequence == 8L && row.marker.stale && labPointNumber(row.marker) == 2)
        check(map.readings(120_000).isEmpty())
        map.event(8, 120_001)
        check(map.readings(120_001).isEmpty())
    }
    test("listener detach and full display clear retain the replay guard") {
        val map = LabMap()
        map.event(6, 0)
        map.hidePeer()
        map.event(6, 1)
        check(map.readings(1).isEmpty())
        map.event(7, 2)
        map.clear()
        map.event(7, 3)
        check(map.readings(3).isEmpty())
        map.event(1, 4, key = "another" to "peer")
        check(map.readings(4).single().sequence == 1L)
        map.event(1, 5, key = "another" to "other", slot = 2)
        check(labPointNumber(map.readings(5).single().marker) == 3)
    }
    test("invalid and unconfirmed sequences cannot advance the counter") {
        val map = LabMap()
        map.event(2, 0)
        map.event(99, 1, pending = true)
        for (seq in listOf(null, -1L, 0L, Long.MAX_VALUE, 2L)) {
            map.event(seq, 2)
            check(map.readings(2).isEmpty())
        }
        map.event(3, 3)
        check(map.readings(3).single().sequence == 3L)
    }
    test("a new map rejects an already committed report after restart") {
        val work = java.nio.file.Files.createTempDirectory("lab-restart").toFile()
        try {
            val file = java.io.File(work, "sequence")
            val stream = "synthetic-group" to "synthetic-publisher"
            check(LabReplayCheckpoint(file).record(stream, 7) == 0L)
            check(!file.readText().contains("synthetic"))
            val recreated = LabMap()
            fun deliver(seq: Long) {
                val prior = LabReplayCheckpoint(file).record(stream, seq)
                recreated.peer(1, 0, 100, 100, false, false, sequence = seq,
                    source = stream, priorSequence = prior)
            }
            deliver(7)
            deliver(6)
            check(recreated.readings(0).isEmpty())
            deliver(8)
            check(recreated.readings(0).single().sequence == 8L)
            check(LabReplayCheckpoint(file).record("another" to "sender", 1) == 0L)
        } finally { work.deleteRecursively() }
    }
    test("after a restart a repeated newer report cannot extend its deadline") {
        val work = java.nio.file.Files.createTempDirectory("lab-restart-duplicate").toFile()
        try {
            val file = java.io.File(work, "sequence")
            val stream = "synthetic-group" to "synthetic-publisher"
            LabReplayCheckpoint(file).record(stream, 4)
            val recreated = LabMap()
            fun deliver(seq: Long, now: Long) {
                val prior = LabReplayCheckpoint(file).record(stream, seq)
                recreated.peer(1, now, 100_000 + now, 100_000 + now, false, false, firstSeen = now,
                    sequence = seq, source = stream, priorSequence = prior)
            }
            deliver(4, 0)
            check(recreated.readings(0).isEmpty())
            deliver(5, 1_000)
            check(recreated.readings(1_000).single().sequence == 5L)
            // The same report delivered again with a later server time keeps the first deadline.
            deliver(5, 60_000)
            check(recreated.readings(121_000).isEmpty())
            check(LabReplayCheckpoint(file).record(stream, 5) == 5L)
        } finally { work.deleteRecursively() }
    }
    test("abandoned writes are ignored and damaged counters fail closed") {
        val work = java.nio.file.Files.createTempDirectory("lab-interrupt").toFile()
        try {
            val file = java.io.File(work, "sequence")
            LabReplayCheckpoint(file).record(source, 9)
            java.io.File(work, "sequence.tmp").writeText("partial")
            check(LabReplayCheckpoint(file).record(source, 7) == 9L)
            file.writeText(file.readText().replace("\n9\n", "\n1\n"))
            check(runCatching { LabReplayCheckpoint(file).record(source, 8) }.isFailure)
        } finally { work.deleteRecursively() }
    }

    test("connectivity: delayed first confirmed point retains its original server age") {
        val map = LabMap()
        map.peer(1, 10_000, 200_000, 105_000, false, false,
            sequence = 1, motion = "STILL", source = source)
        val delayed = map.readings(10_000).single()
        check(delayed.leaseAgeSeconds == 95L && delayed.marker.stale)
        check(!delayed.canFollow && delayed.reportedMotion == null)
        check(map.readings(34_999).single().leaseAgeSeconds == 119L)
        check(map.readings(35_000).isEmpty())
    }
    test("connectivity: unseen expired point is hidden and only a fresh report recovers") {
        val map = LabMap()
        map.peer(0, 1_000, 220_000, 100_000, false, false,
            sequence = 3, motion = "DRIVING", source = source)
        check(map.readings(1_000).isEmpty())
        map.peer(0, 2_000, 221_000, 100_000, false, false,
            sequence = 3, motion = "DRIVING", source = source)
        check(map.readings(2_000).isEmpty())
        map.peer(2, 3_000, 222_000, 221_000, false, false,
            sequence = 4, motion = "WALKING", source = source)
        val recovered = map.readings(3_000).single()
        check(recovered.sequence == 4L && recovered.leaseAgeSeconds == 1L)
        check(recovered.canFollow && recovered.reportedMotion == "Walking")
    }
    test("connectivity: cache and pending callbacks cannot restore a marker or poison its sequence") {
        val map = LabMap()
        map.peer(0, 0, 200_000, 200_000, false, false,
            sequence = 4, motion = "DRIVING", source = source)
        check(map.readings(0).single().canFollow)
        map.peer(1, 1_000, 201_000, 201_000, true, false,
            sequence = 100, motion = "STILL", source = source)
        check(map.readings(1_000).isEmpty())
        map.peer(2, 2_000, 202_000, 202_000, false, true,
            sequence = 101, motion = "WALKING", source = source)
        check(map.readings(2_000).isEmpty())
        map.peer(0, 3_000, 203_000, 200_000, false, false,
            sequence = 4, motion = "DRIVING", source = source)
        check(map.readings(3_000).isEmpty())
        map.peer(1, 4_000, 204_000, 203_000, false, false,
            sequence = 5, motion = "STILL", source = source)
        check(map.readings(4_000).single().sequence == 5L)
    }
    test("connectivity: recheck cannot reset elapsed deadline after wall clock correction") {
        val map = LabMap()
        map.peer(1, 40_000, 100_000, 100_000, false, false,
            firstSeen = 1_000, sequence = 6, motion = "STILL", source = source)
        val confirmed = map.readings(40_000).single()
        check(confirmed.leaseAgeSeconds == 39L)
        check(map.readings(91_000).single().marker.stale)
        check(!map.readings(91_000).single().canFollow)
        check(map.readings(121_000).isEmpty())
        map.peer(1, 122_000, 100_000, 100_000, false, false,
            sequence = 6, source = source)
        check(map.readings(122_000).isEmpty())
    }
}
