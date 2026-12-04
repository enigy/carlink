package com.carlink.ocbm

import com.carlink.link.AdapterUnit

// Updating an adapter that already runs OCBM (remote updates plan, U2; enigy/ocbm f8f18c8): the package
// goes over the OCBM link to /tmp/ocbm-update.tgz, MGMT_UPDATE starts ocbm_update.sh, and the adapter
// installs it as a trial that keeps the update only once its start-up self-test passes.

/**
 * OCBM versions in the adapter's own order (ocbm_update.sh `newer`): X.Y.Z compared as numbers, and a
 * pre-release ("1.1.0-beta.1") below its release but above the version before it.
 */
object OcbmVersion {
    /** Whether [a] is newer than [b]. */
    fun newer(
        a: String,
        b: String,
    ): Boolean = key(a) > key(b)

    /** Whether [a] and [b] are the same version in the adapter's order ("2.7" is "2.7.0"). */
    fun same(
        a: String,
        b: String,
    ): Boolean = key(a) == key(b)

    /** The adapter's sort key: three six-digit parts, then `~` for a release or `-` and the pre-release tag. */
    internal fun key(version: String): String {
        val release = version.substringBefore('-')
        val pre = if ('-' in version) version.substringAfter('-') else null
        val parts = release.split('.')
        val numbers =
            (0 until PARTS).joinToString("") { i ->
                (parts.getOrNull(i)?.takeWhile(Char::isDigit)?.toIntOrNull() ?: 0).toString().padStart(PART_DIGITS, '0')
            }
        return numbers + (pre?.let { "-$it" } ?: "~")
    }

    private const val PARTS = 3
    private const val PART_DIGITS = 6
}

/** What an update package says of itself (its VERSION, FROM_MIN and ROOM files), or what a pin says of the package it names. */
data class UpdatePackage(
    /** "1.1.0". */
    val version: String,
    /** The oldest OCBM it updates; an adapter on an older one refuses it. */
    val fromMin: String,
    /** About how much flash it needs on the adapter, in KB, the adapter's 384 KB spare included. */
    val needKb: Int,
    /** One or two lines for the driver, shown before the update is confirmed; empty when there are none. */
    val notes: String = "",
)

/**
 * Where a package stands when the adapter takes more than one update to reach the newest this build knows (the owner,
 * 1 Dec: a release's package may update only from the release before it, and older adapters take that one first): it is
 * step [at] of [of], on an adapter that runs [have], to [last], the newest. Each step is its own update, offered and
 * confirmed on its own; the next is offered once the adapter runs this one's version. A step after the first is said only
 * to the install the first was sent to ([UpdatePlan.secondStep], [FirstStep]).
 */
data class UpdateStep(
    val of: Int,
    val last: UpdatePackage,
    val have: String,
    val at: Int = 1,
) {
    /**
     * The step said over the offer of [pkg], the step offered, and in its question. The first says why (the owner, 1 Dec:
     * "say it is step 1 of 2 and why"): the newest updates only from a newer version than the adapter runs. A later one
     * says it is the rest of the same update (the owner, 1 Dec: "Step 2 of 2"): the adapter now runs the step before it.
     */
    fun line(pkg: UpdatePackage): String =
        if (at == 1) {
            "Step 1 of $of: OCBM ${last.version} updates OCBM ${last.fromMin} or newer, and this adapter runs $have, so it takes OCBM ${pkg.version} first."
        } else {
            "Step $at of $of: this adapter now runs OCBM $have, so it can take OCBM ${pkg.version}."
        }
}

/**
 * The first step of an update in steps, once the driver confirmed it (the owner, 1 Dec: "Step 2 of 2"), as Carlink keeps it
 * across its own restarts ([AdapterUpdateSession], [UpdateHost.firstStep]): between the steps the adapter restarts into its
 * trial, and the head unit may sleep or Carlink restart. [unit] is the install it went to, by the hashes of its serial and
 * install id ([OneFileInstall.unit]: never the serial itself); [step1] the version that step installs; [step2] the version
 * the step after it installs; [sinceMs] when the driver confirmed it.
 */
data class FirstStep(
    val unit: AdapterUnit,
    val step1: String,
    val step2: String,
    val sinceMs: Long,
)

/** Which of this build's packages an adapter takes, in what order. */
object UpdatePlan {
    /**
     * The packages an adapter on [have] takes one after another from [pkgs]: each time the newest one newer than it whose
     * FROM_MIN it runs or passes, until none is left. Empty when none is newer, or none it can take.
     */
    fun steps(
        have: String,
        pkgs: List<UpdatePackage>,
    ): List<UpdatePackage> {
        val out = mutableListOf<UpdatePackage>()
        var at = have
        while (out.size < pkgs.size) {
            val next = pkgs.filter { OcbmVersion.newer(it.version, at) && !OcbmVersion.newer(it.fromMin, at) }.maxByOrNull { OcbmVersion.key(it.version) } ?: break
            out += next
            at = next.version
        }
        return out
    }

