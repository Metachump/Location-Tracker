package family.tracker.lab

import android.content.Context
import android.location.LocationManager
import android.os.Build
import android.provider.Settings
import family.tracker.core.IdentityPresentation
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

private const val FIXTURE_TOKEN = "ZmljdGlvbmFs.dW52ZXJpZmllZA.c3ludGhldGlj"
private const val FIXTURE_NOW = 1_800_000_000_000L
private val identityRole = IdentityPresentation.Role.ALICE
private val otherRole = IdentityPresentation.Role.BOB

/** Only a disposable public fingerprint survives each force-stop; no token, permit or location. */
internal fun identityKeyTrial(context: Context, run: String, phase: String) {
    check(context.packageName == "family.tracker.lab")
    check(Build.HARDWARE == "ranchu" || Build.FINGERPRINT.startsWith("generic") ||
        Build.MODEL.contains("sdk_gphone"))
    check(!checkNotNull(context.getSystemService(LocationManager::class.java)).isLocationEnabled)
    check(Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON) == 1)
    val fixture = File(context.cacheDir, "identity-key-$run")
    val alias = SyntheticIdentityKey.aliasFor(run, identityRole)
    val otherAlias = SyntheticIdentityKey.aliasFor(run, otherRole)
    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    val wrongPin = hash("fictional different fingerprint".toByteArray())
    when (phase) {
        "identity-key-create" -> {
            check(!fixture.exists() && !store.containsAlias(alias) && !store.containsAlias(otherAlias))
            check(runCatching { SyntheticIdentityKey.createForEnrollment("invalid", identityRole) }.isFailure)
            check(runCatching { SyntheticIdentityKey.openExisting(run, identityRole, wrongPin) }.isFailure)
            val key = SyntheticIdentityKey.createForEnrollment(run, identityRole)
            check(key.fingerprint == hash(decode(key.publicKey)))
            check(runCatching { SyntheticIdentityKey.createForEnrollment(run, identityRole) }.isFailure)
            check(runCatching { SyntheticIdentityKey.openExisting(run, identityRole, wrongPin) }.isFailure)
            check(runCatching { SyntheticIdentityKey.openExisting(run, otherRole, key.fingerprint) }.isFailure)
            check(!store.containsAlias(otherAlias))
            val reopened = SyntheticIdentityKey.openExisting(run, identityRole, key.fingerprint)
            check(reopened.publicKey == key.publicKey)
            val admin = KeyPairGenerator.getInstance("EC").apply {
                initialize(ECGenParameterSpec("secp256r1"))
            }.generateKeyPair()
            val scope = hash("fictional registry scope".toByteArray())
            val presentation = IdentityPresentation.enroll(identityRole, scope, encode(admin.public.encoded), key.publicKey)
            val request = JSONObject(presentation.initialRequestJson())
            check(request.length() == 4 && request.getString("role") == "alice" &&
                request.getString("purpose") == "enroll" && request.getLong("generation") == 0L &&
                request.getString("publicKey") == key.publicKey)
            check(presentation.fingerprint() == key.fingerprint)
            val permitBody = json("family-tracker-independent-enrollment-v1", scope,
                hash("fictional approval".toByteArray()), "lab-alice", key.fingerprint,
                "enroll", 0, FIXTURE_NOW - 1000, FIXTURE_NOW + 60_000).toByteArray()
            val permitSignature = Signature.getInstance("SHA256withECDSA").run {
                initSign(admin.private)
                update(permitBody)
                sign()
            }
            val permit = encode(permitBody) + "." + encode(permitSignature)
            exchange(presentation, reopened, "enroll", 0L, permit)
            check(fixture.createNewFile())
            fixture.writeText(key.fingerprint)
        }
        "identity-key-reopen" -> {
            val expected = fixture.readText()
            val key = SyntheticIdentityKey.openExisting(run, identityRole, expected)
            check(key.fingerprint == expected && key.fingerprint == hash(decode(key.publicKey)))
            check(runCatching { SyntheticIdentityKey.openExisting(run, identityRole, wrongPin) }.isFailure)
            val renewal = IdentityPresentation.renew(1L, expected, key.publicKey)
            exchange(renewal, key, "renew", 1L, null)
            // Deletion is a test-only simulation of a missing key, not a recovery/rotation API.
            store.deleteEntry(alias)
            check(!store.containsAlias(alias))
            check(runCatching { key.sign("fictional proof".toByteArray()) }.isFailure)
            check(runCatching { SyntheticIdentityKey.openExisting(run, identityRole, expected) }.isFailure)
        }
        "identity-key-absent" -> {
            val expected = fixture.readText()
            check(!store.containsAlias(alias) && !store.containsAlias(otherAlias))
            check(runCatching { SyntheticIdentityKey.openExisting(run, identityRole, expected) }.isFailure)
            check(!store.containsAlias(alias))
            check(fixture.delete())
        }
        else -> error("Unknown identity key phase")
    }
}

private fun exchange(presentation: IdentityPresentation, key: SyntheticIdentityKey, purpose: String,
                     generation: Long, permit: String?) {
    val begin = JSONObject(presentation.beginRequestJson())
    check(begin.length() == 3 && begin.getString("purpose") == purpose &&
        begin.getLong("generation") == generation && begin.getString("publicKey") == key.publicKey)
    val nonce = hash("fictional challenge $purpose".toByteArray())
    val expires = FIXTURE_NOW + 30_000
    val message = encode(json("family-tracker-local-identity-v1", nonce, purpose, generation,
        key.fingerprint, expires).toByteArray())
    check(presentation.acceptChallenge(nonce, message, expires, FIXTURE_NOW, 1000L) == nonce)
    val result = JSONObject(presentation.complete(FIXTURE_TOKEN, permit, FIXTURE_NOW + 1, 1001L, key).wireJson())
    check(result.length() == (if (permit == null) 3 else 4))
    check(result.getString("nonce") == nonce && result.getString("idToken") == FIXTURE_TOKEN)
    if (permit != null) check(result.getString("enrollmentApproval") == permit)
    else check(!result.has("enrollmentApproval"))
    val proof = if (permit == null) json(message, hash(FIXTURE_TOKEN.toByteArray()))
        else json(message, hash(FIXTURE_TOKEN.toByteArray()), hash(permit.toByteArray()))
    val publicKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(decode(key.publicKey)))
    check(Signature.getInstance("SHA256withECDSA").run {
        initVerify(publicKey)
        update(proof.toByteArray())
        verify(decode(result.getString("signature")))
    })
    check(runCatching { presentation.complete(FIXTURE_TOKEN, permit, FIXTURE_NOW + 2, 1002L, key) }.isFailure)
}

private fun json(vararg values: Any): String = JSONArray(values.toList()).toString()
private fun encode(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
private fun decode(value: String): ByteArray = Base64.getUrlDecoder().decode(value)
private fun hash(bytes: ByteArray): String = encode(MessageDigest.getInstance("SHA-256").digest(bytes))
