package family.tracker.lab

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Disposable on-device checks; only fictional slots, no network or sensors. */
internal fun encryptedClientChecks(directory: File) {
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
