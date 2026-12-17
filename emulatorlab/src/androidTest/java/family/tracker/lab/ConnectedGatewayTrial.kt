package family.tracker.lab

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.util.Base64
import family.tracker.core.LabMap
import family.tracker.core.PreviewMember
import family.tracker.core.SyntheticCaptureClock
import family.tracker.core.SyntheticChallenge
import family.tracker.core.SyntheticOutbox
import family.tracker.core.labPointNumber
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.UUID

private const val BASE = "http://10.0.2.2:8787"
private val B64 = Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
private fun encode(value: ByteArray) = Base64.encodeToString(value, B64)
private fun obj(vararg fields: Pair<String, Any>) = JSONObject().apply { fields.forEach { (k, v) -> put(k, v) } }

private class TrialGateway(private val token: String) {
    private val key = KeyPairGenerator.getInstance("EC").apply {
        initialize(ECGenParameterSpec("secp256r1"))
    }.generateKeyPair()

    private fun post(path: String, body: JSONObject): JSONObject? {
        check(path == "/challenge" || path == "/execute")
        val connection = URL(BASE + path).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            if (connection.responseCode == 403) return null
            check(connection.responseCode == 200)
            return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally { connection.disconnect() }
    }

    fun call(operation: String, generation: Long = 1L, vararg fields: Pair<String, Any>): JSONObject? {
        val request = obj("operation" to operation, "generation" to generation, *fields)
        val challenge = post("/challenge", obj("request" to request)) ?: return null
        val proof = Signature.getInstance("SHA256withECDSA").apply {
            initSign(key.private)
            update(Base64.decode(challenge.getString("message"), B64))
        }.sign()
        return post("/execute", obj("request" to request, "nonce" to challenge.getString("nonce"),
            "signature" to encode(proof)))
    }
    fun enroll() = checkNotNull(call("enroll", 0, "publicKey" to encode(key.public.encoded)))
}

