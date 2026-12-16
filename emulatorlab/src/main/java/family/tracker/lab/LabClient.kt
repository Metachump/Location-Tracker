package family.tracker.lab

import android.os.SystemClock
import family.tracker.core.QueuedSyntheticReport
import family.tracker.core.SyntheticChallenge
import family.tracker.core.SyntheticReportId
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import java.util.UUID

internal data class Account(val uid: String, val authenticatedAt: Long)
internal data class Group(val id: String, val owner: String, val guest: String, val status: String) {
    fun peer(uid: String) = if (owner == uid) guest else owner
}
internal data class Share(val seq: Int, val slot: Int, val enabled: Boolean, val updatedAt: String, val version: String, val motion: String? = null)
private data class Receipt(
    val session: String, val enabled: Boolean, val sequence: Long, val slot: Int,
    val capturedWallMs: Long, val version: String
) {
    fun matches(report: QueuedSyntheticReport): Boolean = enabled &&
        session == report.id.session.toString() && sequence == report.id.sequence &&
        slot == report.slot && capturedWallMs == report.capturedWallMs
}
internal class LabError(val status: Int) : Exception("Emulator HTTP $status")

/** Emulator-only REST writes and explicit reads, using SDK-issued renewable ID tokens. */
internal class LabClient(private val sdk: LabSdk) : ReceiptTransport {
    var readAttempts = 0L
        private set
    var commitAttempts = 0L
        private set
    private val resource = "projects/demo-family-tracker/databases/(default)/documents"
    private val base = "http://10.0.2.2:8080/v1/$resource"
    private fun uid(value: String): String = value.also { require(it.matches(Regex("[A-Za-z0-9_-]{1,128}"))) }
    private fun groupId(value: String): String = value.also { require(it.matches(Regex("[a-f0-9-]{36}"))) }
    private fun groupName(id: String) = "$resource/groups/${groupId(id)}"
    private fun shareName(id: String, user: String) = "${groupName(id)}/testShares/${uid(user)}"
    private fun text(v: String) = JSONObject().put("stringValue", v)
    private fun integer(v: Int) = JSONObject().put("integerValue", v.toString())
    private fun fields(doc: JSONObject) = doc.getJSONObject("fields")
    private fun string(f: JSONObject, k: String) = f.getJSONObject(k).getString("stringValue")
    private fun number(f: JSONObject, k: String) = f.getJSONObject(k).getInt("integerValue")
    private fun request(address: String, actor: Account? = null, body: JSONObject? = null, allowed: () -> Boolean = { true }): JSONObject {
        val url = URL(address)
        check(url.protocol == "http" && url.host == "10.0.2.2" && url.port in listOf(8080,9099))
        if (actor != null) { if (body == null) readAttempts++ else commitAttempts++ }
        val conn = url.openConnection(Proxy.NO_PROXY) as HttpURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 5000; conn.readTimeout = 5000
            conn.useCaches = false
            actor?.let { conn.setRequestProperty("Authorization", "Bearer ${sdk.token(it.uid)}") }
            check(allowed()) { "Local authorization ended before send" }
            if (body != null) {
                conn.requestMethod = "POST"; conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val status = conn.responseCode
            if (status !in 200..299) throw LabError(status)
            return JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } finally { conn.disconnect() }
    }
    fun authenticate(email: String, password: String, register: Boolean): Account {
        require(email.matches(Regex("[a-z0-9._+-]+@example\\.test", RegexOption.IGNORE_CASE)) && password.length in 12..128)
        return Account(uid(sdk.authenticate(email,password,register)),SystemClock.elapsedRealtime())
    }
    private fun write(name: String, f: JSONObject) = JSONObject().put("update", JSONObject().put("name",name).put("fields",f))
    private fun serverTime(field: String) = JSONArray().put(JSONObject().put("fieldPath",field).put("setToServerValue","REQUEST_TIME"))
    private fun commit(actor: Account, w: JSONObject, allowed: () -> Boolean = { true }) = request("$base:commit",actor,JSONObject().put("writes",JSONArray().put(w)),allowed)
    fun invite(a: Account, peer: String): String {
        require(uid(peer) != a.uid)
        val id = UUID.randomUUID().toString()
        commit(a,write(groupName(id),JSONObject().put("ownerUid",text(a.uid)).put("inviteeUid",text(peer)).put("status",text("pending")))
            .put("updateTransforms",serverTime("createdAt")).put("currentDocument",JSONObject().put("exists",false)))
        return id
    }
    fun group(a: Account, id: String): Group {
        val f = fields(request("$base/groups/${groupId(id)}",a))
        return Group(id,uid(string(f,"ownerUid")),uid(string(f,"inviteeUid")),string(f,"status"))
    }
    fun status(a: Account, id: String, status: String) {
        require(status == "active" || status == "revoked")
        commit(a,write(groupName(id),JSONObject().put("status",text(status)))
            .put("updateMask",JSONObject().put("fieldPaths",JSONArray().put("status")))
            .put("currentDocument",JSONObject().put("exists",true)))
    }
    fun share(a: Account, id: String, user: String): Share? {
        val d = try { request("$base/groups/${groupId(id)}/testShares/${uid(user)}",a) }
        catch (e: LabError) { if(e.status == 404) return null else throw e }
        val f = fields(d)
        return Share(number(f,"seq"),number(f,"slot"),f.getJSONObject("enabled").getBoolean("booleanValue"),f.getJSONObject("updatedAt").getString("timestampValue"),d.getString("updateTime"), f.optJSONObject("motion")?.optString("stringValue"))
    }
    fun publish(a: Account, id: String, enabled: Boolean, slot: Int, previous: Share?, motion: String? = null, allowed: () -> Boolean = { true }) {
        require(slot in -1..3 && (enabled || slot == -1))
        val seq = (previous?.seq ?: 0) + 1
        require(seq > 0)
        val f = JSONObject().put("enabled",JSONObject().put("booleanValue",enabled)).put("seq",integer(seq)).put("slot",integer(slot))
        if (motion != null) f.put("motion", text(motion))
        val pre = if(previous==null) JSONObject().put("exists",false) else JSONObject().put("updateTime",previous.version)
        commit(a,write(shareName(id,a.uid),f).put("updateTransforms",serverTime("updatedAt")).put("currentDocument",pre),allowed)
    }

