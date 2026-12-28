package com.carlink.logging

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns

/** Shared destination for both continuous recording and manual exports, scoped to the active AAOS user. */
internal object LogFolder {
    val path = "${Environment.DIRECTORY_DOCUMENTS}/Carlink"
    private val collection get() = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    /** Keep a live log readable during recording. Publish a snapshot only after its stream closes. */
    fun <T> create(
        resolver: ContentResolver,
        name: String,
        pending: Boolean,
        write: (Uri, String) -> T,
    ): T {
        val values =
            ContentValues().apply {
                put(MediaColumns.DISPLAY_NAME, name)
                put(MediaColumns.MIME_TYPE, "text/plain")
                put(MediaColumns.RELATIVE_PATH, "$path/")
                if (pending) put(MediaColumns.IS_PENDING, 1)
            }
        val uri = resolver.insert(collection, values) ?: error("MediaStore refused the insert")
        var complete = false
        try {
            val result = write(uri, "$path/${displayName(resolver, uri) ?: name}")
            if (pending) {
                val ready = ContentValues().apply { put(MediaColumns.IS_PENDING, 0) }
                check(resolver.update(uri, ready, null, null) == 1) { "MediaStore could not publish the log" }
            }
            complete = true
            return result
        } finally {
            if (!complete) runCatching { resolver.delete(uri, null, null) }
        }
    }

    // MediaStore may append .txt or make the name unique.
    private fun displayName(
        resolver: ContentResolver,
        uri: Uri,
    ): String? =
        runCatching {
            resolver.query(uri, arrayOf(MediaColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull()

    /** Keep the seven-day policy for earlier releases without sweeping unrelated Documents folders. */
    fun prune(
        resolver: ContentResolver,
        owner: String,
        cutoffSeconds: Long,
    ) {
        val folder = MediaColumns.RELATIVE_PATH
        val name = MediaColumns.DISPLAY_NAME
        val selection =
            "${MediaColumns.OWNER_PACKAGE_NAME} = ? AND ${MediaColumns.DATE_ADDED} < ? AND " +
                "(($folder IN (?, ?) AND $name LIKE ?) OR ($folder = ? AND $name LIKE ?))"
        val downloads = Environment.DIRECTORY_DOWNLOADS
        val args = arrayOf(owner, cutoffSeconds.toString(), "$path/", "$downloads/Carlink/", "carlink-drive-%", "$downloads/Carlink3/", "carlink3-drive-%")
        val files = collection
        resolver.query(files, arrayOf(MediaColumns._ID), selection, args, null)?.use { rows ->
            while (rows.moveToNext()) {
                resolver.delete(ContentUris.withAppendedId(files, rows.getLong(0)), null, null)
            }
        }
    }
}
