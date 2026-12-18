package com.carlink.convert

import me.jahnen.libaums.core.fs.FileSystem
import java.util.UUID

/** A fresh, specific refusal of our direct installer. Never infer flash pressure from a timeout. */
internal object FlashFallback {
    private val reason =
        Regex(
            """Not enough flash: (\d{1,8}) KB free and about (\d{1,8}) KB more after making room, but OCBM needs (\d{1,8}) KB plus (\d{1,8}) KB spare\.""",
        )

    fun shortage(report: StickReport?): Int? {
        if (report?.headline != "REFUSED" || report.installer != "3.0.0 ocbm 3ec9858" || report.undone) return null
        val match = reason.matchEntire(report.paragraphs.firstOrNull() ?: return null) ?: return null
        val kb = match.groupValues.drop(1).map(String::toInt)
        return (kb[2] + kb[3] - kb[0] - kb[1]).takeIf { it > 0 }
    }

    /** Tie the result to the stick we wrote, even when Android gives it a different device name. */
    class Attempt(
        private val primary: PinnedImage,
    ) {
        private val marker = "CL-" + UUID.randomUUID() + ".tmp"
        private var prior: String? = null

        private fun digest(fs: FileSystem) = fs.rootDirectory.search(StickFiles.RESULT)?.let { InstallerImage.sha256Hex(StickFiles.readAll(it)) }

        fun begin(fs: FileSystem) {
            prior = digest(fs)
            fs.rootDirectory.createFile(marker).close()
        }

        fun check(
            fs: FileSystem,
            report: StickReport?,
        ): Int? {
            val short = shortage(report) ?: return null
            val root = fs.rootDirectory
            if (root.search(marker) == null || digest(fs) == prior || unsafe(fs)) return null
            val parked = root.search(StickFiles.IMAGE + ".refused") ?: return null
            if (parked.length != primary.sizeBytes) return null
            return short.takeIf { InstallerImage.sha256Hex(StickFiles.readAll(parked)) == primary.sha256 }
        }

        private fun unsafe(fs: FileSystem): Boolean = listOf(StickFiles.IMAGE, StickFiles.RETRY, "OCBM_RESTORE").any { fs.rootDirectory.search(it) != null }
    }
}