    private fun receiptName(id: String, user: String) = "${groupName(id)}/testOutbox/${uid(user)}"

    private fun challengeName(id: String, user: String) = "${groupName(id)}/testChallenges/${uid(user)}"

    fun challengePeer(a: Account, g: Group, nonce: UUID, allowed: () -> Boolean) {
        commit(a, write(challengeName(g.id, g.peer(a.uid)), JSONObject().put("nonce", text(nonce.toString())))
            .put("updateTransforms", serverTime("updatedAt")), allowed)
    }

    private fun challenge(a: Account, id: String, publisher: String, allowed: () -> Boolean) =
        request("$base/groups/${groupId(id)}/testChallenges/${uid(publisher)}", a, allowed = allowed)

    fun pendingChallenge(a: Account, g: Group, allowed: () -> Boolean): SyntheticChallenge {
        val doc = challenge(a, g.id, a.uid, allowed)
        val f = fields(doc)
        check(!f.has("seq") && allowed())
        return SyntheticChallenge(UUID.fromString(string(f, "nonce")), doc.getString("updateTime"))
    }

    fun proof(a: Account, id: String, publisher: String, nonce: UUID, allowed: () -> Boolean): SyntheticReportId {
        val f = fields(challenge(a, id, publisher, allowed))
        check(string(f, "nonce") == nonce.toString())
        return SyntheticReportId(UUID.fromString(string(f, "session")), number(f, "seq").toLong())
    }