    /**
     * Step 2 of the update in steps whose first step [taken] is, for [install]: said only to the install the first went to
     * (the same hashes, [OneFileInstall.unit]), once it runs the version the first installs, one of [pkgs], and is offered
     * the version kept as the second's. Null otherwise: another adapter or install, or an adapter off that update's way.
     */
    fun secondStep(
        taken: FirstStep,
        install: OneFileInstall,
        pkgs: List<UpdatePackage>,
    ): UpdateStep? {
        val have = install.version ?: return null
        val rest = steps(have, pkgs)
        val next = rest.firstOrNull() ?: return null
        val ours = install.unit == taken.unit && pkgs.any { OcbmVersion.same(it.version, taken.step1) }
        val onItsWay = OcbmVersion.same(have, taken.step1) && OcbmVersion.same(next.version, taken.step2)
        return if (ours && onItsWay) UpdateStep(of = rest.size + 1, last = rest.last(), have = have, at = 2) else null
    }

    /**
     * Of [pkgs] newer than [have], none of which it can take: the one its FROM_MIN is nearest (the lowest), whose reason
     * says how old an adapter it takes. Null when none is newer.
     */
    fun nearest(
        have: String,
        pkgs: List<UpdatePackage>,
    ): UpdatePackage? =
        pkgs
            .filter { OcbmVersion.newer(it.version, have) }
            .minWithOrNull(compareBy<UpdatePackage> { OcbmVersion.key(it.fromMin) }.thenByDescending { OcbmVersion.key(it.version) })
}

/** What Settings offers the adapter in use, given the packages this build knows. */
sealed interface UpdateOffer {
    /** The package offered; null for [None]. */
    val pkg: UpdatePackage?

    /** Where [pkg] stands in an update of more than one step ([UpdateStep]); null for one in a single step. */
    val step: UpdateStep? get() = null

    /** Nothing to offer: no package, nothing newer, an adapter without CAP_UPDATE, or a build with updates off. */
    data object None : UpdateOffer {
        override val pkg: UpdatePackage? get() = null
    }

    /** The package fits: it is installed in place, as a trial that falls back to this version. */
    data class InPlace(
        override val pkg: UpdatePackage,
        override val step: UpdateStep? = null,
    ) : UpdateOffer

    /**
     * A trial adapter without the room for the package ([why]): finishing its install makes the room, by deleting
     * the copy of stock CarPlay it keeps, and the update goes in once the install is final. Carlink asks the driver
     * first, and only when the trial has proven itself (Scott, 1 Nov; [AdapterUpdateSession.askToFinish]).
     */
    data class FinishFirst(
        override val pkg: UpdatePackage,
        val why: String,
        override val step: UpdateStep? = null,
    ) : UpdateOffer

    /** The install is `confirmed`, and finishes when this drive ends: the update waits until then. */
    data class AfterThisDrive(
        override val pkg: UpdatePackage,
        override val step: UpdateStep? = null,
    ) : UpdateOffer

    /** An adapter that can't take the package ([why]): too old for it, or without the room and no way to make it. */
    data class CannotTake(
        override val pkg: UpdatePackage,
        val why: String,
        override val step: UpdateStep? = null,
    ) : UpdateOffer
}

/**
 * The offer for an adapter whose one-file [install] is known, which takes MGMT_UPDATE ([takesUpdates]) and has
 * [freeKb] of flash free (MGMT_INFO's `rootfs_free_kb`; null when it didn't say, and the adapter checks for
 * itself), of the packages this build knows ([pkgs], [UpdatePlan]): the newest it can take now, a step of more than one
 * when the newest updates only a newer version than it runs. The room is that package's own figure. A trial adapter
 * without the room finishes its install first (Scott, 1 Nov), from a build that may send the install confirm
 * ([canFinish]); otherwise it can't take the package. [firstStep] is the first step of an update in steps the driver
 * confirmed, as the session keeps it (null when none is kept): its second step, offered to the install it went to, says so
 * (the owner, 1 Dec: "Step 2 of 2"; [UpdatePlan.secondStep]).
 */
@Suppress("LongParameterList") // the adapter as read, the packages, the build's word on finishing, and the session's on steps
fun updateOffer(
    install: OneFileInstall?,
    takesUpdates: Boolean,
    pkgs: List<UpdatePackage>,
    freeKb: Int?,
    canFinish: Boolean = true,
    firstStep: FirstStep? = null,
): UpdateOffer {
    val have = install?.version
    if (have == null || !takesUpdates) return UpdateOffer.None
    val steps = UpdatePlan.steps(have, pkgs)
    val pkg = steps.firstOrNull() ?: return UpdatePlan.nearest(have, pkgs)?.let { tooOld(it, install) } ?: UpdateOffer.None
    val second = firstStep?.let { UpdatePlan.secondStep(it, install, pkgs) }
    val step = second ?: if (steps.size > 1) UpdateStep(steps.size, steps.last(), have) else null
    return when {
        install.mode == InstallMode.CONFIRMED -> UpdateOffer.AfterThisDrive(pkg, step)
        freeKb == null || pkg.needKb <= freeKb -> UpdateOffer.InPlace(pkg, step)
        else -> noRoomOffer(pkg, install.mode, freeKb, canFinish, step)
    }
}

