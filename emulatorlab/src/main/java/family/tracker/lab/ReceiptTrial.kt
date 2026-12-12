package family.tracker.lab

import family.tracker.core.SyntheticOutbox
import family.tracker.core.SyntheticCaptureClock
import family.tracker.core.ReceiptMarker
import java.util.UUID
import java.io.File
import java.security.MessageDigest
import family.tracker.core.QueuedSyntheticReport
import family.tracker.core.SyntheticChallenge

internal const val PENDING_RECEIPT = "Server revocation pending. The local queue is clear. " +
    "Your peer may still see the last sample until it expires. " +
    "Reconnect and tap Revoke receipt session again to confirm."
internal const val CLOSED_RECEIPT = "This receipt session has ended. Use a new pairing to start another session."
internal class ReceiptAccessDenied : Exception()
internal class ReceiptClosed : Exception()

internal interface ReceiptTransport {
    fun beginReceipt(a: Account, id: String, session: UUID, allowed: () -> Boolean)
    fun sendReceipt(a: Account, id: String, report: QueuedSyntheticReport, allowed: () -> Boolean): Boolean
    fun revokeReceipt(a: Account, id: String, session: UUID, allowed: () -> Boolean)
}

/** Explicit synthetic operations only, serialized by the existing lab worker. */
internal class ReceiptTrial(
    private val directory: File,
    private val client: ReceiptTransport,
    private val clock: () -> SyntheticCaptureClock?
) {
    private fun journal(a: Account, g: Group): SyntheticOutbox {
        check(a.uid == g.owner || a.uid == g.guest)
        val key = MessageDigest.getInstance("SHA-256")
            .digest("${a.uid}/${g.id}".toByteArray()).joinToString("") { "%02x".format(it) }
        return SyntheticOutbox(File(directory, "receipt-$key").toPath())
    }

    fun pendingNotice(a: Account, g: Group): String? =
        PENDING_RECEIPT.takeIf { journal(a, g).pendingRevocation() != null }

    fun begin(a: Account, g: Group, allowed: () -> Boolean): String {
        val box = journal(a, g)
        if (box.pendingRevocation() != null) return PENDING_RECEIPT
        val session = box.activeSession() ?: box.begin()
        try {
            client.beginReceipt(a, g.id, session, allowed)
        } catch (_: ReceiptClosed) {
            // A confirmed tombstone cannot be reopened, even with a new local session ID.
            check(box.retireClosedSession(session))
            return CLOSED_RECEIPT
        }
        return "Synthetic receipt session confirmed"
    }

    fun queue(a: Account, g: Group, readChallenge: (() -> SyntheticChallenge)? = null): String {
        check(g.status == "active")
        val box = journal(a, g)
        if (box.pendingRevocation() != null) return PENDING_RECEIPT
        val session = box.activeSession() ?: return "Start a receipt session before queuing a report."
        if (box.pendingFor(session) != null) return "A synthetic report is already queued"
        val challenge = readChallenge?.invoke()
        val captured = clock() ?: return "Could not verify the device boot. Report not queued"
        val slot = if (challenge != null && a.uid == g.guest) 1 else 2
        return if (box.enqueue(session, slot, System.currentTimeMillis(), captured, challenge) != null) {
            "Synthetic report queued locally"
        } else "A synthetic report is already queued"
    }

    fun send(a: Account, g: Group, simulateLoss: Boolean, allowed: () -> Boolean,
             onConfirmed: (ReceiptMarker, UUID, Long) -> Unit): String {
        val box = journal(a, g)
        if (box.pendingRevocation() != null) return PENDING_RECEIPT
        val session = box.activeSession() ?: return "No active receipt session. Start a session in a new pairing."
        val pending = box.pendingFor(session) ?: return "No synthetic report queued"
        fun retireIfStale(): String? {
            if (!box.revokeIfStale(pending.id, clock())) return null
            return "Queued report expired or its capture time could not be verified. ${revoke(a, g, allowed)}"
        }
        retireIfStale()?.let { return it }
        val duplicate = try {
            client.sendReceipt(a, g.id, pending) { allowed() && pending.isFreshAt(clock()) }
        } catch (failure: Exception) {
            retireIfStale()?.let { return it }
            throw failure
        }
        retireIfStale()?.let { return it }
        if (simulateLoss || !allowed()) return "Acknowledgment not recorded. Report remains queued"
        val marker = ReceiptMarker()
        if (!marker.confirm(box, pending, clock())) {
            return retireIfStale() ?: "Receipt confirmation unavailable"
        }
        if (allowed()) onConfirmed(marker, session, checkNotNull(pending.captureClock).elapsedMs)
        return if (duplicate) "Existing receipt confirmed. Queue cleared" else "Receipt accepted. Queue cleared"
    }

    fun revokeLocal(a: Account, g: Group): Boolean {
        val box = journal(a, g)
        val session = box.activeSession() ?: return box.pendingRevocation() != null
        return box.revoke(session)
    }

    fun revoke(a: Account, g: Group, allowed: () -> Boolean): String {
        val box = journal(a, g)
        revokeLocal(a, g)
        val session = box.pendingRevocation() ?: return "No receipt revocation pending"
        if (g.status != "revoked") {
            if (!allowed()) return PENDING_RECEIPT
            try {
                client.revokeReceipt(a, g.id, session, allowed)
            } catch (_: Exception) {
                return PENDING_RECEIPT
            }
        }
        check(box.acknowledgeRevocation(session))
        return "Receipt revoked. Queue cleared. Use a new pairing to start another session."
    }
}
