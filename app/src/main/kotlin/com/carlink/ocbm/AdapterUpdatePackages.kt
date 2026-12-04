package com.carlink.ocbm

import android.content.Context
import com.carlink.BuildConfig
import com.carlink.convert.InstallerImage
import com.carlink.convert.ReleaseDownload
import com.carlink.logging.Logger
import com.carlink.logging.logInfo
import com.carlink.logging.logWarn
import java.io.ByteArrayInputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPInputStream

/** The update package an app release offers: pinned, as the installer image is, so a download is checked before a byte goes to the adapter. */
data class PinnedPackage(
    /** The enigy/ocbm release tag it was published under. */
    val tag: String,
    val url: String,
    val sizeBytes: Long,
    val sha256: String,
    /** What the package says of itself, copied from its VERSION, FROM_MIN and ROOM files, and the notes for the driver. */
    val pkg: UpdatePackage,
)

object AdapterUpdates {
    /**
     * The published packages this release offers, any order; empty until one is published (U4, which needs the owner's OK).
     * An adapter is offered the newest it can take, and a package that updates only from a newer version than the adapter
     * runs is reached in steps, each its own update ([UpdatePlan]: the owner, 1 Dec, "two-step updates": the next release's
     * package updates from 2.7.1 only, and older adapters take the published 2.7.1 first). Publishing, as for the installer
     * image: build it with enigy/ocbm tools/make_ocbm_update.sh, a --from for the SHA256SUMS of every published version from
     * the oldest it updates, attach it and its .sha256 to a draft release, publish, then pin its tag, asset URL, size,
     * SHA-256 and the VERSION, FROM_MIN and ROOM need_kb it carries here, in a commit and an app release, beside the package
     * that takes older adapters to its FROM_MIN. Pin the installer image of the newest version with it: a trial adapter it
     * doesn't fit takes the round trip, and converts with that image.
     */
    val PINS: List<PinnedPackage> =
        listOf(
            PinnedPackage(
                tag = "v2.7.1",
                url = "https://github.com/enigy/ocbm/releases/download/v2.7.1/ocbm-update-2.7.1.tgz",
                sizeBytes = 2_240_080L,
                sha256 = "7d2ce724fb5eff16b494ec4e00a050efe1d132211343d29df9149a0b2c0e4f8d",
                // 2.7.1 from 1.0.1: 18 files; from 2.7.0 it places 5 (btd, carplayd and three scripts). The Mac's build of
                // main at 7012dcf with the benched programs (2.0.0's bytes for the unchanged iap2d and iap_role_switch).
                // ROOM trial=no: a trial adapter finishes its install first.
                pkg =
                    UpdatePackage(
                        version = "2.7.1",
                        fromMin = "1.0.1",
                        needKb = 3349,
                        notes =
                            "A failed Bluetooth start no longer leaves the adapter without Bluetooth until it loses power, " +
                                "and a phone that is slow to answer connects on the first try more often. " +
                                "From 2.6.5 or older it is also ready sooner after the adapter gets power, as 2.7.0 is.",
                    ),
            ),
            PinnedPackage(
                tag = "v3.0.0",
                url = "https://github.com/enigy/ocbm/releases/download/v3.0.0/ocbm-update-3.0.0.tgz",
                sizeBytes = 1_150_894L,
                sha256 = "1b8fcf641740cb10b52fb40acff04972ecf836d001807622c1e3f1dd9b3e0c30",
                // 3.0.0 from 2.7.1 alone: 14 files (btd, ocbmd, the new ocbm-wpa_supplicant, ten scripts and retired.list);
                // carplayd, iap2d and iap_role_switch are 2.7.1's. The Mac's build of main at 3ec9858 with the benched
                // programs. An adapter on 2.7.0 or older takes v2.7.1 first. ROOM trial=no.
                pkg =
                    UpdatePackage(
                        version = "3.0.0",
                        fromMin = "2.7.1",
                        needKb = 2002,
                        notes =
                            "Adds the Wi-Fi link: Carlink can reach the adapter over Wi-Fi as well as USB, " +
                                "through a hotspot or the adapter's own Wi-Fi. " +
                                "Set it up under Adapter connection.",
                    ),
            ),
        )

