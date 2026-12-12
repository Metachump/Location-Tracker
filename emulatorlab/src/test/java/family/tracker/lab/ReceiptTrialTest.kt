package family.tracker.lab

import family.tracker.core.*
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReceiptTrialTest {
    @get:Rule val directory = TemporaryFolder()
    private val account = Account("a", 0)
    private val group = Group("pair", "a", "b", "active")
    private var now = SyntheticCaptureClock(1, 100)
    private var visible = true
    private var afterSend: () -> Unit = {}
    private var revoked = false
    private val transport = object : ReceiptTransport {
        var saved: QueuedSyntheticReport? = null
        override fun beginReceipt(a: Account, id: String, session: UUID, allowed: () -> Boolean) = Unit
        override fun revokeReceipt(a: Account, id: String, session: UUID, allowed: () -> Boolean) {
            revoked = true
        }
        override fun sendReceipt(a: Account, id: String, report: QueuedSyntheticReport, allowed: () -> Boolean): Boolean {
            check(allowed())
            val duplicate = saved == report
            saved = report
            afterSend()
            return duplicate
        }
    }

    private fun queued() = ReceiptTrial(directory.root, transport) { now }.apply {
        begin(account, group) { true }
        queue(account, group)
    }

    @Test fun answerKeepsOriginalChallengeAndCaptureAcrossReopen() {
        val request = SyntheticChallenge(UUID.randomUUID(), "version-one")
        val trial = ReceiptTrial(directory.root, transport) { now }
        trial.begin(account, group) { true }
        trial.queue(account, group) {
            now = now.copy(elapsedMs = 500)
            request
        }
        val reopened = ReceiptTrial(directory.root, transport) { now }
        reopened.queue(account, group) { error("Cannot relabel a queued report") }
        reopened.send(account, group, true, { true }) { _, _, _ -> error("Unconfirmed") }
        val original = checkNotNull(transport.saved)
        check(original.challenge == request && original.captureClock == now)
        now = now.copy(elapsedMs = 600)
        trial.send(account, group, false, { true }) { _, _, captured -> check(captured == 500L) }
        check(transport.saved == original)
    }

    @Test fun lostReplyOnlyDisplaysOnConfirmedRetry() {
        queued().send(account, group, true, { visible }) { _, _, _ -> error("Unconfirmed") }
        now = now.copy(elapsedMs = 119_100)
        var rendered = false
        ReceiptTrial(directory.root, transport) { now }.send(account, group, false, { visible }) { marker, session, captured ->
            check(captured == 100L && marker.markers(session, now).single().stale)
            check(marker.markers(session, now.copy(elapsedMs = 120_100)).isEmpty())
            rendered = true
        }
        check(rendered)
    }

    @Test fun expiryDuringRequestRetiresSessionWithoutRendering() {
        afterSend = { now = now.copy(elapsedMs = 120_100) }
        queued().send(account, group, false, { visible }) { _, _, _ -> error("Expired") }
        check(revoked)
    }

    @Test fun foregroundLossSuppressesConfirmation() {
        afterSend = { visible = false }
        queued().send(account, group, false, { visible }) { _, _, _ -> error("Background") }
        check(transport.saved != null && !visible)
    }
}
