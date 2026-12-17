package family.tracker.lab

import android.util.Base64
import java.security.KeyFactory
import java.security.KeyPair
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Disposable on-device checks; only fictional slots, no network or sensors. */
internal fun encryptedClientChecks(directory: File) {
    encryptedWireVector()
    val a=AndroidFictionalEncryption("lab-alice")
    val b=AndroidFictionalEncryption("lab-bob")
    val work=File(directory,"encrypted-check-"+UUID.randomUUID())
    check(work.mkdir())
    try {
        val pair=UUID.randomUUID().toString()
        val members=JSONArray(listOf(
            JSONObject().put("account","lab-alice").put("generation",1).put("key",a.publicKey),
            JSONObject().put("account","lab-bob").put("generation",1).put("key",b.publicKey)))
        val fingerprint=a.fingerprint(pair,members)
        check(fingerprint==b.fingerprint(pair,members))
        val wrong=(if(fingerprint.first()=='0') "1" else "0")+fingerprint.drop(1)
        check(runCatching { a.verify(pair,members,wrong) }.isFailure)
        a.verify(pair,members,fingerprint)
        b.verify(pair,members,fingerprint)
        val scope=JSONObject().put("pair",pair).put("session",1).put("sequence",1)
            .put("capture",UUID.randomUUID().toString()).put("keyId",fingerprint)
        val associated=JSONObject(scope.toString()).put("sender","lab-alice").put("deviceGeneration",1)
        val sealed=a.seal(associated,2,"DRIVING")
        for(k in sealed.keys()) { scope.put(k,sealed.get(k)); associated.put(k,sealed.get(k)) }
        check(runCatching { a.seal(associated,2,"DRIVING") }.isFailure)
        val file=File(work,"queue")
        val journal=EncryptedReportJournal(file)
        journal.record(scope)
        val reopened=EncryptedReportJournal(file)
        val queued=checkNotNull(reopened.read())
        check(queued.toString()==scope.toString() && !queued.has("slot") && !queued.has("motion"))
        val wrongReceipt=JSONObject(associated.toString()).put("sequence",2)
        check(runCatching { reopened.acknowledge(scope,wrongReceipt) }.isFailure)
        check(reopened.read()?.toString()==scope.toString())
        val tag=associated.getString("tag")
        val changed=JSONObject(associated.toString()).put("tag",(if(tag.first()=='A') "B" else "A")+tag.drop(1))
        check(runCatching { b.open(changed) }.isFailure)
        check(b.open(associated)==(2 to "DRIVING"))
        check(b.open(associated)==null)
        check(runCatching { a.open(associated) }.isFailure)
        reopened.acknowledge(scope,associated)
        check(reopened.read()==null)
        b.close()
        check(runCatching { b.open(associated) }.isFailure)
    } finally { a.close(); b.close(); work.deleteRecursively() }
}


/** RFC 7748 public test-vector keys ONLY, with fixed Node-generated synthetic wire values. */
private fun encryptedWireVector() {
    val alice="MCowBQYDK2VuAyEAhSDwCYkwp1R0i33ctD73Wg2_Og0mOBr066SpjqqbTmo"
    val bob="MCowBQYDK2VuAyEA3p7bfXt9wbTTW2HC7OQ1Nz-DQ8hbeGdNrfx-FG-IK08"
    val pair="00000000-0000-0000-0000-000000000001"
    val capture="00000000-0000-0000-0000-000000000002"
    val expected="e72d500fe9d9dfbf8852ce232052a1ec1ad3d5f98e9711c30e9515c82e750c87"
    val der=("302e020100300506032b656e04220420"+
        "5dab087e624a8a4b79e17f8b83800ee66f3bb1292618b6fd1c2f8b27ff88e0eb")
        .chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    val factory=KeyFactory.getInstance("XDH")
    val publicKey=factory.generatePublic(X509EncodedKeySpec(Base64.decode(bob,Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)))
    val key=KeyPair(publicKey,factory.generatePrivate(PKCS8EncodedKeySpec(der)))
    val members=JSONArray(listOf(
        JSONObject().put("account","lab-alice").put("generation",1).put("key",alice),
        JSONObject().put("account","lab-bob").put("generation",1).put("key",bob)))
    val report=JSONObject().put("pair",pair).put("sender","lab-alice").put("deviceGeneration",1)
        .put("session",1).put("sequence",1).put("capture",capture).put("keyId",expected)
        .put("nonce","AAECAwQFBgcICQoL").put("ciphertext","qI0").put("tag","zGsngu9VHsU5FUSWrHB0aQ")
    AndroidFictionalEncryption("lab-bob",key).use { receiver ->
        check(receiver.fingerprint(pair,members)==expected)
        receiver.verify(pair,members,expected)
        check(receiver.open(report)==(2 to "DRIVING"))
        check(receiver.open(report)==null)
    }
    AndroidFictionalEncryption("lab-bob").use { fresh ->
        // A new process/key cannot claim the old transcript or decrypt the old report.
        check(runCatching { fresh.verify(pair,members,expected) }.isFailure)
        check(runCatching { fresh.open(report) }.isFailure)
    }
}
