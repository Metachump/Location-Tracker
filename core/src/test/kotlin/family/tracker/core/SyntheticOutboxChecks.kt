package family.tracker.core

import java.nio.file.Files
import java.io.DataOutputStream
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.Executors

fun syntheticOutboxChecks(test: (String, () -> Unit) -> Unit) {
    fun journal(block: (Path, SyntheticOutbox) -> Unit) {
        val dir = Files.createTempDirectory("synthetic-outbox-test-")
        val file = dir.resolve("outbox")
        try {
            block(file, SyntheticOutbox(file))
        } finally {
            Files.newDirectoryStream(dir).use { entries -> entries.forEach { Files.deleteIfExists(it) } }
            Files.delete(dir)
        }
    }

    test("lost acknowledgment retry maps only the remaining capture lease") {
        journal { file, box ->
            val session = box.begin()
            val original = checkNotNull(box.enqueue(session, 2, 1000, SyntheticCaptureClock(1, 500)))
            val marker = ReceiptMarker()
            val retry = SyntheticOutbox(file)
            val now = SyntheticCaptureClock(1, 119_500)
            check(marker.markers(session, now).isEmpty())
            check(!marker.confirm(retry, original.copy(slot = 1), now))
            check(marker.confirm(retry, original, now))
            check(!marker.confirm(retry, original, now))
            val visible = marker.markers(session, now).single()
            check(visible.stale && labPointNumber(visible) == 3)
            check(marker.markers(session, now.copy(elapsedMs = 120_500)).isEmpty())
            check(marker.markers(session, now).isEmpty())
        }
    }
    test("receipt marker cannot return after revocation or a boot change") {
        journal { _, box ->
            val session = box.begin()
            val now = SyntheticCaptureClock(1, 500)
            val marker = ReceiptMarker()
            fun publish() {
                val report = checkNotNull(box.enqueue(session, 1, 1000, now))
                check(marker.confirm(box, report, now))
                check(marker.markers(session, now).size == 1)
            }
            publish()
            check(marker.markers(session, now.copy(boot = 2)).isEmpty())
            check(marker.markers(session, now).isEmpty())
            publish()
            check(box.revoke(session))
            check(marker.markers(box.activeSession(), now).isEmpty())
            check(marker.markers(session, now).isEmpty())
        }
    }
    test("outbox recovers payload and sequence in the same snapshot") {
        journal { file, box ->
            val session = box.begin()
            val first = checkNotNull(box.enqueue(session, 1, 1_000))
            val recovered = SyntheticOutbox(file)
            check(recovered.pendingFor(session) == first)
            check(recovered.enqueue(session, 2, 2_000) == null)
            check(recovered.acknowledge(first.id))
            check(SyntheticOutbox(file).enqueue(session, 2, 2_000)?.id?.sequence == 2L)
        }
    }
    test("outbox retry keeps identity after a lost acknowledgment") {
        journal { file, box ->
            val session = box.begin()
            val original = checkNotNull(box.enqueue(session, 2, 1_000))
            val receiver = mutableMapOf(original.id to original)
            val retry = checkNotNull(SyntheticOutbox(file).pendingFor(session))
            check(receiver.putIfAbsent(retry.id, retry) == retry)
            check(receiver.size == 1)
            check(box.acknowledge(retry.id))
            check(!box.acknowledge(retry.id))
        }
    }
    test("outbox rejects mismatched session and stale acknowledgment") {
        journal { _, box ->
            val session = box.begin()
            val first = checkNotNull(box.enqueue(session, 0, 1_000))
            val other = UUID.randomUUID()
            check(box.pendingFor(other) == null && box.enqueue(other, 0, 1_000) == null)
            check(!box.acknowledge(first.id.copy(session = other)))
            check(box.acknowledge(first.id))
            val second = checkNotNull(box.enqueue(session, 1, 500))
            check(!box.acknowledge(first.id) && box.pendingFor(session) == second)
        }
    }
    test("outbox revocation survives restart and prevents replay") {
        journal { file, box ->
            val session = box.begin()
            val report = checkNotNull(box.enqueue(session, 3, 1_000))
            check(box.revoke(session))
            val recovered = SyntheticOutbox(file)
            check(recovered.pendingRevocation() == session)
            check(recovered.pendingFor(session) == null && !recovered.acknowledge(report.id))
            check(recovered.enqueue(session, 0, 1_100) == null)
            check(runCatching { recovered.begin() }.isFailure)
            check(!recovered.acknowledgeRevocation(UUID.randomUUID()))
            check(recovered.acknowledgeRevocation(session))
            val replacement = recovered.begin()
            check(replacement != session && !recovered.revoke(session))
            check(recovered.enqueue(replacement, 1, 1_200)?.id?.sequence == 1L)
        }
    }
    test("outbox invalid sample leaves the previous state intact") {
        journal { file, box ->
            val session = box.begin()
            check(runCatching { box.enqueue(session, 4, 1_000) }.isFailure)
            check(runCatching { box.enqueue(session, 0, -1) }.isFailure)
            check(SyntheticOutbox(file).enqueue(session, 0, 1_000)?.id?.sequence == 1L)
        }
    }
    test("outbox serializes concurrent attempts from separate instances") {
        journal { file, box ->
            val session = box.begin()
            val pool = Executors.newFixedThreadPool(4)
            try {
                val attempts = (0..3).map { slot ->
                    pool.submit<QueuedSyntheticReport?> { SyntheticOutbox(file).enqueue(session, slot, 1_000) }
                }
                check(attempts.mapNotNull { it.get() }.single() == box.pendingFor(session))
            } finally {
                pool.shutdownNow()
            }
        }
    }
    test("outbox corrupt snapshot cannot silently authorize a new session") {
        journal { file, box ->
            box.begin()
            Files.write(file, byteArrayOf(0))
            check(runCatching { box.begin() }.isFailure)
            check(runCatching { box.pendingFor(UUID.randomUUID()) }.isFailure)
        }
    }
    test("outbox keeps retry freshness across process reopen and wall clock changes") {
        journal { file, box ->
            val session = box.begin()
            val captured = SyntheticCaptureClock(9, 10_000)
            val report = checkNotNull(box.enqueue(session, 2, Long.MAX_VALUE, captured))
            val reopened = SyntheticOutbox(file)
            check(reopened.pendingFor(session) == report)
            check(report.isFreshAt(SyntheticCaptureClock(9, 129_999)))
            check(!reopened.revokeIfStale(report.id, SyntheticCaptureClock(9, 129_999)))
            check(reopened.revokeIfStale(report.id, SyntheticCaptureClock(9, 130_000)))
            check(SyntheticOutbox(file).pendingRevocation() == session)
            check(SyntheticOutbox(file).pendingFor(session) == null)
        }
    }
    test("outbox refuses unknown boot, reboot and backward elapsed time") {
        journal { _, box ->
            val session = box.begin()
            val report = checkNotNull(box.enqueue(session, 2, 1_000, SyntheticCaptureClock(1, 20)))
            check(!report.isFreshAt(null))
            check(!report.isFreshAt(SyntheticCaptureClock(2, 21)))
            check(!report.isFreshAt(SyntheticCaptureClock(1, 19)))
            check(!box.revokeIfStale(report.id.copy(sequence = 2), null))
            check(box.revokeIfStale(report.id, SyntheticCaptureClock(2, 21)))
        }
    }
    test("confirmed closure cannot retire another session or erase a pending revocation") {
        journal { file, box ->
            val session = box.begin()
            val report = box.enqueue(session, 1, 1000, SyntheticCaptureClock(1, 100))
            check(!box.retireClosedSession(UUID.randomUUID()))
            check(box.pendingFor(session) == report)
            check(box.revoke(session))
            check(!box.retireClosedSession(session))
            check(SyntheticOutbox(file).pendingRevocation() == session)
        }
    }
    test("outbox v2 preserves capture clock without inheriting a peer request") {
        journal { file, box ->
            val session = UUID.randomUUID()
            DataOutputStream(Files.newOutputStream(file)).use {
                it.writeInt(0x534F4202)
                it.writeByte(1)
                it.writeLong(session.mostSignificantBits)
                it.writeLong(session.leastSignificantBits)
                it.writeLong(1)
                it.writeBoolean(true)
                it.writeByte(2)
                it.writeLong(1_000)
                it.writeBoolean(true)
                it.writeInt(4)
                it.writeLong(500)
            }
            val report = checkNotNull(box.pendingFor(session))
            check(report.captureClock == SyntheticCaptureClock(4, 500) && report.challenge == null)
            check(box.acknowledge(report.id))
            check(SyntheticOutbox(file).activeSession() == session)
        }
    }
    test("outbox legacy pending report can be revoked without allowing stale replay") {
        journal { file, box ->
            val session = UUID.randomUUID()
            DataOutputStream(Files.newOutputStream(file)).use {
                it.writeInt(0x534F4201)
                it.writeByte(1)
                it.writeLong(session.mostSignificantBits)
                it.writeLong(session.leastSignificantBits)
                it.writeLong(1)
                it.writeBoolean(true)
                it.writeByte(2)
                it.writeLong(1_000)
            }
            val report = checkNotNull(box.pendingFor(session))
            check(report.captureClock == null)
            check(box.revokeIfStale(report.id, SyntheticCaptureClock(1, 1)))
            check(SyntheticOutbox(file).pendingRevocation() == session)
        }
    }

    test("stop: racing enqueue and acknowledgment cannot leave a sendable report after revocation") {
        journal { file, box ->
            val session = box.begin()
            val original = checkNotNull(box.enqueue(session, 1, 1000, SyntheticCaptureClock(1, 10)))
            val pool = Executors.newFixedThreadPool(3)
            try {
                val start = java.util.concurrent.CountDownLatch(1)
                val ack = pool.submit<Boolean> {
                    start.await()
                    SyntheticOutbox(file).acknowledge(original.id)
                }
                val enqueue = pool.submit<QueuedSyntheticReport?> {
                    start.await()
                    SyntheticOutbox(file).enqueue(session, 2, 1001, SyntheticCaptureClock(1, 11))
                }
                val revoke = pool.submit<Boolean> {
                    start.await()
                    SyntheticOutbox(file).revoke(session)
                }
                start.countDown()
                ack.get()
                val racedReport = enqueue.get()
                check(revoke.get())
                val recovered = SyntheticOutbox(file)
                check(recovered.activeSession() == null && recovered.pendingFor(session) == null)
                check(recovered.pendingRevocation() == session)
                check(!recovered.acknowledge(original.id))
                if (racedReport != null) check(!recovered.acknowledge(racedReport.id))
                check(recovered.enqueue(session, 3, 1002) == null)
                check(runCatching { recovered.begin() }.isFailure)
            } finally {
                pool.shutdownNow()
            }
        }
    }
    test("stop: late report and revocation acknowledgments cannot affect a replacement session") {
        journal { file, box ->
            val old = box.begin()
            val report = checkNotNull(box.enqueue(old, 0, 1000, SyntheticCaptureClock(1, 10)))
            check(box.revoke(old))
            val reopened = SyntheticOutbox(file)
            check(reopened.pendingRevocation() == old)
            check(!reopened.acknowledge(report.id))
            check(reopened.acknowledgeRevocation(old))
            val fresh = reopened.begin()
            val freshReport = checkNotNull(reopened.enqueue(fresh, 2, 1001, SyntheticCaptureClock(1, 11)))
            check(!box.acknowledge(report.id) && !box.acknowledgeRevocation(old))
            check(!box.revoke(old) && !box.retireClosedSession(old))
            check(SyntheticOutbox(file).pendingFor(fresh) == freshReport)
            check(box.revoke(fresh))
            check(!box.acknowledgeRevocation(old))
            check(SyntheticOutbox(file).pendingRevocation() == fresh)
        }
    }
}
