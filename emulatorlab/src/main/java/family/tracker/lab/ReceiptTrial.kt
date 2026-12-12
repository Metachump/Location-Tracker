package family.tracker.lab

import family.tracker.core.SyntheticOutbox
import java.io.File
import java.security.MessageDigest

/** Explicit synthetic operations only, serialized by the existing lab worker. */
internal class ReceiptTrial(private val directory: File, private val client: LabClient) {
    private fun journal(a: Account, g: Group): SyntheticOutbox {
        check(a.uid == g.owner || a.uid == g.guest)
        val key = MessageDigest.getInstance("SHA-256")
            .digest("${a.uid}/${g.id}".toByteArray()).joinToString("") { "%02x".format(it) }
        return SyntheticOutbox(File(directory, "receipt-$key").toPath())
    }

    fun begin(a: Account, g: Group, allowed: () -> Boolean): String {
        val box = journal(a, g)
        val session = box.activeSession() ?: box.begin()
        client.beginReceipt(a, g.id, session, allowed)
        return "Synthetic receipt session confirmed"
    }

    fun queue(a: Account, g: Group): String {
        check(g.status == "active")
        val box = journal(a, g)
        val session = checkNotNull(box.activeSession())
        return if (box.enqueue(session, 2, System.currentTimeMillis()) != null) {
            "Synthetic report queued locally"
        } else "A synthetic report is already queued"
    }

    fun send(a: Account, g: Group, simulateLoss: Boolean, allowed: () -> Boolean): String {
        val box = journal(a, g)
        val session = box.activeSession() ?: return "No active receipt session"
        val pending = box.pendingFor(session) ?: return "No synthetic report queued"
        val duplicate = client.sendReceipt(a, g.id, pending, allowed)
        if (simulateLoss || !allowed()) return "Acknowledgment not recorded. Report remains queued"
        check(box.acknowledge(pending.id))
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
            try {
                client.revokeReceipt(a, g.id, session, allowed)
            } catch (_: Exception) {
                return "Local queue cleared. Server revocation pending"
            }
        }
        check(box.acknowledgeRevocation(session))
        return "Receipt revoked. Queue cleared"
    }
}
