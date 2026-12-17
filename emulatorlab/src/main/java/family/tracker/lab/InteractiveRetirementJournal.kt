package family.tracker.lab

import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.nio.file.Files
import java.util.UUID
import org.json.JSONObject

/** Synthetic-only retirement fence. Saved before Start, never interpreted as consent. */
internal data class InteractiveRetirementScope(
    val pair: String, val generation: Long, val session: Long, val local: UUID
) {
    init {
        require(UUID.fromString(pair).toString() == pair)
        require(generation > 0 && session > 0)
    }
}

internal class InteractiveRetirementJournal(private val file: File) {
    private val atomic = AtomicFile(file)

    fun read(): InteractiveRetirementScope? {
        // Read through AtomicFile so an older backup can be recovered by the platform.
        // exists() is a hidden framework API, not part of the public Android SDK.
        val raw = try {
            atomic.readFully()
        } catch (missing: FileNotFoundException) {
            // An absent journal is allowed only when all candidate files are absent.
            // notExists is false when absence cannot be established (e.g. I/O denial).
            val candidates = listOf(file, File(file.path + ".bak"), File(file.path + ".new"))
            if (candidates.all { Files.notExists(it.toPath()) }) return null
            throw missing
        }
        check(raw.size in 1..1024)
        val data = JSONObject(raw.toString(Charsets.UTF_8))
        check(data.length() == 4)
        return InteractiveRetirementScope(data.getString("pair"), data.getLong("generation"),
            data.getLong("session"), UUID.fromString(data.getString("local")))
    }

    fun record(scope: InteractiveRetirementScope) {
        check(read() == null)
        val stream = atomic.startWrite()
        try {
            stream.write(JSONObject().put("pair", scope.pair).put("generation", scope.generation)
                .put("session", scope.session).put("local", scope.local.toString())
                .toString().toByteArray(Charsets.UTF_8))
            atomic.finishWrite(stream)
        } catch (failure: Throwable) {
            atomic.failWrite(stream)
            throw failure
        }
        check(read() == scope)
    }

    /** Caller must have a matching, confirmed server Stop and retired local outbox. */
    fun clearConfirmed(scope: InteractiveRetirementScope) {
        check(read() == scope)
        atomic.delete()
        check(read() == null)
    }
}
