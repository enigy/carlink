package com.carlink.av

/**
 * The Settings overlay's video recovery (CarlinkManager.recoverVideoFromOverlay): as the overlay closes a keyframe is asked
 * for, and a moment later the video epoch is rebuilt only when it had drawn the phone's video before the close and has
 * drawn nothing since, the stale frame the watchdog was written for. With no frame yet in the epoch there is no stale
 * picture, only a first one still to come, which is the loading screen's to wait for ([PictureWatchdog]). 29 Nov,
 * 19:11:41: the overlay closed at CONNECTING with no frame drawn, and the watchdog tore down a decoder that had nothing to
 * draw yet.
 */
object OverlayRecovery {
    /** Whether to watch at all: the epoch had drawn frames ([framesAtClose] > 0) when the overlay closed. */
    fun watches(framesAtClose: Long): Boolean = framesAtClose > 0

    /** Whether the watch rebuilds the epoch: it had drawn frames before the close, and has received pictures without drawing. */
    fun rebuild(
        framesAtClose: Long,
        framesNow: Long,
        newPictures: Long,
    ): Boolean = newPictures > 0 && watches(framesAtClose) && framesNow == framesAtClose
}
