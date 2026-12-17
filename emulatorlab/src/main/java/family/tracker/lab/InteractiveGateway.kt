package family.tracker.lab

import android.util.Base64
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.KeyStore
import java.security.KeyPair
import java.io.IOException

private const val BASE = "http://10.0.2.2:8787"
private val B64 = Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
private fun encode(value: ByteArray) = Base64.encodeToString(value, B64)
private fun obj(vararg fields: Pair<String, Any>) = JSONObject().apply { fields.forEach { (k, v) -> put(k, v) } }

internal class InteractiveGateway(private val token: String, private val alias: String, create: Boolean) {
    private val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private val key: KeyPair
    init {
        if (create) {
            check(!store.containsAlias(alias))
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").apply {
                initialize(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
                    .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                    .setDigests(KeyProperties.DIGEST_SHA256).build())
            }.generateKeyPair()
        }
        val entry = store.getEntry(alias, null) as KeyStore.PrivateKeyEntry
        key = KeyPair(entry.certificate.publicKey, entry.privateKey)
        check(key.private.encoded == null)
    }

    fun deleteKey() { store.deleteEntry(alias) }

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
            if (connection.responseCode == 503) throw IOException("Synthetic transport unavailable")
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

