package family.tracker.lab

import android.content.Context
import android.os.SystemClock
import family.tracker.core.LabMap
import family.tracker.core.LabReading
import family.tracker.core.LabReplayCheckpoint
import family.tracker.core.LabReportSchedule
import family.tracker.core.SyntheticCadence
import java.io.File
import java.util.UUID
import org.json.JSONObject

/** Worker-owned, foreground-only synthetic coordinator. No implicit consent on reopen. */
internal class InteractiveSharing(
    context: Context, run: String, private val role: String, token: String, enroll: Boolean
) {
    private val app = context.applicationContext
    private val work: File
    private val gateway: InteractiveGateway
    private val journal: InteractiveRetirementJournal
    private val outbox: EncryptedReportJournal
    private var encryption: AndroidFictionalEncryption? = null
    private var keyPairId: String? = null
    private var sequence = 0L
    var fingerprint: String? = null
        private set
    var keysConfirmed = false
        private set
    private val checkpoint: LabReplayCheckpoint
    private val map = LabMap()
    private var scope: InteractiveRetirementScope? = null
    private var active = false
    private var schedule: LabReportSchedule? = null
    private var slot = 0
    private var lastPoll = -5000L
    private var confirmed: JSONObject? = null
    var message = "Not connected"
        private set

    init {
        require(run.matches(Regex("[a-f0-9]{32}")) && role in listOf("alice", "bob"))
        require(token.matches(Regex("[A-Za-z0-9_-]{43}")))
        work = File(app.noBackupFilesDir, "interactive-gateway-$run-$role")
        if (enroll) check(work.mkdir()) else check(work.isDirectory)
        journal = InteractiveRetirementJournal(File(work, "retirement"))
        outbox = EncryptedReportJournal(File(work, "encrypted-outbox"))
        check(!File(work,"outbox").exists()) // old plaintext lab journal requires a fresh disposable run
        checkpoint = LabReplayCheckpoint(File(work, "peer-sequence"))
        gateway = InteractiveGateway(token, "interactive-$run-$role", create = enroll)
        if (enroll) check(gateway.enroll().getLong("generation") == 1L)
        scope = journal.read()
        // An unmatched local journal is ambiguous; never silently reset it.
        if (scope == null) check(outbox.read() == null)
        stopLocal()
        refresh()
        if (scope != null) reconcile()
    }

    private fun now() = SystemClock.elapsedRealtime()
    private fun call(op: String, vararg args: Pair<String, Any>): JSONObject =
        checkNotNull(gateway.call(op, 1, *args))
    private fun pair() = confirmed?.optJSONObject("pair")
    fun isSharing() = active
    fun hasPendingStop() = scope != null && !active
    fun pairingStatus() = pair()?.optString("status") ?: "none"
    fun rows(): List<LabReading> = map.readings(now())

    private fun refresh() {
        confirmed = call("status")
        if (pair()?.getString("id") != keyPairId || pairingStatus() != "active") retireKeys()
        message = "Connected · Pairing: " + pairingStatus()
    }

    fun invite() {
        check(!active && scope == null)
        refresh()
        call("invite-encrypted", "peer" to if (role == "alice") "lab-bob" else "lab-alice",
            "revision" to checkNotNull(confirmed).getLong("revision"))
        refresh()
    }

    fun accept() {
        check(!active && scope == null)
        refresh()
        val p = checkNotNull(pair())
        check(p.getString("status") == "pending" && p.optBoolean("encrypted") && p.getString("inviter") != "lab-$role")
        call("accept", "pair" to p.getString("id"))
        refresh()
    }

    private fun retireKeys() {
        encryption?.close(); encryption=null; keyPairId=null; fingerprint=null; keysConfirmed=false
    }

    fun offerKey() {
        check(!active && scope==null)
        refresh()
        val p=checkNotNull(pair())
        check(p.getString("status")=="active" && p.optBoolean("encrypted"))
        val id=p.getString("id")
        val crypto=encryption ?: AndroidFictionalEncryption("lab-$role").also { encryption=it; keyPairId=id }
        call("key-offer","pair" to id,"key" to crypto.publicKey)
        refreshKeys()
    }

    private fun refreshKeys() {
        val crypto=encryption ?: return
        val id=checkNotNull(keyPairId)
        val response=call("key-read","pair" to id)
        if(response.isNull("keyId")) { fingerprint=null; keysConfirmed=false; return }
        val local=crypto.fingerprint(id,response.getJSONArray("members"))
        check(local==response.getString("keyId"))
        fingerprint=local
        keysConfirmed=crypto.keyId==local && response.getBoolean("confirmed")
    }

    fun confirmKey(independentlyCompared: String) {
        check(!active && scope==null)
        refresh()
        val crypto=checkNotNull(encryption)
        val id=checkNotNull(keyPairId)
        val response=call("key-read","pair" to id)
        val local=crypto.fingerprint(id,response.getJSONArray("members"))
        check(local==response.getString("keyId") && local==independentlyCompared)
        if(crypto.keyId==null) crypto.verify(id,response.getJSONArray("members"),independentlyCompared)
        check(crypto.keyId==local)
        call("key-confirm","pair" to id,"keyId" to local)
        refreshKeys()
    }

    fun start(allowed: () -> Boolean) {
        check(!active && scope == null && allowed())
        refresh()
        val p = checkNotNull(pair())
        refreshKeys()
        check(p.getString("status") == "active" && p.optBoolean("encrypted") && keysConfirmed && !p.getBoolean("enabled"))
        val id = p.getString("id")
        val previous = p.getLong("session")
        check(outbox.read()==null)
        val local = UUID.randomUUID()
        val expected = InteractiveRetirementScope(id, 1, previous + 1, local)
        // No Start is sent before the retirement fence is durably recorded.
        journal.record(expected)
        scope = expected
        if (!allowed()) {
            outbox.discard()
            journal.clearConfirmed(expected)
            scope = null
            return
        }
        val response = call("start", "pair" to id, "session" to previous)
        check(response.getLong("session") == expected.session && response.getBoolean("enabled"))
        if (!allowed()) { stopLocal(); reconcile(); return }
        active = true
        slot = 0
        sequence = 0L
        schedule = LabReportSchedule(now())
        map.clear()
        message = "Connected · Sharing fictional reports"
    }

    /** Local stop is terminal for the in-memory consent, even if storage or transport fails. */
    fun stopLocal() {
        active = false
        schedule = null
        map.clear()
        scope ?: return
        outbox.discard()
        message = "Sharing off · Remote Stop pending"
    }

    private fun clearRetired(s: InteractiveRetirementScope) {
        check(outbox.read()==null)
        journal.clearConfirmed(s)
        scope = null
        message = "Sharing off · Remote Stop confirmed"
    }

    /** A signed status can prove a prior scope is gone; an ambiguous uncommitted Start stays fenced. */
    fun reconcile() {
        check(!active)
        stopLocal()
        val s = scope ?: run { refresh(); return }
        refresh()
        val p = pair()
        if (p == null || p.getString("id") != s.pair || p.getString("status") == "revoked" ||
            p.getString("status") == "expired") {
            clearRetired(s)
            return
        }
        check(p.getString("status") == "active")
        val remote = p.getLong("session")
        if (remote < s.session) {
            message = "Sharing off · Start uncertain; explicitly unpair to retire it"
            return
        }
        if (remote == s.session) {
            val stopped = call("stop", "pair" to s.pair, "session" to s.session)
            check(stopped.getBoolean("stopped") && stopped.getLong("session") == s.session)
        }
        clearRetired(s)
        refresh()
        message = "Sharing off · Remote Stop confirmed"
    }

    fun unpair() {
        stopLocal()
        refresh()
        val p = pair() ?: return
        val id = p.getString("id")
        if (p.getString("status") in listOf("active", "pending")) {
            val reply = call("unpair", "pair" to id)
            check(reply.getBoolean("revoked") && reply.getString("pair") == id)
        }
        refresh()
        check(pair()?.optString("status") in listOf("revoked", "expired"))
        scope?.let { clearRetired(it) }
        retireKeys()
        map.clear()
        message = "Pairing retired · Sharing off"
    }

    fun tick(mode: SyntheticCadence, allowed: () -> Boolean) {
        val at = now()
        if (scope != null && !active) {
            if (at - lastPoll >= 5000) { lastPoll = at; reconcile() }
            return
        }
        if (active && !allowed()) { stopLocal(); reconcile(); return }
        if (at - lastPoll >= 5000) {
            lastPoll = at
            refresh()
            val p = pair()
            val s = scope
            if (active && (p == null || s == null || p.getString("id") != s.pair ||
                    p.getString("status") != "active" || p.getLong("session") != s.session ||
                    !p.getBoolean("enabled"))) {
                stopLocal()
                reconcile()
                return
            }
            if (p?.getString("status") == "active" && p.optBoolean("encrypted") && encryption!=null) refreshKeys()
            if (p?.getString("status") == "active" && keysConfirmed) {
                val id = p.getString("id")
                val before = now()
                val report = call("read", "pair" to id).optJSONObject("report")
                val received = now()
                val remaining = (report?.getLong("remainingMs") ?: 0L) - (received - before)
                if (report == null || remaining !in 1L..120_000L) map.hidePeer()
                else {
                    check(report.getString("pair") == id)
                    val source = id to (report.getLong("deviceGeneration").toString() + ":" + report.getLong("session"))
                    val seq = report.getLong("sequence")
                    val plain=checkNotNull(encryption).open(report)
                    if(plain!=null) {
                        val prior = checkpoint.record(source, seq)
                        map.peer(plain.first.toLong(), received, 200_000L, 80_000L + remaining,
                            false, false, sequence = seq, motion = plain.second,
                            source = source, priorSequence = prior)
                    }
                }
            } else map.clear()
        }
        val s = scope ?: return
        val timing = schedule ?: return
        if (!active || !allowed() || timing.delayMs(now(), mode) > 0L) return
        if (timing.expired(now())) { stopLocal(); reconcile(); return }
        val before = now()
        val ticket = call("capture", "pair" to s.pair, "session" to s.session)
        if (!allowed()) { stopLocal(); reconcile(); return }
        val capture = ticket.getString("capture")
        val crypto=checkNotNull(encryption)
        val request=JSONObject().put("pair",s.pair).put("session",s.session)
            .put("sequence",sequence+1).put("capture",capture).put("keyId",checkNotNull(crypto.keyId))
        val associated=JSONObject(request.toString()).put("sender","lab-$role").put("deviceGeneration",s.generation)
        val sealed=crypto.seal(associated,slot,mode.name)
        for(k in sealed.keys()) request.put(k,sealed.get(k))
        outbox.record(request)
        if (!allowed() || now()-before>=ticket.getLong("remainingMs")) { stopLocal(); reconcile(); return }
        val queued=checkNotNull(outbox.read())
        val response=call("publish-encrypted",*queued.keys().asSequence().map { it to queued.get(it) }.toList().toTypedArray()).getJSONObject("report")
        check(response.getString("sender")=="lab-$role" && response.getLong("deviceGeneration")==s.generation)
        outbox.acknowledge(request,response)
        sequence++
        if (!allowed()) { stopLocal(); reconcile(); return }
        val atAck = now()
        val remaining = minOf(response.getLong("remainingMs"), ticket.getLong("remainingMs")) - (atAck - before)
        if (remaining !in 1L..120_000L) { stopLocal(); reconcile(); return }
        map.acknowledged(slot, atAck - (120_000L - remaining))
        schedule = timing.acknowledged(atAck, mode)
        if (mode != SyntheticCadence.STILL) slot = (slot + 1) % 4
        message = "Connected · Sharing fictional reports"
    }

    /** Ambiguous response: discard rather than rebase or automatically restart. */
    fun closeKeys() { retireKeys(); map.clear() }

    fun failed() {
        stopLocal()
        confirmed = null
        message = if (scope != null) "Unavailable · Sharing off · Remote Stop pending"
            else "Unavailable · Sharing off"
    }
}