    /** Where the adapter's update script takes the package from (ocbmd UPDATE_PACKAGE). */
    const val BOX_PATH = "/tmp/ocbm-update.tgz"

    /** A package's name: ocbm-update-1.1.0.tgz. */
    val FILE_NAME = Regex("""ocbm-update-[0-9A-Za-z.+-]+\.tgz""")
}

/** Reads what an update package (`ocbm-update-X.Y.Z.tgz`, a gzipped ustar archive) says of itself. */
object UpdatePackageFile {
    private const val BLOCK = 512
    private const val NAME_LEN = 100
    private const val SIZE_AT = 124
    private const val SIZE_LEN = 12
    private const val TYPE_AT = 156
    private const val PREFIX_AT = 345
    private const val PREFIX_LEN = 155
    private const val OCTAL = 8

    /** The most a metadata file may hold: they are one or two lines. */
    private const val META_MAX = 4096
    private val META = setOf("VERSION", "FROM_MIN", "ROOM")
    private const val NEED_KB = "need_kb="

    /** Its VERSION, FROM_MIN and ROOM need_kb; null when it is not an update package or is damaged. */
    fun read(bytes: ByteArray): UpdatePackage? =
        try {
            val meta = metadata(GZIPInputStream(ByteArrayInputStream(bytes)))
            val version = meta["VERSION"]?.trim()?.substringBefore(' ')?.takeIf { it.isNotEmpty() }
            val fromMin = meta["FROM_MIN"]?.trim()?.takeIf { it.isNotEmpty() }
            val room = meta["ROOM"].orEmpty().lines().map { it.trim() }
            val needKb = room.firstOrNull { it.startsWith(NEED_KB) }?.removePrefix(NEED_KB)?.toIntOrNull()
            if (version == null || fromMin == null || needKb == null) null else UpdatePackage(version, fromMin, needKb)
        } catch (e: IOException) {
            logWarn("[UPDATE] not a readable update package: ${e.message}", tag = Logger.Tags.ADAPTR)
            null
        }

    /** The archive's top-level VERSION, FROM_MIN and ROOM, by name. */
    private fun metadata(input: InputStream): Map<String, String> {
        val out = HashMap<String, String>()
        val header = ByteArray(BLOCK)
        while (true) {
            if (!readFully(input, header) || header.all { it.toInt() == 0 }) return out
            val name = field(header, PREFIX_AT, PREFIX_LEN).let { p -> if (p.isEmpty()) "" else "$p/" } + field(header, 0, NAME_LEN)
            val size = field(header, SIZE_AT, SIZE_LEN).trim().toLongOrNull(OCTAL) ?: throw IOException("entry $name has no size")
            val regular = header[TYPE_AT].toInt().toChar().let { it == '0' || it == '\u0000' }
            val padded = (size + BLOCK - 1) / BLOCK * BLOCK
            if (regular && name in META && size <= META_MAX) {
                val data = ByteArray(padded.toInt())
                if (!readFully(input, data)) throw EOFException("entry $name is cut short")
                out[name] = String(data, 0, size.toInt(), Charsets.UTF_8)
            } else {
                skipFully(input, padded)
            }
        }
    }

    private fun field(
        header: ByteArray,
        at: Int,
        len: Int,
    ): String {
        var end = at
        while (end < at + len && header[end].toInt() != 0) end++
        return String(header, at, end - at, Charsets.US_ASCII)
    }

    private fun readFully(
        input: InputStream,
        buf: ByteArray,
    ): Boolean {
        var off = 0
        while (off < buf.size) {
            val n = input.read(buf, off, buf.size - off)
            if (n < 0) return false
            off += n
        }
        return true
    }

    private fun skipFully(
        input: InputStream,
        count: Long,
    ) {
        val buf = ByteArray(BLOCK)
        var left = count
        while (left > 0) {
            val n = input.read(buf, 0, minOf(left, BLOCK.toLong()).toInt())
            if (n < 0) throw EOFException("the archive is cut short")
            left -= n
        }
    }
}

/** Where [AdapterUpdateSession] gets packages: [known] says which, without downloading them; [obtain] gets one, checked. */
interface UpdateSupplier {
    /** The packages this build knows of, any order; empty when there are none. Reads files: call off the main thread. */
    fun known(): List<UpdatePackage>

