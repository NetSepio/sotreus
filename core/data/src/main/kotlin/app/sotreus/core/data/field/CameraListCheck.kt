package app.sotreus.core.data.field

import app.sotreus.intelligence.fieldwatch.FlockStore
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** A conditional check can renew freshness without rewriting the downloaded list or its date. */
internal object CameraListCheck {
    private fun record(dest: File) = File(dest.parentFile, "${dest.name}.checked")

    fun clear(dest: File) {
        record(dest).delete()
    }

    fun lastChecked(dest: File, saved: FlockStore.Header): Long {
        val file = record(dest)
        if (!file.isFile) return saved.savedAt
        return try {
            DataInputStream(file.inputStream()).use { input ->
                if (input.readLong() != saved.savedAt || input.readUTF() != saved.etag) saved.savedAt
                else input.readLong().coerceAtLeast(saved.savedAt)
            }
        } catch (_: IOException) {
            saved.savedAt
        }
    }

    fun notModified(dest: File, requested: FlockStore.Header?, nowMs: Long): CameraListFailure? {
        if (requested == null || requested.etag.isBlank()) return CameraListFailure.SERVER
        if (FlockStore.peek(dest) != requested) return CameraListFailure.SAVE
        val file = record(dest)
        val temp = File(file.parentFile, "${file.name}.tmp")
        return try {
            DataOutputStream(temp.outputStream()).use { output ->
                output.writeLong(requested.savedAt)
                output.writeUTF(requested.etag)
                output.writeLong(nowMs)
            }
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            null
        } catch (_: IOException) {
            CameraListFailure.SAVE
        } finally {
            temp.delete()
        }
    }
}
