package family.tracker.core

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.UUID

data class SyntheticReportId(val session: UUID, val sequence: Long)

data class QueuedSyntheticReport(
    val id: SyntheticReportId,
    val slot: Int,
    val capturedWallMs: Long
) {
    init {
        require(id.sequence > 0 && slot in 0..3 && capturedWallMs >= 0)
    }
}

/** A test-only journal. Callers must provide fresh authorization before attempting delivery. */
class SyntheticOutbox(path: Path) {
    private val file = path.toAbsolutePath().normalize()

    private enum class Consent { IDLE, ACTIVE, REVOKING }
    private data class State(
        val consent: Consent = Consent.IDLE,
        val session: UUID? = null,
        val sequence: Long = 0,
        val pending: QueuedSyntheticReport? = null
    )

    /** An explicit new session. A pending remote revocation must be confirmed first. */
    fun begin(): UUID = locked {
        check(read().consent == Consent.IDLE)
        UUID.randomUUID().also { save(State(Consent.ACTIVE, it)) }
    }

    /** Keep at most one unacknowledged current-state sample. Never replace its identity. */
    fun enqueue(session: UUID, slot: Int, capturedWallMs: Long): QueuedSyntheticReport? = locked {
        val state = read()
        if (state.consent != Consent.ACTIVE || state.session != session || state.pending != null) {
            return@locked null
        }
        val next = Math.incrementExact(state.sequence)
        QueuedSyntheticReport(SyntheticReportId(session, next), slot, capturedWallMs).also {
            save(state.copy(sequence = next, pending = it))
        }
    }

    fun pendingFor(authorizedSession: UUID): QueuedSyntheticReport? = locked {
        val state = read()
        if (state.consent == Consent.ACTIVE && state.session == authorizedSession) state.pending else null
    }

    /** For an explicit foreground operation after the caller authenticates the journal's owner. */
    fun activeSession(): UUID? = locked {
        val state = read()
        state.session.takeIf { state.consent == Consent.ACTIVE }
    }

    fun acknowledge(id: SyntheticReportId): Boolean = locked {
        val state = read()
        if (state.pending?.id != id) return@locked false
        save(state.copy(pending = null))
        true
    }

    /** Persist the revocation intent and forget the report in one replacement. */
    fun revoke(session: UUID): Boolean = locked {
        val state = read()
        if (state.session != session || state.consent == Consent.IDLE) return@locked false
        if (state.consent != Consent.REVOKING) save(State(Consent.REVOKING, session))
        true
    }

    fun pendingRevocation(): UUID? = locked {
        val state = read()
        state.session.takeIf { state.consent == Consent.REVOKING }
    }

    fun acknowledgeRevocation(session: UUID): Boolean = locked {
        val state = read()
        if (state.consent != Consent.REVOKING || state.session != session) return@locked false
        save(State())
        true
    }

    private fun read(): State {
        val input = try {
            DataInputStream(Files.newInputStream(file))
        } catch (_: NoSuchFileException) {
            return State()
        }
        return input.use {
            check(it.readInt() == FORMAT)
            val consent = Consent.entries[it.readUnsignedByte()]
            val session = if (consent == Consent.IDLE) null else UUID(it.readLong(), it.readLong())
            val sequence = it.readLong()
            val pending = if (it.readBoolean()) {
                check(consent == Consent.ACTIVE)
                QueuedSyntheticReport(SyntheticReportId(checkNotNull(session), sequence),
                    it.readUnsignedByte(), it.readLong())
            } else null
            check(sequence >= 0 && (consent == Consent.ACTIVE || sequence == 0L))
            check(it.read() == -1)
            State(consent, session, sequence, pending)
        }
    }

    private fun save(state: State) {
        val temp = Files.createTempFile(file.parent, "synthetic-outbox-", ".tmp")
        try {
            FileOutputStream(temp.toFile()).use { stream ->
                val output = DataOutputStream(stream)
                output.writeInt(FORMAT)
                output.writeByte(state.consent.ordinal)
                state.session?.let {
                    output.writeLong(it.mostSignificantBits)
                    output.writeLong(it.leastSignificantBits)
                }
                output.writeLong(state.sequence)
                output.writeBoolean(state.pending != null)
                state.pending?.let {
                    output.writeByte(it.slot)
                    output.writeLong(it.capturedWallMs)
                }
                output.flush()
                stream.fd.sync()
            }
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    // All callers of this prototype run in one application process.
    private inline fun <T> locked(action: () -> T): T = synchronized(processLock, action)

    private companion object {
        const val FORMAT = 0x534F4201
        val processLock = Any()
    }
}
