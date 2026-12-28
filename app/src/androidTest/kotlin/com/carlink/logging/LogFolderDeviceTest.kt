package com.carlink.logging

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class LogFolderDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val resolver = context.contentResolver
    private val files = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    private val stem = "carlink-test-${System.nanoTime()}"
    private val sample = "test 01:23:45:67:89:AB"

    @Test
    fun snapshotPublishedAndRedacted() {
        val label = LogExport.save(context, "$stem.log", sample.toByteArray()).getOrThrow()
        assertTrue(label.startsWith("Documents/Carlink/$stem"))
        val columns = arrayOf(MediaColumns._ID, MediaColumns.RELATIVE_PATH, MediaColumns.IS_PENDING)
        val args = arrayOf(label.substringAfterLast('/'))
        val uri =
            requireNotNull(resolver.query(files, columns, "${MediaColumns.DISPLAY_NAME} = ?", args, null)).use {
                assertTrue(it.moveToFirst())
                assertEquals("Documents/Carlink/", it.getString(1))
                assertEquals(0, it.getInt(2))
                ContentUris.withAppendedId(files, it.getLong(0))
            }
        try {
            assertEquals("test ..89:AB", read(uri))
        } finally {
            resolver.delete(uri, null, null)
        }
    }

    @Test
    fun drivePartIsReadableBeforeClose() {
        LogFolder.create(resolver, "$stem.log", pending = false) { uri, label ->
            try {
                assertTrue(label.startsWith("Documents/Carlink/$stem"))
                requireNotNull(resolver.openOutputStream(uri, "wa")).use {
                    it.write("first".toByteArray())
                    it.flush()
                    assertEquals("first", read(uri))
                }
                requireNotNull(resolver.openOutputStream(uri, "wa")).use { it.write(" second".toByteArray()) }
                assertEquals("first second", read(uri))
            } finally {
                resolver.delete(uri, null, null)
            }
        }
    }

    @Test
    fun failedSnapshotDoesNotLeaveAnEmptyEntry() {
        lateinit var inserted: Uri
        val failure =
            runCatching {
                LogFolder.create(resolver, "$stem.log", pending = true) { uri, _ ->
                    inserted = uri
                    throw IOException("simulated write failure")
                }
            }
        assertTrue(failure.exceptionOrNull() is IOException)
        requireNotNull(resolver.query(inserted, arrayOf(MediaColumns._ID), null, null, null)).use {
            assertFalse(it.moveToFirst())
        }
    }

    private fun read(uri: Uri): String = requireNotNull(resolver.openInputStream(uri)).bufferedReader().use { it.readText() }
}
