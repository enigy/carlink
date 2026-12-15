package com.carlink.media

import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import android.media.MediaMetadata as PlatformMetadata

@UnstableApi
class HudPublicationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun refreshReachesExistingAndroidControllerWithoutTransportCommands() {
        val commands = mutableListOf<String>()
        val transport =
            object : UsbAdapterPlayer.Callback {
                override fun onPlay() {
                    commands.add("play")
                }

                override fun onPause() {
                    commands.add("pause")
                }

                override fun onStop() {
                    commands.add("stop")
                }

                override fun onSkipToNext() {
                    commands.add("next")
                }

                override fun onSkipToPrevious() {
                    commands.add("previous")
                }
            }
        lateinit var player: UsbAdapterPlayer
        lateinit var session: MediaSession
        lateinit var controller: MediaController
        val updates = LinkedBlockingQueue<String>()
        val observer =
            object : MediaController.Callback() {
                override fun onMetadataChanged(metadata: PlatformMetadata?) {
                    updates.add(metadata?.getString(PlatformMetadata.METADATA_KEY_TITLE).orEmpty())
                }
            }
        instrumentation.runOnMainSync {
            player = UsbAdapterPlayer(transport)
            session = MediaSession.Builder(context, player).setId("hud-test").build()
            controller = MediaController(context, session.platformToken)
            controller.registerCallback(observer, Handler(Looper.getMainLooper()))
        }
        try {
            val track =
                MediaMetadata
                    .Builder()
                    .setTitle("First")
                    .setDisplayTitle("First")
                    .setArtist("Artist")
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .build()
            instrumentation.runOnMainSync {
                assertFalse(player.refreshSongInfo())
                player.setSessionActive(true)
                player.updatePlaybackState(Player.STATE_READY, true, 32000L, 180000L)
                assertFalse(player.refreshSongInfo())
                player.updateMediaMetadata(track)
            }
            instrumentation.waitForIdleSync()
            assertEquals("First", requireNotNull(controller.metadata).getString(PlatformMetadata.METADATA_KEY_TITLE))
            val id = requireNotNull(controller.metadata).getString(PlatformMetadata.METADATA_KEY_MEDIA_ID)
            repeat(10) {
                updates.clear()
                instrumentation.runOnMainSync { assertTrue(player.refreshSongInfo()) }
                assertEquals("First", updates.poll(3, TimeUnit.SECONDS))
                assertEquals(id, requireNotNull(controller.metadata).getString(PlatformMetadata.METADATA_KEY_MEDIA_ID))
                assertEquals("First", requireNotNull(controller.metadata).getString(PlatformMetadata.METADATA_KEY_DISPLAY_TITLE))
                assertEquals(PlaybackState.STATE_PLAYING, requireNotNull(controller.playbackState).state)
                assertTrue(requireNotNull(controller.playbackState).position >= 32000L)
            }
            instrumentation.runOnMainSync {
                player.updateMediaMetadata(
                    track
                        .buildUpon()
                        .setTitle("Second")
                        .setDisplayTitle("Second")
                        .build(),
                )
                player.updatePlaybackState(Player.STATE_READY, false, 42000L, 180000L)
                assertFalse(player.refreshSongInfo())
                assertTrue(commands.toString(), commands.isEmpty())
            }
            instrumentation.waitForIdleSync()
            assertEquals("Second", requireNotNull(controller.metadata).getString(PlatformMetadata.METADATA_KEY_TITLE))
        } finally {
            instrumentation.runOnMainSync {
                controller.unregisterCallback(observer)
                session.release()
                player.release()
            }
        }
    }

    @Test
    fun manualRequestChecksParkAndLiveMusicAndReadsBackAndroidTitle() {
        val reports = LinkedBlockingQueue<String>()
        val manager = MediaSessionManager(context) { if ("reason=manual" in it && " title=" in it) reports.add(it) }
        var parked = false
        var eligible = true
        val controls =
            object : MediaSessionManager.MediaControlCallback {
                override fun onPlay() = error("unexpected play")

                override fun onPause() = error("unexpected pause")

                override fun onStop() = error("unexpected stop")

                override fun onSkipToNext() = error("unexpected next")

                override fun onSkipToPrevious() = error("unexpected previous")

                override fun knownParked() = parked

                override fun countsWheelPress() = eligible
            }
        try {
            instrumentation.runOnMainSync {
                manager.initialize()
                manager.setMediaControlCallback(controls)
                manager.setProjectionActive(false)
                parked = true
                assertFalse(manager.refreshHud())
                parked = false
                manager.updateMetadata(NowPlayingInfo("First", "Artist", "Album", "Music", durationMs = 180000L))
                manager.updatePlaybackState(true, 32000L)
                assertFalse(manager.refreshHud())
                parked = true
                eligible = false
                assertFalse(manager.refreshHud())
                eligible = true
                assertTrue(manager.refreshHud())
            }
            val report = requireNotNull(reports.poll(5, TimeUnit.SECONDS))
            assertTrue(report, "title=match display=match" in report)
            assertTrue(report, "playing=true" in report)
            assertFalse(report, "First" in report)
            instrumentation.runOnMainSync {
                manager.setInactive()
                assertFalse(manager.refreshHud())
            }
        } finally {
            instrumentation.runOnMainSync {
                manager.setMediaControlCallback(null)
                manager.release()
            }
        }
    }
}
