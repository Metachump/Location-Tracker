package family.tracker.core

import java.nio.file.Files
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
}
