package family.tracker.lab

import android.util.AtomicFile
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.nio.file.Files

/** One immutable ciphertext envelope; a crash never restores permission to send it. */
internal class EncryptedReportJournal(private val file: File) {
    private val atomic = AtomicFile(file)
    private val fields = setOf("pair","session","sequence","capture","keyId","nonce","ciphertext","tag")
    fun read(): JSONObject? {
        val bytes = try { atomic.readFully() } catch (missing: FileNotFoundException) {
            if (listOf(file,File(file.path+".bak"),File(file.path+".new")).all { Files.notExists(it.toPath()) }) return null
            throw missing
        }
        check(bytes.size in 1..2048)
        return JSONObject(bytes.toString(Charsets.UTF_8)).also { check(it.keys().asSequence().toSet()==fields) }
    }
    fun record(envelope: JSONObject) {
        check(read()==null && envelope.keys().asSequence().toSet()==fields)
        val stream=atomic.startWrite()
        try {
            stream.write(envelope.toString().toByteArray(Charsets.UTF_8))
            atomic.finishWrite(stream)
        } catch (failure: Throwable) { atomic.failWrite(stream); throw failure }
        check(read()?.toString()==envelope.toString())
    }
    fun discard() {
        atomic.delete()
        check(read()==null)
    }
    fun acknowledge(expected: JSONObject, receipt: JSONObject) {
        check(read()?.toString()==expected.toString())
        check(fields.all { receipt.getString(it)==expected.getString(it) })
        discard()
    }
}
