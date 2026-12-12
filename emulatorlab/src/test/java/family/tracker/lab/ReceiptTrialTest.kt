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
    private var closed = false
    private var offline = false
    private val transport = object : ReceiptTransport {
        var saved: QueuedSyntheticReport? = null
        override fun beginReceipt(a: Account, id: String, session: UUID, allowed: () -> Boolean) {
            if (closed) throw ReceiptClosed()
        }
        override fun revokeReceipt(a: Account, id: String, session: UUID, allowed: () -> Boolean) {
            check(!offline)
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

    @Test fun pendingWarningSurvivesReopenAndStaysScopedToPublisherAndPairing() {
        val trial = queued()
        offline = true
        check(trial.revoke(account, group) { true } == PENDING_RECEIPT)
        val reopened = ReceiptTrial(directory.root, transport) { now }
        check(reopened.pendingNotice(account, group) == PENDING_RECEIPT)
        check(reopened.pendingNotice(account.copy(uid = "b"), group) == null)
        check(reopened.pendingNotice(account, group.copy(id = "other")) == null)
        check(reopened.begin(account, group) { true } == PENDING_RECEIPT)
        check(reopened.queue(account, group) == PENDING_RECEIPT)
        check(reopened.send(account, group, false, { true }) { _, _, _ -> error("Revoking") } == PENDING_RECEIPT)
        check(transport.saved == null)
        offline = false
        check(reopened.revoke(account, group) { true }.contains("new pairing"))
        check(reopened.pendingNotice(account, group) == null && revoked)
    }

    @Test fun confirmedClosedSessionDoesNotLeaveASendableJournal() {
        val trial = queued()
        closed = true
        check(trial.begin(account, group) { true } == CLOSED_RECEIPT)
        check(trial.queue(account, group).startsWith("Start a receipt session"))
        check(trial.pendingNotice(account, group) == null)
        check(transport.saved == null)
    }

    @Test fun expiredReportWithUnavailableServerStillWarnsAboutPendingRevocation() {
        val trial = queued()
        now = now.copy(elapsedMs = 120_100)
        offline = true
        val message = trial.send(account, group, false, { true }) { _, _, _ -> error("Expired") }
        check(message.contains("expired") && message.contains(PENDING_RECEIPT))
        check(trial.pendingNotice(account, group) == PENDING_RECEIPT)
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
