package family.tracker.lab

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Ephemeral fictional payload keys, separate from the enrolled signing key. Never backed up. */
internal class AndroidFictionalEncryption(
    private val account: String,
    initialKey: java.security.KeyPair = KeyPairGenerator.getInstance("XDH").generateKeyPair()
) : AutoCloseable {
    private companion object {
        const val VERSION = "family-tracker-fictional-e2e-v1"
        val flags = Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        val motions = listOf("STILL", "WALKING", "DRIVING")
        val uuid = Regex("[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}")
        fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, flags)
        fun decode(value: String, size: Int): ByteArray {
            require(value.matches(Regex("[A-Za-z0-9_-]+")))
            return Base64.decode(value, flags).also { require(it.size == size && encode(it) == value) }
        }
        fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
        fun json(vararg fields: Any) = JSONArray(fields.toList()).toString().toByteArray(Charsets.UTF_8)
        fun hmac(key: ByteArray, bytes: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256")); doFinal(bytes)
        }
    }
    private var key: java.security.KeyPair? = initialKey
    private var closed = false
    private var pair: String? = null
    private var peer: String? = null
    private var peerGeneration = 0L
    private var sendKey: ByteArray? = null
    private var receiveKey: ByteArray? = null
    var keyId: String? = null
        private set
    private var lastSent = 0L to 0L
    private var lastReceived = 0L to 0L
    val publicKey: String
        get() { check(!closed); return encode(checkNotNull(key).public.encoded).also { decode(it, 44) } }

    private data class Member(val account: String, val generation: Long, val key: String)
    private fun members(data: JSONArray): List<Member> {
        require(data.length() == 2)
        val result = (0..1).map {
            val v = data.getJSONObject(it)
            Member(v.getString("account"), v.getLong("generation"), v.getString("key"))
        }.sortedBy { it.account }
        require(result.map { it.account }.toSet() == setOf("lab-alice", "lab-bob"))
        require(result.all { it.generation in 1..Int.MAX_VALUE.toLong() })
        require(result[0].key != result[1].key)
        result.forEach { decode(it.key, 44) }
        val own = result.single { it.account == account }
        require(own.generation == 1L && own.key == publicKey)
        return result
    }
    private fun transcript(id: String, members: List<Member>): ByteArray {
        require(uuid.matches(id))
        return json(VERSION, id, JSONArray(members.map { JSONArray(listOf(it.account, it.generation, it.key)) }))
    }
    fun fingerprint(id: String, data: JSONArray): String =
        hash(transcript(id, members(data))).joinToString("") { "%02x".format(it) }

    fun verify(id: String, data: JSONArray, independentlyCompared: String): String {
        check(!closed && keyId == null)
        val ordered = members(data)
        val digest = fingerprint(id, data)
        require(independentlyCompared.matches(Regex("[a-f0-9]{64}")))
        require(MessageDigest.isEqual(digest.toByteArray(), independentlyCompared.toByteArray()))
        val other = ordered.single { it.account != account }
        val der = decode(other.key, 44)
        // RFC 8410 X25519 SPKI: reject other OIDs and noncanonical encodings.
        val prefix = byteArrayOf(0x30,0x2a,0x30,0x05,0x06,0x03,0x2b,0x65,0x6e,0x03,0x21,0x00)
        require(der.copyOfRange(0,12).contentEquals(prefix))
        val remote = KeyFactory.getInstance("XDH").generatePublic(X509EncodedKeySpec(der))
        val secret = KeyAgreement.getInstance("XDH").run { init(checkNotNull(key).private); doPhase(remote,true); generateSecret() }
        try {
            require(secret.size == 32 && secret.any { it != 0.toByte() })
            val prk = hmac(hash(transcript(id, ordered)), secret)
            try {
                // RFC 5869 one-block expand (32 bytes); matches Node hkdfSync.
                fun derive(sender: String) = hmac(prk, json(VERSION,"sender",sender) + byteArrayOf(1))
                sendKey = derive(account); receiveKey = derive(other.account)
            } finally { prk.fill(0) }
        } finally { secret.fill(0) }
        pair=id; peer=other.account; peerGeneration=other.generation; keyId=digest
        return digest
    }
    private fun aad(report: JSONObject, own: Boolean): ByteArray {
        check(!closed && keyId != null)
        require(report.getString("pair") == pair && report.getString("keyId") == keyId)
        val sender = report.getString("sender")
        val generation = report.getLong("deviceGeneration")
        require(sender == (if(own) account else peer) && generation == (if(own) 1L else peerGeneration))
        val session=report.getLong("session"); val sequence=report.getLong("sequence")
        val capture=report.getString("capture")
        require(session in 1..Int.MAX_VALUE.toLong() && sequence in 1..Int.MAX_VALUE.toLong() && uuid.matches(capture))
        return json(VERSION,checkNotNull(pair),sender,generation,session,sequence,capture,checkNotNull(keyId))
    }
    private fun position(report: JSONObject) = report.getLong("session") to report.getLong("sequence")
    private fun newer(next: Pair<Long,Long>, prior: Pair<Long,Long>) =
        next.first > prior.first || next.first == prior.first && next.second > prior.second

    fun seal(scope: JSONObject, slot: Int, motion: String): JSONObject {
        val associated=aad(scope,true)
        val pos=position(scope)
        require(newer(pos,lastSent) && slot in 0..3 && motion in motions)
        val nonce=ByteArray(12).also { SecureRandom().nextBytes(it) }
        val result=Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.ENCRYPT_MODE,SecretKeySpec(checkNotNull(sendKey),"AES"),GCMParameterSpec(128,nonce))
            updateAAD(associated); doFinal(byteArrayOf(slot.toByte(),motions.indexOf(motion).toByte()))
        }
        check(result.size==18)
        lastSent=pos
        return JSONObject().put("nonce",encode(nonce)).put("ciphertext",encode(result.copyOfRange(0,2)))
            .put("tag",encode(result.copyOfRange(2,18)))
    }
    /** Authenticate before advancing the replay fence. A duplicate is ignored, not redrawn. */
    fun open(report: JSONObject): Pair<Int,String>? {
        val associated=aad(report,false)
        val pos=position(report)
        if(!newer(pos,lastReceived)) return null
        val plain=Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE,SecretKeySpec(checkNotNull(receiveKey),"AES"),GCMParameterSpec(128,decode(report.getString("nonce"),12)))
            updateAAD(associated)
            doFinal(decode(report.getString("ciphertext"),2)+decode(report.getString("tag"),16))
        }
        try {
            require(plain.size==2 && plain[0].toInt() in 0..3 && plain[1].toInt() in motions.indices)
            lastReceived=pos
            return plain[0].toInt() to motions[plain[1].toInt()]
        } finally { plain.fill(0) }
    }
    override fun close() {
        closed=true; sendKey?.fill(0); receiveKey?.fill(0); sendKey=null; receiveKey=null
        // The provider key is ephemeral; dropping references is not guaranteed secure erasure.
        key=null; keyId=null
    }
}
