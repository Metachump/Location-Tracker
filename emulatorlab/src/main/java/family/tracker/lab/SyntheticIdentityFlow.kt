package family.tracker.lab

import android.content.Context
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.AtomicFile
import family.tracker.core.IdentityPresentation
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/** Explicitly fictional, offline, same-app authority; never an account verifier or sharing grant. */
internal class SyntheticIdentityFlow private constructor(
    private val context: Context,
    val run: String,
    val role: IdentityPresentation.Role,
    private val authority: SyntheticIdentityKey,
    private val device: SyntheticIdentityKey,
    private val file: File,
    enrolled: Boolean,
) {
    val authorityFingerprint = authority.fingerprint
    val deviceFingerprint = device.fingerprint
    val scope = scopeFor(run, role, authority)
    private var committed = enrolled
    private var reviewed = false
    private var signedIn = false
    private var attempt: Attempt? = null

    private class Attempt(val ticket: String, val nonce: String, val message: String,
                          val permit: String?, val presentation: IdentityPresentation,
                          val enrollment: Boolean)

    @Synchronized fun isEnrolled() = committed
    @Synchronized fun isSignedIn() = signedIn

    /** The operator/owner must independently compare all four fields. No inferred approval. */
    @Synchronized fun review(ownerRole: IdentityPresentation.Role, reviewedScope: String,
                             authorityPin: String, devicePin: String) {
        check(offline(context) && !committed && attempt == null)
        reviewed = false
        verifyCurrentPins()
        check(role == ownerRole && scope == reviewedScope &&
            authorityFingerprint == authorityPin && deviceFingerprint == devicePin)
        reviewed = true
    }

    /** One explicit attempt; no permit issuance before successful review. */
    @Synchronized fun begin(): String {
        check(offline(context) && attempt == null && !signedIn)
        verifyCurrentPins()
        val enrollment = !committed
        if (enrollment) {
            check(reviewed && !hasRecord(file))
            reviewed = false
        } else {
            check(readReceipt(file, run, role, authority) == deviceFingerprint)
        }
        val presentation = if (enrollment)
            IdentityPresentation.enroll(role, scope, authority.publicKey, device.publicKey)
        else IdentityPresentation.renew(1, deviceFingerprint, device.publicKey)
        val now = System.currentTimeMillis()
        val expires = now + 30_000
        val nonce = randomId()
        val purpose = if (enrollment) "enroll" else "renew"
        val generation = if (enrollment) 0 else 1
        val message = encode(json("family-tracker-local-identity-v1", nonce, purpose, generation,
            deviceFingerprint, expires))
        val permit = if (enrollment) {
            val body = json("family-tracker-independent-enrollment-v1", scope, randomId(),
                "lab-${roleName(role)}", deviceFingerprint, "enroll", 0, now, now + 60_000)
            encode(body) + "." + encode(authority.sign(body))
        } else null
        check(presentation.acceptChallenge(nonce, message, expires, now, SystemClock.elapsedRealtime()) == nonce)
        val ticket = randomId()
        attempt = Attempt(ticket, nonce, message, permit, presentation, enrollment)
        return ticket
    }

    /** A simulated foreground presenter callback. A stale ticket does not affect a newer attempt. */
    @Synchronized fun complete(ticket: String, token: String = FICTIONAL_TOKEN) {
        val active = checkNotNull(attempt)
        check(ticket == active.ticket)
        attempt = null
        signedIn = false
        try {
            check(offline(context) && token == FICTIONAL_TOKEN)
            verifyCurrentPins()
            val result = JSONObject(active.presentation.complete(token, active.permit,
                System.currentTimeMillis(), SystemClock.elapsedRealtime(), device).wireJson())
            // Independent fictional authority checks the exact exchange, not just the client result.
            check(result.length() == (if (active.enrollment) 4 else 3))
            check(result.getString("nonce") == active.nonce && result.getString("idToken") == FICTIONAL_TOKEN)
            if (active.enrollment) check(result.getString("enrollmentApproval") == active.permit)
            else check(!result.has("enrollmentApproval"))
            val proof = if (active.permit != null)
                json(active.message, hash(token.toByteArray()), hash(active.permit.toByteArray()))
            else json(active.message, hash(token.toByteArray()))
            check(verify(device.publicKey, proof, decode(result.getString("signature"), 80)))
            check(offline(context))
            verifyCurrentPins()
            if (active.enrollment) {
                check(!committed && !hasRecord(file))
                // Simulated authoritative commit receipt, bound to the exact reviewed role/pins.
                // Only this signed public metadata is persisted. No grant, token or permit.
                val body = receiptBody(run, role, authority, deviceFingerprint)
                val record = encode(body) + "." + encode(authority.sign(body))
                writeRecord(file, record)
                check(readReceipt(file, run, role, authority) == deviceFingerprint)
                committed = true
            } else {
                check(readReceipt(file, run, role, authority) == deviceFingerprint)
            }
            signedIn = true
        } finally {
            active.presentation.cancel()
        }
    }

    private fun verifyCurrentPins() {
        val anchor = SyntheticIdentityKey.openFixtureAuthority(run, role)
        check(anchor.publicKey == authority.publicKey && anchor.fingerprint == authorityFingerprint)
        val key = SyntheticIdentityKey.openExisting(run, role, deviceFingerprint)
        check(key.publicKey == device.publicKey)
    }

    /** Pause/Stop/background invalidates review, in-flight callback and signed-in UI state. */
    @Synchronized fun cancel() {
        reviewed = false
        signedIn = false
        attempt?.presentation?.cancel()
        attempt = null
    }

    companion object {
        private const val FICTIONAL_TOKEN = "ZmljdGlvbmFs.dW52ZXJpZmllZA.c3ludGhldGlj"
        private val random = SecureRandom()

        fun offline(context: Context): Boolean =
            context.packageName == "family.tracker.lab" &&
                (Build.HARDWARE == "ranchu" || Build.FINGERPRINT.startsWith("generic") ||
                    Build.MODEL.contains("sdk_gphone")) &&
                context.getSystemService(LocationManager::class.java)?.isLocationEnabled == false &&
                Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1

        // UI and instrumented tests select a known fictional run/role, never a real account ID.
        internal fun metadataFile(context: Context, run: String, role: IdentityPresentation.Role): File {
            require(run.matches(Regex("[a-f0-9]{32}")))
            return File(context.noBackupFilesDir, "fictional-identity-v1-$run-${roleName(role)}")
        }

        @Synchronized fun create(context: Context, run: String, role: IdentityPresentation.Role): SyntheticIdentityFlow {
            check(offline(context))
            val file = metadataFile(context, run, role)
            check(!hasRecord(file))
            // Neither partially created alias nor interrupted metadata may be silently repaired.
            val authority = SyntheticIdentityKey.createFixtureAuthority(run, role)
            val device = SyntheticIdentityKey.createForEnrollment(run, role)
            check(authority.fingerprint != device.fingerprint)
            return SyntheticIdentityFlow(context.applicationContext, run, role, authority, device, file, false)
        }

        @Synchronized fun reopen(context: Context, run: String, role: IdentityPresentation.Role): SyntheticIdentityFlow {
            check(offline(context))
            val file = metadataFile(context, run, role)
            // Anchor is selected by run/role-specific Keystore alias, not the record's contents.
            val authority = SyntheticIdentityKey.openFixtureAuthority(run, role)
            val fingerprint = readReceipt(file, run, role, authority)
            val device = SyntheticIdentityKey.openExisting(run, role, fingerprint)
            check(authority.fingerprint != fingerprint)
            return SyntheticIdentityFlow(context.applicationContext, run, role, authority, device, file, true)
        }

        private fun roleName(role: IdentityPresentation.Role) = role.name.lowercase(java.util.Locale.ROOT)
        private fun json(vararg values: Any): ByteArray = JSONArray(values.toList()).toString().toByteArray(Charsets.UTF_8)
        private fun encode(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        private fun hash(bytes: ByteArray) = encode(MessageDigest.getInstance("SHA-256").digest(bytes))
        private fun randomId() = encode(ByteArray(32).also { random.nextBytes(it) })
        private fun decode(s: String, max: Int): ByteArray {
            check(s.length in 1..(max * 2) && s.matches(Regex("[A-Za-z0-9_-]+")))
            return Base64.getUrlDecoder().decode(s).also { check(it.size in 1..max && encode(it) == s) }
        }

        private fun scopeFor(run: String, role: IdentityPresentation.Role, authority: SyntheticIdentityKey) =
            hash(json("family-tracker-fictional-registry-v1", run, roleName(role), authority.publicKey))

        private fun receiptBody(run: String, role: IdentityPresentation.Role, authority: SyntheticIdentityKey,
                                fingerprint: String): ByteArray =
            json("family-tracker-fictional-committed-v1", run, roleName(role),
                scopeFor(run, role, authority), authority.fingerprint, fingerprint, 1)

        private fun verify(publicKey: String, body: ByteArray, signature: ByteArray): Boolean {
            val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(decode(publicKey, 256)))
            return Signature.getInstance("SHA256withECDSA").run {
                initVerify(key)
                update(body)
                verify(signature)
            }
        }

        private fun hasRecord(file: File): Boolean =
            file.exists() || File(file.path + ".new").exists() || File(file.path + ".bak").exists()

        private fun writeRecord(file: File, record: String) {
            val atomic = AtomicFile(file)
            val output = atomic.startWrite()
            try {
                output.write(record.toByteArray(Charsets.US_ASCII))
                atomic.finishWrite(output)
            } catch (failure: Exception) {
                atomic.failWrite(output)
                throw failure
            }
        }

        private fun readReceipt(file: File, run: String, role: IdentityPresentation.Role,
                                authority: SyntheticIdentityKey): String {
            // Bounded read; reject any malformed, substituted, uncommitted or wrong-scope metadata.
            // Do not roll back to an old backup or promote a partial write.
            check(file.isFile && !File(file.path + ".new").exists() && !File(file.path + ".bak").exists())
            val bytes = AtomicFile(file).openRead().use { input ->
                val buffer = ByteArray(4097)
                var count = 0
                while (count < buffer.size) {
                    val n = input.read(buffer, count, buffer.size - count)
                    if (n < 0) break
                    check(n > 0)
                    count += n
                }
                check(count in 1..4096)
                buffer.copyOf(count)
            }
            val pieces = bytes.toString(Charsets.US_ASCII).split('.')
            check(pieces.size == 2)
            val body = decode(pieces[0], 1024)
            check(verify(authority.publicKey, body, decode(pieces[1], 80)))
            val fields = JSONArray(body.toString(Charsets.UTF_8))
            check(fields.length() == 7)
            val fingerprint = fields.getString(5)
            check(decode(fingerprint, 32).size == 32)
            check(body.contentEquals(receiptBody(run, role, authority, fingerprint)))
            return fingerprint
        }
    }
}