/** Scripted consent and fictional capture only. No GPS, real credentials or production endpoint. */
internal fun Instrumentation.connectedGatewayTrial(args: Bundle) {
    val role = args.getString("role").orEmpty()
    var stage = "setup"
    var activity: GatewayMapTrialActivity? = null
    try {
        check(role == "alice" || role == "bob")
        check(Build.HARDWARE == "ranchu" || Build.FINGERPRINT.startsWith("generic") || Build.MODEL.contains("sdk_gphone"))
        val location = targetContext.getSystemService(LocationManager::class.java)
        check(!location.isLocationEnabled)
        val token = args.getString("credential").orEmpty()
        check(token.matches(Regex("[A-Za-z0-9_-]{43}")))
        val gateway = TrialGateway(token)
        check(gateway.enroll().getLong("generation") == 1L)
        val screen = startActivitySync(Intent(targetContext, GatewayMapTrialActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as GatewayMapTrialActivity
        activity = screen
        val map = LabMap()
        val work = File(targetContext.cacheDir, "gateway-trial-" + UUID.randomUUID())
        check(work.mkdir())
        val outbox = SyntheticOutbox(File(work, "journal").toPath())
        val boot = Settings.Global.getInt(targetContext.contentResolver, Settings.Global.BOOT_COUNT)
        fun now() = SystemClock.elapsedRealtime()
        fun await(name: String, action: () -> Boolean) {
            stage = name
            val until = now() + 45_000
            while (now() < until) {
                check(!screen.stopped)
                if (action()) return
                SystemClock.sleep(300)
            }
            error("Timeout")
        }
        fun render(sharing: Boolean) {
            val rows = map.readings(now())
            runOnMainSync {
                screen.render(rows, sharing)
                check(screen.displayedRows() == rows)
            }
        }

        var pair = ""
        if (role == "alice") {
            await("invite") {
                val status = checkNotNull(gateway.call("status"))
                val invitation = gateway.call("invite", 1, "peer" to "lab-bob", "revision" to status.getLong("revision"))
                if (invitation != null) pair = invitation.getString("pair")
                pair.isNotEmpty()
            }
        } else {
            await("receive invitation") {
                val p = checkNotNull(gateway.call("status")).optJSONObject("pair")
                if (p?.optString("status") == "pending") pair = p.getString("id")
                pair.isNotEmpty()
            }
            checkNotNull(gateway.call("accept", 1, "pair" to pair))
        }
        await("pair accepted") {
            checkNotNull(gateway.call("status")).optJSONObject("pair")?.optString("status") == "active"
        }
        check(!checkNotNull(gateway.call("status")).getJSONObject("pair").getBoolean("enabled"))
        stage = "explicit start"
        val session = checkNotNull(gateway.call("start", 1, "pair" to pair, "session" to 0)).getLong("session")
        val journalSession = outbox.begin()
        fun publish(slot: Int, motion: String, expected: Long) {
            stage = "capture and publish"
            val before = now()
            val ticket = checkNotNull(gateway.call("capture", 1, "pair" to pair, "session" to session))
            val capture = ticket.getString("capture")
            val report = checkNotNull(outbox.enqueue(journalSession, slot, 1000L,
                SyntheticCaptureClock(boot, now()), SyntheticChallenge(UUID.fromString(capture), "gateway")))
            check(report.id.sequence == expected)
            check(report.isFreshAt(SyntheticCaptureClock(boot, now())))
            fun send() = checkNotNull(gateway.call("publish", 1, "pair" to pair, "session" to session,
                "sequence" to report.id.sequence, "capture" to capture, "slot" to report.slot, "motion" to motion))
            val first = send()
            check(!first.getBoolean("duplicate"))
            // Simulate lost acknowledgment: retain the journal until a fresh signed retry confirms.
            val retry = send()
            check(retry.getBoolean("duplicate"))
            val accepted = first.getJSONObject("report")
            val repeated = retry.getJSONObject("report")
            check(accepted.getLong("acceptedAt") == repeated.getLong("acceptedAt"))
            check(accepted.getLong("capturedFrom") == repeated.getLong("capturedFrom"))
            check(repeated.getLong("sequence") == report.id.sequence && repeated.getString("capture") == capture)
            check(outbox.acknowledge(report.id))
            val observed = now()
            val remaining = minOf(repeated.getLong("remainingMs") - (observed - before), ticket.getLong("remainingMs") - (observed - before))
            check(remaining > 0)
            map.acknowledged(slot, observed - (120_000L - remaining))
            render(true)
        }
        fun observe(expected: Long, slot: Int) {
            await("peer sequence $expected") {
                val before = now()
                val r = checkNotNull(gateway.call("read", 1, "pair" to pair)).optJSONObject("report")
                if (r == null || r.getLong("sequence") < expected) return@await false
                check(r.getLong("sequence") == expected && r.getInt("slot") == slot)
                val received = now()
                val remaining = r.getLong("remainingMs") - (received - before)
                check(remaining > 0)
                val age = 120_000L - remaining
                map.peer(r.getLong("slot"), received, 200_000L, 200_000L - age, false, false,
                    sequence = expected, motion = r.getString("motion"),
                    source = pair to (r.getLong("deviceGeneration").toString() + ":" + r.getLong("session")))
                render(true)
                val rows = map.readings(now())
                check(rows.size == 2)
                check(labPointNumber(rows.single { it.marker.member == PreviewMember.B }.marker) == slot + 1)
                true
            }
        }

        val local = if (role == "alice") 0 else 2
        val peer = if (role == "alice") 2 else 0
        SystemClock.sleep(5200)
        publish(local, "WALKING", 1)
        observe(1, peer)
        File(targetContext.cacheDir, "gateway-first").writeText("ready")
        await("both saw first report") { File(targetContext.cacheDir, "gateway-second-go").exists() }
        SystemClock.sleep(5200)
        publish(local + 1, "DRIVING", 2)
        observe(2, peer + 1)
        File(targetContext.cacheDir, "gateway-mapped").writeText("ready")
        if (role == "alice") {
            await("partner observed") { File(targetContext.cacheDir, "gateway-proceed").exists() }
            stage = "local stop and remote confirmation"
            check(outbox.revoke(journalSession))
            map.clear()
            render(false)
            check(outbox.pendingFor(journalSession) == null && outbox.pendingRevocation() == journalSession)
            check(checkNotNull(gateway.call("stop", 1, "pair" to pair, "session" to session)).getBoolean("stopped"))
            check(outbox.acknowledgeRevocation(journalSession))
        } else {
            await("remote stop") {
                val r = checkNotNull(gateway.call("read", 1, "pair" to pair)).optJSONObject("report")
                if (r != null) return@await false
                map.hidePeer()
                render(true)
                check(map.readings(now()).none { it.marker.member == PreviewMember.B })
                true
            }
            check(outbox.revoke(journalSession))
            check(checkNotNull(gateway.call("stop", 1, "pair" to pair, "session" to session)).getBoolean("stopped"))
            check(outbox.acknowledgeRevocation(journalSession))
        }
        map.clear()
        render(false)
        check(!location.isLocationEnabled)
        work.deleteRecursively()
        runOnMainSync { screen.finish() }
        finish(Activity.RESULT_OK, Bundle().apply { putString("connected_gateway", "PASS $role") })
    } catch (failure: Throwable) {
        activity?.let { runOnMainSync { it.finish() } }
        finish(Activity.RESULT_CANCELED, Bundle().apply {
            putString("connected_gateway", "FAIL $role at $stage (" + failure.javaClass.simpleName + ")")
        })
    }
}
