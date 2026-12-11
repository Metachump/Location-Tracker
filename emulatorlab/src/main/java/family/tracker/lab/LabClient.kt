package family.tracker.lab

import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import java.util.UUID

internal data class Account(val uid: String, val token: String, val authenticatedAt: Long)
internal data class Group(val id: String, val owner: String, val guest: String, val status: String) {
    fun peer(uid: String) = if (owner == uid) guest else owner
}
internal data class Share(val seq: Int, val slot: Int, val enabled: Boolean, val updatedAt: String, val version: String)
internal class LabError(val status: Int) : Exception("Emulator HTTP $status")

/** Separate emulator-only REST client. No Firebase SDK, device sensors or arbitrary server URL. */
internal class LabClient {
    var readAttempts = 0L
        private set
    var commitAttempts = 0L
        private set
    private val resource = "projects/demo-family-tracker/databases/(default)/documents"
    private val base = "http://10.0.2.2:8080/v1/$resource"
    private val auth = "http://10.0.2.2:9099/identitytoolkit.googleapis.com/v1/accounts:"
    private fun uid(value: String): String = value.also { require(it.matches(Regex("[A-Za-z0-9_-]{1,128}"))) }
    private fun groupId(value: String): String = value.also { require(it.matches(Regex("[a-f0-9-]{36}"))) }
    private fun groupName(id: String) = "$resource/groups/${groupId(id)}"
    private fun shareName(id: String, user: String) = "${groupName(id)}/testShares/${uid(user)}"
    private fun text(v: String) = JSONObject().put("stringValue", v)
    private fun integer(v: Int) = JSONObject().put("integerValue", v.toString())
    private fun fields(doc: JSONObject) = doc.getJSONObject("fields")
    private fun string(f: JSONObject, k: String) = f.getJSONObject(k).getString("stringValue")
    private fun number(f: JSONObject, k: String) = f.getJSONObject(k).getInt("integerValue")
    private fun request(address: String, actor: Account? = null, body: JSONObject? = null): JSONObject {
        val url = URL(address)
        check(url.protocol == "http" && url.host == "10.0.2.2" && url.port in listOf(8080,9099))
        if (actor != null) { if (body == null) readAttempts++ else commitAttempts++ }
        val conn = url.openConnection(Proxy.NO_PROXY) as HttpURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 5000; conn.readTimeout = 5000
            conn.useCaches = false
            actor?.let { conn.setRequestProperty("Authorization", "Bearer ${it.token}") }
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
        val action = if (register) "signUp" else "signInWithPassword"
        val r = request("$auth$action?key=emulator-only", body=JSONObject().put("email",email).put("password",password).put("returnSecureToken",true))
        return Account(uid(r.getString("localId")), r.getString("idToken"), SystemClock.elapsedRealtime())
    }
    private fun write(name: String, f: JSONObject) = JSONObject().put("update", JSONObject().put("name",name).put("fields",f))
    private fun serverTime(field: String) = JSONArray().put(JSONObject().put("fieldPath",field).put("setToServerValue","REQUEST_TIME"))
    private fun commit(actor: Account, w: JSONObject) = request("$base:commit",actor,JSONObject().put("writes",JSONArray().put(w)))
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
        return Share(number(f,"seq"),number(f,"slot"),f.getJSONObject("enabled").getBoolean("booleanValue"),f.getJSONObject("updatedAt").getString("timestampValue"),d.getString("updateTime"))
    }
    fun publish(a: Account, id: String, enabled: Boolean, slot: Int, previous: Share?) {
        require(slot in -1..3 && (enabled || slot == -1))
        val seq = (previous?.seq ?: 0) + 1
        require(seq > 0)
        val f = JSONObject().put("enabled",JSONObject().put("booleanValue",enabled)).put("seq",integer(seq)).put("slot",integer(slot))
        val pre = if(previous==null) JSONObject().put("exists",false) else JSONObject().put("updateTime",previous.version)
        commit(a,write(shareName(id,a.uid),f).put("updateTransforms",serverTime("updatedAt")).put("currentDocument",pre))
    }
}