    /** The package of [version], checked. */
    fun obtain(
        version: String,
        progress: (done: Long, total: Long) -> Unit,
    ): Result<ByteArray>
}

/**
 * The update packages from the bench copies (debug builds, [bench]): each `ocbm-update-X.Y.Z.tgz` with its `.sha256`
 * beside it in `ocbm/` in the app's external files folder, where the installer image's bench copy goes; else the pinned
 * downloads ([pins]), each cached by its hash so a retry does not download it again. A release build reads no bench copy.
 */
class AdapterUpdateStore(
    private val context: Context,
    private val pins: List<PinnedPackage> = AdapterUpdates.PINS,
    private val bench: Boolean = BuildConfig.DEBUG,
) : UpdateSupplier {
    // Created on first use, so `adb push` has a folder to land in.
    private val benchDir: File? by lazy {
        if (bench) context.getExternalFilesDir(null)?.let { File(it, "ocbm").apply { mkdirs() } } else null
    }

    // The bench copies read so far, by path, size and time, so a session start does not read them all again.
    private val read = HashMap<String, Pair<String, UpdatePackage?>>()

    override fun known(): List<UpdatePackage> = benchCopies().map { it.second }.ifEmpty { pins.map { it.pkg } }

    override fun obtain(
        version: String,
        progress: (done: Long, total: Long) -> Unit,
    ): Result<ByteArray> =
        try {
            val copies = benchCopies()
            val pin = pins.firstOrNull { it.pkg.version == version }
            when {
                copies.isNotEmpty() -> copies.firstOrNull { it.second.version == version }?.let { (file, _) -> fromBench(file) }
                pin != null -> fromRelease(pin, progress)
                else -> null
            } ?: Result.failure(IOException("This build has no adapter update."))
        } catch (e: IOException) {
            Result.failure(IOException("Could not get the update: ${e.message}", e))
        }

    /** The bench copies, and what each says of itself; one version once, the newest file of it. */
    private fun benchCopies(): List<Pair<File, UpdatePackage>> =
        benchDir
            ?.listFiles { f -> f.isFile && AdapterUpdates.FILE_NAME.matches(f.name) }
            ?.mapNotNull { f -> readBench(f)?.let { f to it } }
            ?.groupBy { it.second.version }
            ?.map { (_, same) -> same.maxBy { it.first.lastModified() } }
            .orEmpty()

    private fun readBench(file: File): UpdatePackage? {
        val stamp = "${file.length()}:${file.lastModified()}"
        synchronized(read) { read[file.path]?.takeIf { it.first == stamp }?.let { return it.second } }
        val pkg = UpdatePackageFile.read(file.readBytes())
        synchronized(read) { read[file.path] = stamp to pkg }
        return pkg
    }

    private fun fromBench(file: File): Result<ByteArray> {
        val sidecar = File(file.path + ".sha256")
        val want =
            sidecar.takeIf { it.isFile }?.let { InstallerImage.hashIn(it.readText()) }
                ?: return Result.failure(IOException("The bench copy has no ${sidecar.name} beside it."))
        logInfo("[UPDATE] package from the bench copy ${file.path}", tag = Logger.Tags.ADAPTR)
        return InstallerImage.checked(file.readBytes(), want, what = PACKAGE)
    }

    private fun fromRelease(
        p: PinnedPackage,
        progress: (Long, Long) -> Unit,
    ): Result<ByteArray> {
        val cached = File(context.cacheDir, "ocbm/${p.sha256}.tgz")
        if (cached.isFile) {
            InstallerImage.checked(cached.readBytes(), p.sha256, p.sizeBytes, PACKAGE).onSuccess { return Result.success(it) }
            cached.delete()
        }
        logInfo("[UPDATE] downloading the update ${p.tag} from ${p.url}", tag = Logger.Tags.ADAPTR)
        val bytes = ReleaseDownload.fetch(p.url, p.sizeBytes, progress)
        return InstallerImage.checked(bytes, p.sha256, p.sizeBytes, PACKAGE).onSuccess {
            cached.parentFile?.mkdirs()
            runCatching { cached.writeBytes(it) }
        }
    }

    private companion object {
        const val PACKAGE = "update package"
    }
}