    private fun receipt(a: Account, id: String, allowed: () -> Boolean): Receipt? {
        val doc = try {
            request("$base/groups/${groupId(id)}/testOutbox/${uid(a.uid)}", a, allowed = allowed)
        } catch (e: LabError) {
            if (e.status == 404) return null
            if (e.status == 403) throw ReceiptAccessDenied()
            throw e
        }
        val f = fields(doc)
        return Receipt(string(f, "session"), f.getJSONObject("enabled").getBoolean("booleanValue"),
            f.getJSONObject("seq").getLong("integerValue"), number(f, "slot"),
            f.getJSONObject("capturedWallMs").getLong("integerValue"), doc.getString("updateTime"))
    }

    override fun beginReceipt(a: Account, id: String, session: UUID, allowed: () -> Boolean) {
        val current = receipt(a, id, allowed)
        if (current != null) {
            if (!current.enabled) throw ReceiptClosed()
            check(current.session == session.toString())
            return
        }
        val f = JSONObject().put("session", text(session.toString()))
            .put("enabled", JSONObject().put("booleanValue", true)).put("seq", integer(0))
            .put("slot", integer(-1)).put("capturedWallMs", integer(0))
        commit(a, write(receiptName(id, a.uid), f).put("updateTransforms", serverTime("updatedAt"))
            .put("currentDocument", JSONObject().put("exists", false)), allowed)
    }

    /** Returns true for a duplicate confirmation, false for a new write. */
    override fun sendReceipt(a: Account, id: String, report: QueuedSyntheticReport, allowed: () -> Boolean): Boolean {
        val current = checkNotNull(receipt(a, id, allowed))
        check(current.enabled && current.session == report.id.session.toString())
        if (current.matches(report)) {
            report.challenge?.let { check(proof(a, id, a.uid, it.nonce, allowed) == report.id) }
            return true
        }
        check(report.id.sequence == current.sequence + 1)
        val f = JSONObject().put("session", text(report.id.session.toString()))
            .put("enabled", JSONObject().put("booleanValue", true))
            .put("seq", JSONObject().put("integerValue", report.id.sequence.toString()))
            .put("slot", integer(report.slot))
            .put("capturedWallMs", JSONObject().put("integerValue", report.capturedWallMs.toString()))
        val update = write(receiptName(id, a.uid), f).put("updateTransforms", serverTime("updatedAt"))
            .put("currentDocument", JSONObject().put("updateTime", current.version))
        val challenge = report.challenge
        if (challenge == null) {
            commit(a, update, allowed)
        } else {
            val binding = JSONObject().put("nonce", text(challenge.nonce.toString()))
                .put("session", text(current.session)).put("seq", f.getJSONObject("seq"))
            val answer = write(challengeName(id, a.uid), binding)
                .put("updateMask", JSONObject().put("fieldPaths", JSONArray(listOf("nonce", "session", "seq"))))
                .put("currentDocument", JSONObject().put("updateTime", challenge.version))
            request("$base:commit", a, JSONObject().put("writes", JSONArray().put(update).put(answer)), allowed)
        }
        return false
    }

    override fun revokeReceipt(a: Account, id: String, session: UUID, allowed: () -> Boolean) {
        val f = JSONObject().put("session", text(session.toString()))
            .put("enabled", JSONObject().put("booleanValue", false))
            .put("slot", integer(-1)).put("capturedWallMs", integer(0))
        try {
            commit(a, write(receiptName(id, a.uid), f)
                .put("updateMask", JSONObject().put("fieldPaths", JSONArray(listOf(
                    "session", "enabled", "slot", "capturedWallMs"
                )))).put("updateTransforms", serverTime("updatedAt"))
                .put("currentDocument", JSONObject().put("exists", true)), allowed)
        } catch (e: Exception) {
            val current = receipt(a, id, allowed) ?: throw e
            if (current.enabled || current.session != session.toString()) throw e
        }
    }
}
