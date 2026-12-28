package com.carlink.logging

import android.content.Context
import java.io.File

/** Save redacted logs to Documents/Carlink. Keep an app-local copy if shared storage is unavailable. */
object LogExport {
    /** @return a short human-readable location of the saved file. */
    fun save(
        context: Context,
        name: String,
        bytes: ByteArray,
    ): Result<String> =
        LogRedactor.text(bytes).let { clean ->
            runCatching { saveToDocuments(context, name, clean) }
                .recoverCatching { saveToAppFiles(context, name, clean) }
        }

    /** This process's own logcat (what the OS lets an app read without READ_LOGS), or null if unavailable. */
    fun appLogcat(): ByteArray? =
        runCatching {
            val p = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-v", "time"))
            val bytes = p.inputStream.use { it.readBytes() }
            p.waitFor()
            bytes.takeIf { it.isNotEmpty() }
        }.getOrNull()

    private fun saveToDocuments(
        context: Context,
        name: String,
        bytes: ByteArray,
    ): String =
        LogFolder.create(context.contentResolver, name, pending = true) { uri, label ->
            context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("MediaStore gave no output stream")
            label
        }

    private fun saveToAppFiles(
        context: Context,
        name: String,
        bytes: ByteArray,
    ): String {
        val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "logs").apply { mkdirs() }
        val f = File(dir, name)
        f.writeBytes(bytes)
        return f.absolutePath
    }
}
