package com.carlink.navigation

import android.content.ContentProvider
import android.content.ContentValues
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import com.carlink.logging.Logger
import com.carlink.logging.logWarn
import java.io.FileNotFoundException
import java.util.concurrent.atomic.AtomicReference

internal fun signLog(message: String) = logWarn("[HUD_SIGN] $message", tag = Logger.Tags.NAVI)

internal class HudFrame(
    val uri: String,
    val artwork: HudArtwork,
) {
    val started = SystemClock.elapsedRealtime()

    @Volatile var written = false

    @Volatile var failed = false
}

/** Never serve arbitrary files, route history or caller-provided text. */
class HudSignProvider : ContentProvider() {
    internal companion object {
        const val DOMAIN = "com.gm.domain.server.delayed"
        val active = AtomicReference<HudFrame?>()

        fun resolve(
            uri: Uri,
            mode: String,
            caller: String?,
        ): HudFrame? {
            if (mode != "r" || caller != DOMAIN) return null
            return active.get()?.takeIf {
                !it.failed &&
                    uri
                        .buildUpon()
                        .clearQuery()
                        .build()
                        .toString() == it.uri
            }
        }
    }

    override fun onCreate() = true

    override fun getType(uri: Uri) = if (resolve(uri, "r", callingPackage) == null) null else "image/png"

    override fun openFile(
        uri: Uri,
        mode: String,
    ): ParcelFileDescriptor {
        val item = resolve(uri, mode, callingPackage) ?: throw FileNotFoundException()
        signLog("open elapsedMs=${SystemClock.elapsedRealtime() - item.started} pixels=${item.artwork.pixels}")
        return openPipeHelper(uri, "image/png", null, item) { pipe, _, _, _, _ ->
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(pipe).use { it.write(item.artwork.png) }
                item.written = true
                signLog("written bytes=${item.artwork.png.size}")
            } catch (e: java.io.IOException) {
                item.failed = true
                signLog("write failed ${e.javaClass.simpleName}")
            }
        }
    }

    override fun query(
        uri: Uri,
        p: Array<out String>?,
        s: String?,
        a: Array<out String>?,
        o: String?,
    ) = null

    override fun insert(
        uri: Uri,
        v: ContentValues?,
    ) = throw UnsupportedOperationException()

    override fun update(
        uri: Uri,
        v: ContentValues?,
        s: String?,
        a: Array<out String>?,
    ) = throw UnsupportedOperationException()

    override fun delete(
        uri: Uri,
        s: String?,
        a: Array<out String>?,
    ) = throw UnsupportedOperationException()
}