/** The single package an adapter newer than none's FROM_MIN would take first ([UpdatePlan.nearest]): it can't take it. */
private fun tooOld(
    pkg: UpdatePackage,
    install: OneFileInstall,
): UpdateOffer =
    if (install.mode == InstallMode.CONFIRMED) {
        UpdateOffer.AfterThisDrive(pkg)
    } else {
        UpdateOffer.CannotTake(pkg, "It updates OCBM ${pkg.fromMin} or newer, and this adapter runs ${install.version}.")
    }

/** [pkg] without the room on the adapter: a trial finishes its install first, from a build that may; else it can't take it. */
private fun noRoomOffer(
    pkg: UpdatePackage,
    mode: InstallMode,
    freeKb: Int,
    canFinish: Boolean,
    step: UpdateStep?,
): UpdateOffer {
    val why = "It needs about ${pkg.needKb} KB of flash, and this adapter has $freeKb KB free."
    return when {
        mode != InstallMode.TRIAL -> UpdateOffer.CannotTake(pkg, why, step)
        canFinish -> UpdateOffer.FinishFirst(pkg, why, step)
        else -> UpdateOffer.CannotTake(pkg, "$why $NO_FINISH", step)
    }
}

/** Why a trial adapter without the room can't take a package from a build that doesn't send the install confirm. */
internal const val NO_FINISH =
    "While it keeps stock CarPlay there isn't the room, and this version of Carlink can't finish the install to make it."

/**
 * Why a trial adapter can't finish its install for an update now, or null when it may (Scott, 1 Nov): its start-up
 * self-test passed since it last started ([selfTest], the last line of the adapter's `/tmp/ocbm_selftest.txt`; null
 * when it couldn't be read), and it has carried a CarPlay session ([carriedCarPlay]).
 */
fun finishBlocked(
    selfTest: String?,
    carriedCarPlay: Boolean,
): String? =
    when {
        selfTest?.trim()?.startsWith("PASSED") != true ->
            "The adapter hasn't passed its start-up self-test since it started. Restart it, wait a minute, and try again."
        !carriedCarPlay -> "Use CarPlay through this adapter at least once first, so it has proven itself before its install finishes."
        else -> null
    }

/** MGMT_INFO's `"update"`: where the adapter's update stands. */
enum class UpdateState(
    val wire: String,
) {
    NONE("none"),

    /** ocbm_update.sh is checking or placing the package. */
    INSTALLING("installing"),

    /** Placed and restarted into: its start-up self-test decides. */
    TRIAL("trial"),
    COMMITTED("committed"),
    ROLLED_BACK("rolled_back"),
    REFUSED("refused"),
    ;

    companion object {
        fun of(wire: String?): UpdateState = entries.firstOrNull { it.wire == wire } ?: NONE
    }
}

/**
 * MGMT_INFO's `"update_result"`, the adapter's one line on its last update (/etc/ocbm/update_result):
 * `committed 1.1.0 ocbm abc (from 1.0.0 ocbm def)`, `rolled_back 1.1.0 ocbm abc: why (kept 1.0.0 ocbm def)`,
 * `refused 1.1.0 ocbm abc: why`.
 */
data class UpdateResult(
    val state: UpdateState,
    /** The version the update was to ("1.1.0"); null when the line doesn't say. */
    val version: String?,
    /** Why it was refused or undone; empty for a commit. */
    val reason: String,
    /** The version put back after a roll-back ("1.0.0"); null otherwise. */
    val kept: String?,
) {
    companion object {
        private val KEPT = Regex("""\s*\(kept (\S+)[^()]*\)$""")

        /** The line [line], or null when it is empty or not one of the adapter's. */
        fun parse(line: String): UpdateResult? {
            val text = line.trim()
            val state = UpdateState.of(text.substringBefore(' '))
            if (state == UpdateState.NONE) return null
            val rest = text.substringAfter(' ', "")
            val version = rest.substringBefore(' ').substringBefore(':').takeIf { it.isNotEmpty() && it != "?" }
            return when (state) {
                UpdateState.ROLLED_BACK -> {
                    val kept = KEPT.find(rest)
                    UpdateResult(state, version, rest.substringAfter(": ", "").replace(KEPT, ""), kept?.groupValues?.get(1))
                }
                UpdateState.REFUSED -> UpdateResult(state, version, rest.substringAfter(": ", ""), null)
                else -> UpdateResult(state, version, "", null)
            }
        }
    }
}
