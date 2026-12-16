package family.tracker.core

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** Single writer on the lab worker. No coordinates, motion, timestamps or consent. */
class LabReplayCheckpoint(private val file: File) {
    private fun digest(value: String) = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

    /** Commit before display. Return the previous sequence for this stream only. */
    fun record(source: Pair<String, String>, sequence: Long): Long {
        require(sequence in 1L..Int.MAX_VALUE.toLong())
        val key = digest(source.first + "\u0000" + source.second)
        val prior = try {
            val parts = Files.readAllLines(file.toPath())
            check(parts.size == 3 && parts[2] == digest(parts[0] + ":" + parts[1]))
            val saved = parts[1].toLong()
            check(saved in 1L..Int.MAX_VALUE.toLong())
            if (parts[0] == key) saved else 0L
        } catch (_: java.nio.file.NoSuchFileException) {
            0L
        }
        if (sequence <= prior) return prior
        val temp = File(file.parentFile, file.name + ".tmp")
        try {
            FileOutputStream(temp).use {
                it.write(listOf(key, sequence.toString(), digest("$key:$sequence")).joinToString("\n").toByteArray())
                it.fd.sync()
            }
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temp.delete()
        }
        return prior
    }
}
