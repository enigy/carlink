package com.carlink

import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.ConnectivityManager
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.Surface
import com.carlink.audio.AudioRouteInfo
import com.carlink.audio.AudioTestLock
import com.carlink.audio.CallEchoMonitor
import com.carlink.audio.CallPaths
import com.carlink.audio.MicProfile
import com.carlink.audio.MicRecovery
import com.carlink.audio.MicrophoneCaptureManager
import com.carlink.audio.SilenceGuard
import com.carlink.av.DecoderOutput
import com.carlink.av.EpochKeeper
import com.carlink.av.IdleAheadWatch
import com.carlink.av.MediaAudioPlayer
import com.carlink.av.Metric
import com.carlink.av.OverlayRecovery
import com.carlink.av.PictureGate
import com.carlink.av.PictureWatch
import com.carlink.av.PictureWatchdog
import com.carlink.av.SkipAftermath
import com.carlink.av.StreamPerformance
import com.carlink.av.StreamSetups
import com.carlink.av.TransientFocusPolicy
import com.carlink.av.VideoCodec
import com.carlink.av.VideoCodecs
import com.carlink.av.VideoRenderer
import com.carlink.av.VideoStallWatch
import com.carlink.av.VoiceRouter
import com.carlink.callui.CallNotificationHost
import com.carlink.callui.CallRoster
import com.carlink.callui.CallState
import com.carlink.car.AppFocusClaimer
import com.carlink.car.CarGpsFeed
import com.carlink.car.DriveStateMonitor
import com.carlink.car.DrivingState
import com.carlink.car.StartFuelTypes
import com.carlink.car.VehicleReadings
import com.carlink.car.VehicleStatusFeed
import com.carlink.car.VehicleStatusValues
import com.carlink.cluster.ClusterNavigation
import com.carlink.convert.BridgeStickTransport
import com.carlink.convert.ConversionUsb
import com.carlink.convert.InstallerImageStore
import com.carlink.convert.SharedStick
import com.carlink.convert.StockAdapters
import com.carlink.convert.StockConversion
import com.carlink.device.KnownDevice
import com.carlink.device.KnownDeviceSnapshot
import com.carlink.device.KnownDeviceStore
import com.carlink.device.mergeDeviceList
import com.carlink.device.phonePolicyJson
import com.carlink.fuel.Directions
import com.carlink.fuel.GeoPoint
import com.carlink.ledger.ConnectLedgerStore
import com.carlink.ledger.ConnectLedgerText
import com.carlink.ledger.ConnectRecord
import com.carlink.ledger.ConnectTimer
import com.carlink.ledger.LastExit
import com.carlink.link.AdapterLink
import com.carlink.link.AdapterNetworkRequest
import com.carlink.link.AdapterScan
import com.carlink.link.AdapterUnit
import com.carlink.link.ApBand
import com.carlink.link.BridgePanel
import com.carlink.link.ConnectOrder
import com.carlink.link.DirectUsb
import com.carlink.link.HeadUnitWifi
import com.carlink.link.HeadUnitWifiWatch
import com.carlink.link.LinkRestart
import com.carlink.link.SessionRoute
import com.carlink.link.SetupNetworkPort
import com.carlink.link.SetupOverNetwork
import com.carlink.link.StartRoute
import com.carlink.link.UsbGateStamps
import com.carlink.link.WifiAttach
import com.carlink.link.WifiBoxFinder
import com.carlink.link.WifiBoxSearch
import com.carlink.link.WifiChance
import com.carlink.link.WifiFair
import com.carlink.link.WifiLinkSettings
import com.carlink.link.WifiLinkSetup
import com.carlink.link.WifiLinkStore
import com.carlink.logging.DriveLog
import com.carlink.logging.DriveLogging
import com.carlink.logging.LogExport
import com.carlink.logging.LogTrail
import com.carlink.logging.Logger
import com.carlink.logging.ProbeLog
import com.carlink.logging.logDebug
import com.carlink.logging.logError
import com.carlink.logging.logInfo
import com.carlink.logging.logWarn
import com.carlink.media.CarMediaServices
import com.carlink.media.CarlinkMediaBrowserService
import com.carlink.media.ConnectPlay
import com.carlink.media.MediaControl
import com.carlink.media.MediaSessionManager
import com.carlink.media.NowPlayingInfo
import com.carlink.media.NowPlayingState
import com.carlink.media.PlayStatus
import com.carlink.media.TrackChangeHold
import com.carlink.media.TrackSequence
import com.carlink.media.TrackWords
import com.carlink.media.WheelRoutingWatch
import com.carlink.navigation.HudRegion
import com.carlink.navigation.LaneActivity
import com.carlink.navigation.OcbmNavigationFeed
import com.carlink.navigation.compose.ComposedIconStore
import com.carlink.ocbm.AdapterPhone
import com.carlink.ocbm.AdapterUpdateSession
import com.carlink.ocbm.AdapterUpdateStore
import com.carlink.ocbm.BinaryPlist
import com.carlink.ocbm.BoxLogEntry
import com.carlink.ocbm.BridgeBulkTransport
import com.carlink.ocbm.CarPlayDock
import com.carlink.ocbm.CarPlaySessionRecord
import com.carlink.ocbm.ConnectAttempt
import com.carlink.ocbm.FirstStep
import com.carlink.ocbm.FirstStepRecord
import com.carlink.ocbm.HelloReplay
import com.carlink.ocbm.HostInstanceNonce
import com.carlink.ocbm.InstallMode
import com.carlink.ocbm.InstallSession
import com.carlink.ocbm.Ocbm
import com.carlink.ocbm.OcbmAvLanes
import com.carlink.ocbm.OcbmClient
import com.carlink.ocbm.OemIcon
import com.carlink.ocbm.OneFileInstall
import com.carlink.ocbm.PhoneConnectTracker
import com.carlink.ocbm.PhoneSetup
import com.carlink.ocbm.PixelRect
import com.carlink.ocbm.RawBulkTransport
import com.carlink.ocbm.SplitViewArea
import com.carlink.ocbm.StockRemover
import com.carlink.ocbm.UpdateBox
import com.carlink.ocbm.UpdateHost
import com.carlink.ocbm.UsbDirectTransport
import com.carlink.ocbm.VehicleConfigSpec
import com.carlink.ocbm.VehicleConfigYaml
import com.carlink.ocbm.WifiBulkTransport
import com.carlink.ocbm.WifiLinkInfo
import com.carlink.ocbm.WifiScan
import com.carlink.ocbm.finishBlocked
import com.carlink.ocbm.mayConfirmInstall
import com.carlink.ocbm.seam.SeamPipe
import com.carlink.ocbm.seam.ViewAreaRect
import com.carlink.protocol.AdapterConfig
import com.carlink.protocol.MessageSerializer
import com.carlink.protocol.MultiTouchAction
import com.carlink.protocol.PhoneType
import com.carlink.ui.settings.AutoCallPath
import com.carlink.ui.settings.CallAudioStore
import com.carlink.ui.settings.CarPlayLimitStore
import com.carlink.ui.settings.DisplayMode
import com.carlink.ui.settings.DriveSide
import com.carlink.ui.settings.DriveSideStore
import com.carlink.ui.settings.DriverProfiles
import com.carlink.ui.settings.LaneGuidanceStore
import com.carlink.ui.settings.LayoutStore
import com.carlink.ui.settings.MusicStore
import com.carlink.ui.settings.Projection
import com.carlink.ui.settings.ProjectionStartup
import com.carlink.ui.settings.RouteText
import com.carlink.ui.settings.SessionSettings
import com.carlink.ui.settings.VehicleStore
import com.carlink.usb.AdapterHandover
import com.carlink.usb.BridgeAccessHub
import com.carlink.usb.BridgeAccessText
import com.carlink.usb.BridgeUpdateHub
import com.carlink.usb.CarlinkBridge
import com.carlink.usb.DirectUsbPermission
import com.carlink.usb.UsbPermissionPrompt
import com.carlink.usb.UsbPermissionWait
import com.carlink.util.DisplayProfile
import com.carlink.util.LogCallback
import com.carlink.util.PanelGeometry
import com.carlink.util.panelDiagnostics
import com.carlink.video.ExoVideoEngine
import com.carlink.video.VideoPlayback
import com.carlink.video.proxy.PhoneProxy
import com.carlink.video.proxy.TunnelDataSource
import com.carlink.video.proxy.Tunnels
import com.enigy.carlink2.bridge.BridgeContract
import com.enigy.carlink2.bridge.ICarlinkBridge
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Main Carlink Manager — OCBM.
 *
 * Central orchestrator for the CarPlay-only app against the **open OCBM userspace** on a
 * CPC200-CCPA:
 * - The adapter link through the USB bridge ([BridgeBulkTransport]) and the OCBM session ([OcbmClient])
 * - Video via [VideoRenderer] (H.264 or HEVC, whichever iOS negotiated), fed from `CH_VIDEO` through the forward-encrypted seam
 * - Audio via [MediaAudioPlayer] (media: PCM wired / AAC-LC wireless) and [VoiceRouter] (telephony/Siri/alert/nav)
 * - Microphone capture gated by the box's own `CT_UPLINK`, shipped over `CH_MIC`
 * - MediaSession integration for AAOS (metadata + album art) from `CH_METADATA`
 * - Auto-reconnect with exponential backoff and Pattern A / Pattern C escalation
 *
 * ## What changed from the riddleBox era, and why the shape is different
 *
 * The old manager was a **message pump**: one `handleMessage` switch over decoded protocol
 * messages, from which every piece of session state was *inferred*. OCBM inverts that — the box
 * states things directly (`CT_BT_PHASE`, `SEV_PHONE_*`, `CT_UPLINK`, per-stream `audioType`), so
 * the pump is gone and this class is a set of callbacks wired to [OcbmClient].
 *
 * Two whole categories of bug disappear with it:
 * - **Voice-mode arbitration.** riddleBox required a `VoiceMode` state machine because
 *   `PHONECALL_START` arrived ~130 ms *before* `SIRI_STOP`, and a naive reading killed the call's
 *   microphone. OCBM routes per stream by `audioType`, so there is no command ordering to reason
 *   about, and the mic is gated by the box.
 * - **Format guessing.** Audio formats came from a `decodeType` byte mapped through a fixed table;
 *   now each stream carries its own `SEAM_FORMAT`.
 *
 * ## The public API is deliberately unchanged
 *
 * Every member the UI and media layers call keeps its exact signature, so `MainActivity`,
 * `MainScreen`, `PhonesTab` and everything under `media/` compile untouched. That is why
 * [sendMultiTouch] still takes riddleBox's `MessageSerializer.TouchPoint`: it is the app's
 * host-side input value type now, and rewriting `MainScreen.handleTouchEvent` (110 lines of
 * hard-won deadband / ACTION_CANCEL / DOWN-demotion logic) while also swapping protocols would
 * have been two risky changes at once.
 */
class CarlinkManager(
    private val context: Context,
    initialConfig: AdapterConfig = AdapterConfig.DEFAULT,
    /**
     * MediaSession manager owned by [MainActivity] (app-scope lifetime). Injected so the
     * underlying Media3 session survives CarlinkManager rebuilds — without it, each rebuild
     * would fire `onSessionDestroyed` on CarLauncher's controller, which does not rebind to a
     * new token, leaving the homescreen Media card blank until a reinstall.
     */
    injectedMediaSessionManager: MediaSessionManager? = null,
    /**
     * The panel as detected at launch ([DisplayProfile.detect]) — the source of truth for the CarPlay
     * config's geometry, frame rate and safe area. Null only in tests / on a host with no window;
     * [config] then supplies the legacy width/height/fps.
     */
    val displayProfile: DisplayProfile? = null,
    /** The display mode the window was set to for [displayProfile]: part of what each session is built with. */
    private val displayMode: DisplayMode = DisplayMode.DEFAULT,
    val projection: Projection? = null,
) {
    private val startup = ProjectionStartup()
    internal val projectionFailed = kotlinx.coroutines.flow.MutableStateFlow(false)
    private var config: AdapterConfig = initialConfig
    private val projectionFps get() = projection?.panel?.maxFps ?: displayProfile?.maxFps ?: config.fps
    private val sessionPanel get() = projection?.panel ?: displayProfile?.geometry ?: PanelGeometry.fromConfig(config)

    private fun checkSurfaceDimensions() {
        val nativeWidth = displayProfile?.panelWidth ?: config.width
        val nativeHeight = displayProfile?.panelHeight ?: config.height
        if (pendingSurfaceWidth != nativeWidth || pendingSurfaceHeight != nativeHeight) {
            logWarn(
                "[RES] Surface stabilized at ${pendingSurfaceWidth}x$pendingSurfaceHeight " +
                    "but the native panel is ${nativeWidth}x$nativeHeight — persistent divergence " +
                    "(Δ=${nativeWidth - pendingSurfaceWidth}x${nativeHeight - pendingSurfaceHeight})",
                tag = Logger.Tags.VIDEO,
            )
        }
    }

    /** The name an OCBM adapter's Bluetooth advertises: MGMT_INFO's "name", from its latest read; null until one has said. */
    @Volatile private var ocbmAdapterName: String? = null

    /**
     * The name the driver picks on the iPhone. An OCBM adapter's own ([ocbmAdapterName]): on the factory adapter (31 Oct)
     * the iPhone listed CarLink-fd6c while Settings › Phones said "carlink", [AdapterConfig.boxName], the stock
     * protocol's name, which an OCBM adapter never uses. That stays for a stock adapter, before any OCBM one has named itself.
     */
    val adapterName: String get() = ocbmAdapterName ?: config.boxName

    init {
        live = this
        // Carlink: cluster/HUD navigation (from Carlink2): the compose icon store renders maneuver bitmaps
        // for the Templates Host icon authority the bridge hosts.
        ComposedIconStore.setEnabled(true)
        // Bridge API 6: the app the adapter was handed to is done, or the owner took it back; connect as after a detach.
        BridgeAccessHub.onHandoverEnded = { if (live === this) scope.launch { startIfDisconnected("the adapter's handover ended") } }
        // Bridge API 7: the bridge updated itself, which ended its process and this session's link: connect through the new one.
        BridgeUpdateHub.onUpdated = { if (live === this) scope.launch { startIfDisconnected("the USB bridge was updated") } }
    }

    companion object {
        /**
         * The manager currently driving a session, for entry points that have no reference to it:
         * the voice-interaction session (hardware PTT) is bound by the system, not by this app.
         * Set in the constructor, compare-and-cleared in [release] so a stale manager can never
         * clobber a newer one.
         */
        @Volatile var live: CarlinkManager? = null
            private set

        private const val USB_WAIT_PERIOD_MS = 3000L

        /** How often a connected phone's "Last seen" is moved to now ([keepLastSeen]). */
        private const val LAST_SEEN_TICK_MS = 60_000L

        private const val USB_FIND_ATTEMPTS = 10 // × USB_WAIT_PERIOD_MS: ~30 s to find the adapter

        /** How long one start looks for the adapter on Wi-Fi before the next way, when there is one. */
        private const val WIFI_SEARCH_MS = 8_000L

        /** The shortest quiet round, when USB comes due sooner than [WIFI_SEARCH_MS]. */
        private const val WIFI_ROUND_MIN_MS = 1_000L

        /** MGMT_WIFI_LINK's answer can wait on the adapter writing its flash. */
        private const val WIFI_LINK_ANSWER_MS = 5_000L

        /** MGMT_WIFI_SCAN is answered at once: LAST within 3 s when it reads the station's results (the protocol doc). */
        private const val WIFI_SCAN_ANSWER_MS = 5_000L

        private const val WIFI_SEARCH_STATUS = "Looking for the adapter on Wi-Fi..."

        /** How often a USB start's waits look whether Wi-Fi, searched beside them, has found the adapter ([SideSearch]). */
        private const val WIFI_WON_POLL_MS = 500L

        /** The quiet search's coroutine ([lookQuietly]): a start it hands over to runs inside it, and leaves it alone. */
        private const val QUIET_SEARCH = "wifi-quiet-search"

        // Why Carlink stays off on purpose ([heldOff]), until the next start: the connect watch leaves it off meanwhile.
        private const val HELD_DISCONNECTED = "disconnected on purpose (Disconnect adapter, Close app, or the display off)"
        private const val HELD_HANDED_OVER = "the adapter is handed to another app"
        private const val HELD_NOT_OCBM = "not an OCBM adapter (a stock adapter, its conversion, or a USB stick)"
        private const val HELD_USB_REFUSED = "USB permission refused until the adapter attaches again"
        private const val HELD_USB_UNANSWERED = "the USB permission prompt went unanswered"
        private const val HELD_BRIDGE_OLD = "the USB bridge is out of date"
        private const val HELD_REBUILD = "settings being applied: a new session follows"

        /** Between SUBSCRIBE and the phone: the box waking its radios, or (M2, over Wi-Fi) a session it already runs. */
        private const val STARTING_PROJECTION_STATUS = WifiAttach.STARTING_LINE

        /**
         * USB direct: Android said no, or no answer came within the wait (the prompt left open, or none shown). The bridge's
         * own wording starts the first. The second gives the way back on USB first: a replug brings Android's prompt again (an
         * OK to one still open connects too); then the bridge, the other way. LoadingSteps shows it by its start, "Android
         * didn't let Carlink". The GM head unit does show this prompt (the owner's truck, 3 Dec 2026, Carlink 3.37).
         * Neither points to Wi-Fi: its first set-up needs USB, the very road refused here (README, "The first set-up needs USB").
         */
        private const val USB_DIRECT_DENIED_STATUS = "USB permission denied — unplug and replug the adapter"
        private const val USB_DIRECT_NO_ANSWER_STATUS = "Android didn't let Carlink open the adapter — replug it and allow USB access, or use the USB bridge"

        /** Under the conversion's panels, and on its own once the driver has dismissed them. */
        private const val STOCK_ADAPTER_STATUS = "Adapter runs Carlinkit firmware — Carlink needs an OCBM adapter"
        private const val STICK_IN_ADAPTER_STATUS = "A USB stick in the adapter? Take it out"

        /** Status while the system USB permission prompt is up (an action line on the connecting screen). */
        private const val ALLOW_USB_STATUS = "Allow USB access for the adapter when asked"

        /** No adapter on USB: none listed in the search's time, or the one asked for left during its permission check. */
        private const val ADAPTER_NOT_FOUND_STATUS = "Adapter not found"

        /** The permission wait's lines for USB direct: Android's own prompt, asked by Carlink, not the bridge's. */
        private const val USB_DIRECT_LABEL = "[USB_DIRECT]"

        /** After Reboot adapter, search for it if no attach broadcast has arrived by then. */
        private const val REBOOT_FALLBACK_MS = 15_000L

        private const val MAX_RECONNECT_ATTEMPTS = 5

        /** The box daemon's log (ocbmd stdout/stderr, tools/run_ocbmd.sh); tmpfs, so RAM-only. */
        private const val BOX_LOG_PATH = "/tmp/box.log"

        /** The `requestUI` URL with which iOS asks for the car's video screen (route A, the Mac's 10 Nov bench). */
        private const val VIDEO_PLAYBACK_URL = "videoplayback:"

        /** How much of the box's reject line goes into the [LANES] refusal log line. */
        private const val LANE_REFUSAL_LOG_CHARS = 160

        private const val BYTE_MASK = 0xFF

        /**
         * The other daemons' logs Save Logs also pulls (ocbmd's LOG_SRC table), with the file label each gets. A wired
         * session writes the first three; a wireless one writes carplayd_wl.log (its carplayd, the mic uplink with it)
         * and wl.log (the Bluetooth side). The other kind's are absent and fail at once, as on a user's 2.23 trail
         * (10 Nov), where all three wired names failed on a wireless session and the uplink lines were missing.
         */
        private val BOX_DAEMON_LOGS =
            listOf(
                "/tmp/iap2d.log" to "iap2d",
                "/tmp/carplayd.log" to "carplayd",
                "/tmp/supervisor.log" to "supervisor",
                "/tmp/carplayd_wl.log" to "carplayd_wl",
                "/tmp/wl.log" to "wl",
            )

        // Wake lock: safety timeout per acquire, and how often the refresh job renews it.
        // Refresh at half the timeout so a missed tick still leaves a full margin.
        private const val WAKE_LOCK_TIMEOUT_MS = 2 * 60 * 60 * 1000L // 2h
        private const val WAKE_LOCK_REFRESH_INTERVAL_MS = WAKE_LOCK_TIMEOUT_MS / 2

        // The adapter's start-up self-test of this start (ocbm_dispatch.sh): its last line is "PASSED in N s" or "FAILED …".
        private const val SELFTEST_TIMEOUT_MS = 15_000L

        // How long a forgotten device's MAC is suppressed from list merges while the box
        // processes the forget (it restarts wireless, which is not instant).
        private const val FORGET_SUPPRESS_MS = 25_000L

        /** When to re-send the phone policy after SUBSCRIBE: btd comes up with the radios, a few seconds in. */
        private const val POLICY_SYNC_FIRST_MS = 3_000L
        private const val POLICY_SYNC_RETRY_MS = 2_000L
        private const val POLICY_SYNC_TRIES = 30

        private const val INITIAL_RECONNECT_DELAY_MS = 2000L
        private const val MAX_RECONNECT_DELAY_MS = 30000L

        // A link up this long before it is lost starts a fresh reconnect chain: longer than the box's 20 s escalation window.
        private const val RECONNECT_STABLE_MS = 30_000L

        // Surface debouncing — wait for size to stabilize before rebuilding the decoder.
        private const val SURFACE_DEBOUNCE_MS = 150L

        // ---------------------------------------------------------------------------------
        // Reconnect-escalation patterns (in-source conventions)
        //
        //   Pattern A — "no initial response" errors in a row (consecutiveNoResponse >= 2).
        //               Under OCBM this means CT_HELLO went unanswered: the box is absent,
        //               still booting, or its OUT path is dead. Retrying won't help.
        //               Surfaced as "Adapter not responding — reboot adapter".
        //
        //   Pattern B — DELETED. It keyed off riddleBox's SCANNING_DEVICE command, which has
        //               no OCBM analogue; CT_BT_PHASE now reports the handshake truthfully
        //               instead of it being inferred. `hadPriorSession` survives only to
        //               select the give-up message.
        //
        //   Pattern C — STREAMING sessions that die within SHORT_SESSION_THRESHOLD_MS,
        //               SHORT_SESSION_ESCALATION_COUNT times in a row → "connection unstable".
        //
        // Keep these labels/thresholds stable; remote logs filter on the "[ESCALATION]" tag.
        // ---------------------------------------------------------------------------------

        private const val SHORT_SESSION_THRESHOLD_MS = 10_000L
        private const val SHORT_SESSION_ESCALATION_COUNT = 2

        /**
         * Contacts the box can carry. Apple's `HIDTouchScreenMultiCreateDescriptor` declares
         * exactly two `Finger` collections, so this is the descriptor's capacity, not a policy
         * choice — raising it would emit contacts the HID report has no field for.
         */
        private const val MAX_CONTACTS = 2

        /** Must hold one whole 2400x960 HEVC IDR; see [SeamPipe]'s capacity contract. */
        private const val VIDEO_PIPE_BYTES = 8 * 1024 * 1024
        private const val VIDEO_PIPE_DEPTH = 64
        private const val VIDEO_PIPE_STALL_LIMIT_MS = 75L

        /** After an overlay closes, how long to wait for frames before assuming a stuck decoder. */
        private const val OVERLAY_RECOVERY_WATCHDOG_MS = 750L

        /**
         * How long the box's state at the bring-up SUBSCRIBE is held ([HelloReplay]): the last host's replayed session
         * ended about 1.5 s after it on the 9 Nov bench, so twice that.
         */
        private const val HELLO_REPLAY_HOLD_MS = 3_000L
    }

    /**
     * Connection state enum.
     */
    enum class State {
        DISCONNECTED,
        CONNECTING,
        DEVICE_CONNECTED,
        STREAMING,
    }

    /**
     * Information about a known device.
     *
     * `type` is always "CarPlay" and `rfcomm` is always null under OCBM: `MGMT_INFO.devices` is a
     * list of bare MAC strings read out of the box's 25-byte link-key store, which holds no name,
     * no type and no timestamp. `name` and `lastConnected` are supplied by the app's own history
     * (see [com.carlink.device.KnownDeviceStore]), fed by `CT_PHONE_IDENT` — the box genuinely
     * cannot provide either.
     *
     * [bonded] distinguishes the two halves of the merged list: true = the box currently holds a
     * link key for this phone and can page it; false = the app remembers it but the box does not,
     * so it cannot be connected until it is paired again. Defaulted so existing construction sites
     * are unaffected.
     */
    data class DeviceInfo(
        val btMac: String,
        val name: String,
        val type: String,
        val lastConnected: String? = null,
        val rfcomm: String? = null,
        val bonded: Boolean = true,
    )

    /**
     * Callback interface for Carlink events.
     */
    interface Callback {
        fun onStateChanged(state: State)

        fun onStatusTextChanged(text: String)

        fun onHostUIPressed()

        /** Called when phone type becomes known or cleared. */
        fun onPhoneTypeChanged(phoneType: PhoneType) {}

        /** Called when the adapter's paired device list changes. */
        fun onDeviceListChanged(devices: List<DeviceInfo>) {}

        /**
         * Box-side session state: which transport owns the box (`Ocbm.PM_*`) and its subsystem
         * liveness (`Ocbm.BH_*` mask; [healthKnown] false until the first CT_BOX_HEALTH). Main thread.
         */
        fun onBoxStatusChanged(
            projMode: Byte,
            health: Int,
            healthKnown: Boolean,
        ) {}

        /**
         * The box published (non-null) or cleared (null) a wireless SSP Numeric-Comparison pairing
         * code. The UI must show it beside Pair / Cancel and route the answer to
         * [answerPairing]; the box waits up to 55 s and then cancels on its own. Main thread.
         */
        fun onPairingCodeChanged(code: String?) {}

        /**
         * The phone left the session on screen (`SEV_PHONE_ABSENT`). Its last frame is covered again by [picture] going
         * null, until a frame of the next session is drawn; the UI drops the touches it holds. Main thread.
         */
        fun onPhoneLeft() {}
    }

    /** The pairing code currently awaiting the user's Pair / Cancel, or null. */
    @Volatile var pairingCode: String? = null
        private set

    /**
     * Answer the pairing prompt: `CT_PAIR_CONFIRM` (accept = the codes match). One answer per
     * prompt — the prompt clears locally at once; the box clears its code when the bond completes
     * or is refused. False = no prompt outstanding or no session.
     */
    fun answerPairing(accept: Boolean): Boolean {
        val c = client ?: return false
        val code = pairingCode ?: return false
        logInfo("[PAIRING] user answered ${if (accept) "PAIR" else "CANCEL"} for code $code", tag = Logger.Tags.ADAPTR)
        pairingCode = null
        callback?.onPairingCodeChanged(null)
        setStatusText(if (accept) "Pairing..." else "Pairing cancelled")
        scope.launch(Dispatchers.IO) { c.sendPairConfirm(accept) }
        return true
    }

    /**
     * Observer for iPhone call state (iAP2 `callState` records reduced by [CallRoster]). Multiple can
     * be registered; fires on the main thread. This is the hook the call-audio path uses to arbitrate
     * focus against the media lane — see the seam note in OCBMANDROID.md.
     */
    fun interface CallStateListener {
        fun onCallPresentation(presentation: CallRoster.Presentation)
    }

    private val callStateListeners = mutableListOf<CallStateListener>()

    fun addCallStateListener(listener: CallStateListener) {
        synchronized(callStateListeners) { callStateListeners.add(listener) }
    }

    fun removeCallStateListener(listener: CallStateListener) {
        synchronized(callStateListeners) { callStateListeners.remove(listener) }
    }

    /** Last raw `callState` record seen this session (null = none / idle). */
    @Volatile var callState: CallState? = null
        private set

    /**
     * The view area iOS is drawing CarPlay into, from the video stream's own header
     * ([VideoSeam.onViewArea]): null until a session's first codec config, then every animation
     * step of a Dock resize. The pane in MainScreen lays itself over the rest of the frame from this,
     * so a switch asked for by Settings, the pane's button or CarPlay's own Dock button all look alike.
     */
    private val viewAreaState = MutableStateFlow<ViewAreaRect?>(null)
    val viewArea: StateFlow<ViewAreaRect?> = viewAreaState.asStateFlow()

    /** CarPlay's area of the split layout the last pushed config declared ([vehicleConfigSpec]); null = one full area. */
    @Volatile var declaredSplitArea: PixelRect? = null
        private set

    /** The last pushed config put CarPlay's Dock on the right (`rightHandDrive`); the drive side applies per connection. */
    @Volatile private var dockOnRight = false

    /** The saved settings the last pushed config was built from ([vehicleConfigSpec]). */
    @Volatile private var pushedSettings: SessionSettings? = null

    /** The settings the session in use was built with; null with no adapter session. Settings' exit prompt reads it. */
    val builtSettings: SessionSettings? get() = pushedSettings.takeIf { state != State.DISCONNECTED }

    /**
     * Taps on CarPlay's Dock ([CarPlayDock]), counted: the pane reads a new count as the driver leaving
     * the CarPlay app in front, the one app switch it can see ([onCarPlayTap]).
     */
    private val dockTapsState = MutableStateFlow(0)
    val dockTaps: StateFlow<Int> = dockTapsState.asStateFlow()

    /** The track and its playback for the split layout's media card: the media session's merge, as a flow. */
    private val nowPlayingState = MutableStateFlow(NowPlayingState.NONE)
    val nowPlaying: StateFlow<NowPlayingState> = nowPlayingState.asStateFlow()

    /** [callPresentation] as a flow, for the split layout's call card. */
    private val callPresentationState = MutableStateFlow<CallRoster.Presentation>(CallRoster.Presentation.None)
    val callPresentationFlow: StateFlow<CallRoster.Presentation> = callPresentationState.asStateFlow()

    /** The reduced call view the notification currently shows. */
    val callPresentation: CallRoster.Presentation get() = callNotificationHost?.presentation ?: CallRoster.Presentation.None

    /** Dashboard observer for [boxStatusText]. Multiple can be registered; fires on the main thread. */
    fun interface BoxStatusListener {
        fun onBoxStatus(text: String)
    }

    private val boxStatusListeners = mutableListOf<BoxStatusListener>()

    fun addBoxStatusListener(listener: BoxStatusListener) {
        synchronized(boxStatusListeners) { boxStatusListeners.add(listener) }
    }

    fun removeBoxStatusListener(listener: BoxStatusListener) {
        synchronized(boxStatusListeners) { boxStatusListeners.remove(listener) }
    }

    /**
     * Whether the live phone is on Wi-Fi, for Settings: 1 wireless, 0 USB, null unknown. The adapter's
     * projection mode decides when it names a transport, and MGMT_INFO's `transport` ([currentWifi]) only
     * before then: on the 11-01 bench a fresh Carlink labelled a wireless iPhone "Wired CarPlay", marked no
     * row connected and disabled Connect, while the adapter reported WIRELESS_CP.
     */
    val phoneOnWifi: Int?
        get() =
            when (projectionMode) {
                Ocbm.PM_WIRELESS_CP -> 1
                Ocbm.PM_WIRED_CP -> 0
                else -> currentWifi
            }

    /** The adapter says a phone is on it, over USB or Wi-Fi (`SEV_PHONE_PRESENT`); false with no session. */
    val phoneOnAdapter: Boolean get() = client?.phonePresent == true

    /** Which transport owns the box (CT_PROJ_MODE). `PM_NONE` until told. */
    @Volatile var projectionMode: Byte = Ocbm.PM_NONE
        private set

    /** Box subsystem liveness (CT_BOX_HEALTH). Meaningful only when [boxHealthKnown]. */
    @Volatile var boxHealth: Int = 0
        private set

    @Volatile var boxHealthKnown: Boolean = false
        private set

    /**
     * Listener for device management events. Unlike [Callback], multiple can be registered.
     */
    fun interface DeviceListener {
        fun onDeviceListChanged(devices: List<DeviceInfo>)
    }

    private val deviceListeners = mutableListOf<DeviceListener>()

    fun addDeviceListener(listener: DeviceListener) {
        synchronized(deviceListeners) { deviceListeners.add(listener) }
    }

    fun removeDeviceListener(listener: DeviceListener) {
        synchronized(deviceListeners) { deviceListeners.remove(listener) }
    }

    private fun notifyDeviceListeners() {
        val snapshot = synchronized(deviceListeners) { deviceListeners.toList() }
        snapshot.forEach { it.onDeviceListChanged(_pairedDevices) }
    }

    // Coroutine scope for async operations. SupervisorJob so one failed child cannot cancel the
    // whole scope — without it, every later launch silently no-ops and the session becomes a
    // permanent zombie. The handler logs instead of crashing.
    private val scopeExceptionHandler =
        CoroutineExceptionHandler { _, e ->
            logError("[SCOPE] Uncaught exception in session coroutine", tag = Logger.Tags.USB, throwable = e)
        }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + scopeExceptionHandler)

    // Serializes session lifecycle transitions (start/stop/restart/handleError). NOT reentrant —
    // internal callers already holding it must use the *Impl variants.
    private val lifecycleMutex = Mutex()

    // Set by release(); gates startImpl. Closes the zombie-start hole: an ATTACHED-intent start()
    // launched on the Activity's lifecycleScope could otherwise survive release() and drive the
    // released manager through a full connect, claiming USB from its replacement.
    @Volatile private var released = false

    private val currentState = AtomicReference(State.DISCONNECTED)
    val state: State get() = currentState.get()

    /** The status line last shown ([setStatusText]), for a screen that attaches to a live session (MainScreen seeds from it). */
    val statusText: String get() = lastStatusText

    private var callback: Callback? = null

    // ---- OCBM session -----------------------------------------------------------------------
    // One transport + one client PER SESSION, by contract: OcbmClient.stop() is terminal and a
    // bridge session has no reopen, so reconnecting means constructing a fresh pair. Both are
    // cheap — neither holds a Context or native resources beyond the bridge's socket.
    private var transport: RawBulkTransport? = null
    private var client: OcbmClient? = null

    /** The adapter's OCBM one-file install: its trial state, the gated confirm and the way back to stock. */
    val oneFileInstall = InstallSession({ client }, scope, confirmAllowed = BuildConfig.INSTALL_CONFIRM)

    /** What Settings › Phones' Connect shows after a press: working, then connected or not reached. */
    private val connectTracker = PhoneConnectTracker(scope, { adapterPhone.live })

    /** The Connect press being followed, or its outcome while it stands ([PhoneConnectTracker]). */
    val connectAttempt: StateFlow<ConnectAttempt?> get() = connectTracker.attempt

    /** The adapters that have carried a CarPlay session in their trial: one must have before its install finishes. */
    private val carPlaySessions = CarPlaySessionRecord(context.applicationContext)

    /** Settings › Adapter Config's "Remove stock CarPlay": the driver finishes a proven trial on purpose (Scott, 2 Nov). */
    val stockRemoval =
        StockRemover(
            proven = { finishBlocked(client?.let(::selfTestOf), carriedCarPlay()) },
            confirm = { oneFileInstall.confirmFinish() },
            scope = scope,
        )

    /**
     * Whether Settings offers Remove stock CarPlay for [install]: a trial, in a build that sends the confirm
     * ([mayConfirmInstall]). In one that doesn't, Yes ended in "The adapter refused it" when the app had (2 Nov bench).
     */
    fun offersStockRemoval(install: OneFileInstall): Boolean = mayConfirmInstall(install.mode, buildAllows = BuildConfig.INSTALL_CONFIRM)

    /** The first step of an update in steps the driver confirmed, kept across Carlink's restarts for its second step's line. */
    private val updateSteps = FirstStepRecord(context.applicationContext)

    /** Updating the adapter in use to a newer OCBM from Settings › Adapter Config (remote updates plan, U2). */
    val adapterUpdate =
        AdapterUpdateSession(
            host =
                object : UpdateHost {
                    override fun box(): UpdateBox? = client?.let(::updateBox)

                    override fun notNow(): String? = updateBlockedReason()

                    override fun updated() = oneFileInstall.refreshNow()

                    override fun carriedCarPlay(): Boolean = this@CarlinkManager.carriedCarPlay()

                    override fun confirmInstall(): Int? = oneFileInstall.confirmFinish()

                    override fun firstStep(): FirstStep? = updateSteps.read()

                    override fun keepFirstStep(step: FirstStep?) = updateSteps.write(step)
                },
            packages = AdapterUpdateStore(context.applicationContext),
            install = oneFileInstall.install,
            scope = scope,
            switches = AdapterUpdateSession.Switches(enabled = BuildConfig.ADAPTER_UPDATES, canFinish = BuildConfig.INSTALL_CONFIRM),
        )

    /** Pairing an iPhone on the connecting screen, when the adapter has no phone paired or none comes. */
    val phoneSetup =
        PhoneSetup(
            box =
                object : PhoneSetup.Box {
                    override fun info(): String? = client?.mgmtGetInfo()

                    override val gatesPairing: Boolean get() = client?.supportsPairWindow == true

                    override fun pairWindow(seconds: Int): Int? {
                        val arg = byteArrayOf((seconds and BYTE_MASK).toByte(), ((seconds shr Byte.SIZE_BITS) and BYTE_MASK).toByte())
                        return client?.mgmtAction(Ocbm.MGMT_PAIR_WINDOW, arg)
                    }

                    override fun wirelessUp(): Boolean? = if (boxHealthKnown) boxHealth and Ocbm.BH_CARPLAY_WIRELESS != 0 else null

                    override fun windowOpen(): Boolean? = if (boxHealthKnown) boxHealth and Ocbm.BH_PAIR_WINDOW != 0 else null
                },
            scope = scope,
        )

    /** A stock adapter (Carlinkit firmware) found instead: its conversion to OCBM, or the stick guide when the build's switch is off. */
    val stockConversion =
        StockConversion(
            images = InstallerImageStore(context.applicationContext),
            conversionOn = BuildConfig.STOCK_CONVERSION,
            scope = scope,
            usb =
                object : ConversionUsb {
                    override fun attached(accepts: (vendorId: Int, productId: Int) -> Boolean): Set<String> =
                        usbDevices().filter { accepts(it.vendorId, it.productId) }.map { it.deviceName }.toSet()

                    override fun searchAgain() {
                        scope.launch { startIfDisconnected("looking again for the adapter the conversion waits for") }
                    }

                    override fun openStick(deviceName: String) {
                        scope.launch(Dispatchers.IO) { openConversionStick(deviceName) }
                    }
                },
        )

    private fun usbDevices(): Collection<UsbDevice> = (context.getSystemService(Context.USB_SERVICE) as UsbManager).deviceList.values

    private val ocbmLog = ProbeLog.sub("ocbm")
    private val usbLog = ProbeLog.sub("usb")
    private val wifiLog = ProbeLog.sub("wifi")

    /**
     * The Wi-Fi link (Settings › Adapter Config › Adapter connection): the driver's choice of road, the link's mode, the
     * link key and the adapter's own Wi-Fi password (both sealed by the Keystore), and the last address it answered on.
     */
    val wifiLink: WifiLinkStore = WifiLinkStore.get(context)

    /**
     * The head unit's Wi-Fi while Wi-Fi is chosen and set up ([watchHeadUnitWifi]): one line each time it joins or leaves a
     * network, the search's wait for one, and the fair chance's on-network clock ([wifiChance]).
     */
    private val wifiWatch =
        HeadUnitWifiWatch(
            connectivity = { context.getSystemService(ConnectivityManager::class.java) },
            settings = { wifiLink.current },
            ssid = { HeadUnitWifi.currentSsid(context) },
            log = { logInfo(it, tag = Logger.Tags.USB) },
        ) { onLinkNetwork -> wifiChance.network(SystemClock.elapsedRealtime(), onLinkNetwork) }

    private val wifiSearch by lazy {
        WifiBoxSearch(WifiBoxFinder(context, wifiLink, wifiLog, logLine = { logInfo(it, tag = Logger.Tags.USB) }, waitForWifi = wifiWatch::await))
    }

    /**
     * Sends the link key to the adapter over whatever session is up (the AP link, or the hotspot link), and removes it. A
     * set-up runs on this manager's scope, Settings only awaiting it: a pane left mid-way can't cut it between the adapter
     * taking the key and this head unit keeping it.
     */
    val wifiSetup =
        WifiLinkSetup(wifiLink, ::wifiSetupSession, scope) { logInfo(it, tag = Logger.Tags.ADAPTR) }.also {
            // A link the adapter took, of either mode, or one removed: Wi-Fi's fair chance starts again.
            it.onChanged = { beginWifiChance(WifiChance.Trigger.LINK_CHANGED) }
        }

    /**
     * Reset connection by itself, once, after a Wi-Fi link set-up the driver made in Settings and the adapter took over USB
     * (the owner, 2 Dec; [LinkRestart]): the driver's Send and Set up ([sendHotspotLink], [setUpAdapterWifi]) and Wi-Fi chosen
     * again with its set-up kept here ([chooseLink], [followWifiRoad]). The reset is Settings' own ([cleanSlateReset]'s).
     */
    val linkRestart =
        LinkRestart(
            object : LinkRestart.Host {
                override fun session(): Int? = client?.takeIf { it.helloAcked && it.isRunning }?.let { clientGeneration }

                override fun overWifi(): Boolean = transport is WifiBulkTransport

                override fun wifiActive(): Boolean = wifiLink.current.wifiActive

                override fun offLink(): Boolean =
                    HeadUnitWifiWatch.offLinkNow(context.getSystemService(ConnectivityManager::class.java), wifiLink.current) { HeadUnitWifi.currentSsid(context) }

                override fun callOn(): Boolean = phoneCallActive

                override fun parked(): Boolean = isParked

                override fun reset(done: () -> Unit): Boolean = resetForLink(done)

                override fun after(
                    ms: Long,
                    block: () -> Unit,
                ) {
                    scope.launch(Dispatchers.IO) {
                        delay(ms)
                        block()
                    }
                }

                override fun log(line: String) = logInfo(line, tag = Logger.Tags.ADAPTR)
            },
            SystemClock::elapsedRealtime,
        )

    /**
     * The AP link's network asked of Android, internet not required (the plan's ADDENDUM 24 item 8): held while the AP link
     * is chosen and set up ([holdAdapterNetwork]), let go otherwise and at [release]. Nobody else ever holds it.
     */
    private val adapterNetwork =
        AdapterNetworkRequest(
            connectivity = { context.getSystemService(ConnectivityManager::class.java) },
            log = { logInfo(it, tag = Logger.Tags.USB) },
            settings = { wifiLink.current },
            ssid = { HeadUnitWifi.currentSsid(context) },
        )

    private val linkedOverState = MutableStateFlow<SessionRoute?>(null)

    /** How the live session reaches the adapter, and why not over Wi-Fi when the driver chose it; null with none. */
    val linkedOver: StateFlow<SessionRoute?> = linkedOverState.asStateFlow()

    /**
     * This start's settings and why its road isn't Wi-Fi as far as it got: its one route line ([logRoute]) and, at the
     * adapter's CT_HELLO_ACK, [linkedOver]. A new one at each start ([acquireTransport]), under the lifecycle lock.
     */
    @Volatile private var startRoute = StartRoute(WifiLinkSettings())

    private val wifiMissState = MutableStateFlow<SessionRoute.WifiSkip?>(null)

    /** Why the last Wi-Fi search found no adapter, cause by cause ([SessionRoute.missOf]); null once one did, or before any. */
    val wifiMiss: StateFlow<SessionRoute.WifiSkip?> = wifiMissState.asStateFlow()

    /**
     * This attempt's fair chance for Wi-Fi ([WifiChance]): begun at each trigger ([beginWifiChance]), it says when a start may
     * give Wi-Fi up for USB through the bridge ([usbVerdict]). In place of 3.33's one clock from the first miss, which a head
     * unit on no Wi-Fi network started in milliseconds and nothing but a Wi-Fi link reset (the owner's 30 Nov drive).
     */
    @Volatile private var wifiChance = WifiChance(WifiChance.Trigger.APP_START, SystemClock.elapsedRealtime())

    /** A search's refusals from the adapter's own address, told to this attempt's chance: two end the wait ([WifiChance.refused]). */
    private val refusalWatch = WifiBoxSearch.Watch { wifiChance.refused(SystemClock.elapsedRealtime(), UsbGateStamps.process.gates()) }

    /** M2: the next Wi-Fi search, while Wi-Fi mode lasts and nothing is linked ([keepLookingOnWifi]). */
    private var wifiSearchJob: Job? = null

    /**
     * A change of the link's settings starts an attempt under the new ones, and the one safety net under every wait
     * ([ConnectWatch]): on the emulator on 30 Nov the link removed during "USB in 20 s" ended the quiet search, and nothing
     * was scheduled for 4.5 minutes with the adapter on USB ([followLinkChanges], [watchConnect]).
     */
    private val connectWatch =
        ConnectWatch(
            object : ConnectWatch.Host {
                override fun sessionUp(): Boolean = client?.helloAcked == true

                override suspend fun endWait() =
                    lifecycleMutex.withLock {
                        if (state == State.DISCONNECTED) {
                            stopLookingOnWifi()
                            cancelReconnect()
                        }
                    }

                override suspend fun start(reason: String) {
                    // After a set-up over the adapter's set-up Wi-Fi has let that network go: it sets the link up mid-way.
                    setupNetwork.phase.first { it == SetupOverNetwork.Phase.IDLE || it == SetupOverNetwork.Phase.DONE }
                    startIfDisconnected(reason)
                }

                override fun log(line: String) = logInfo(line, tag = Logger.Tags.USB)
            },
        )

    /**
     * Why Carlink stays off on purpose until the next trigger, for the connect watch ([ConnectWatch.Look.held]): Disconnect
     * adapter or Close app, a handover, a stock adapter or a shared stick, USB refused or its prompt unanswered, a bridge too
     * old, settings being applied; null for none. Each start clears it ([startImpl]): an attach, the display on, a change of
     * the link, Reset connection and a reconnect's attempt are all starts.
     */
    @Volatile private var heldOff: String? = null

    /** Reboot adapter's own look for the adapter, should its attach broadcast not come ([rebootAdapter]). */
    @Volatile private var rebootWait: Job? = null

    /** M2: this session attached to a CarPlay session the adapter already ran ([attachToRunningSession]). */
    @Volatile private var attachedToRunning = false

    /**
     * M3: the first set-up over the adapter's own set-up network, for a head unit with no other session with it
     * ([SetupOverNetwork]). Settings › Adapter connection runs it ([setUpOverSetupNetwork]).
     */
    val setupNetwork = SetupOverNetwork(SetupNetworkPort(context, wifiLog), wifiLink, wifiLog)

    /**
     * Run the AP link's set-up over the adapter's set-up network on this manager's scope (a pane left mid-way doesn't cut
     * it), and on success look for the adapter on its own Wi-Fi, which the driver joins next (Settings shows its name and
     * password); the search finds it there by itself. The link's change starts that search ([followLinkChanges]), once the
     * set-up has let the set-up network go.
     */
    suspend fun setUpApOverSetupNetwork(band: ApBand): SetupOverNetwork.Result =
        detached("the set-up over the adapter's Wi-Fi") {
            val r = setupNetwork.runAp(band)
            if (r == SetupOverNetwork.Result.SENT) {
                wifiLink.setLink(AdapterLink.WIFI)
                beginWifiChance(WifiChance.Trigger.LINK_CHANGED)
            }
            r
        }

    /**
     * The hotspot link's set-up over the adapter's set-up network (offered again in round 3): as [setUpApOverSetupNetwork],
     * and on success look for the adapter on the phone's hotspot, where it goes next.
     */
    suspend fun setUpOverSetupNetwork(
        ssid: String,
        password: String,
    ): SetupOverNetwork.Result =
        detached("the set-up over the adapter's Wi-Fi") {
            val r = setupNetwork.run(ssid, password)
            if (r == SetupOverNetwork.Result.SENT) {
                wifiLink.setLink(AdapterLink.WIFI)
                beginWifiChance(WifiChance.Trigger.LINK_CHANGED)
            }
            r
        }

    /**
     * Settings › Adapter Config › Adapter connection: the driver's road. Choosing Wi-Fi gives it a fair chance from now; with
     * no session up, an attempt on the new road starts at once ([followLinkChanges]). Wi-Fi chosen again with its set-up kept
     * here (A3) restarts a session on USB on it once the adapter takes that set-up back ([LinkRestart.chosen]); any other road
     * ends what an earlier set-up left waiting.
     */
    fun chooseLink(link: AdapterLink) {
        val before = wifiLink.current
        if (link != before.link) {
            if (link == AdapterLink.WIFI && before.remembered) linkRestart.chosen() else linkRestart.replaced("${link.code} chosen")
        }
        wifiLink.setLink(link)
        if (link == AdapterLink.WIFI) beginWifiChance(WifiChance.Trigger.CHOSEN)
    }

    /**
     * Settings' Remove of the Wi-Fi link ([WifiLinkSetup.remove]), on this manager's scope: the question closing, or Settings
     * closing with the session a Remove over Wi-Fi ends, can't cut it before it forgets (the owner, 1 Dec, A4).
     */
    suspend fun removeWifiLink(): WifiLinkSetup.Removed =
        detached("the Wi-Fi link's removal") {
            linkRestart.replaced("the Wi-Fi link removed")
            wifiSetup.remove()
        }

    /**
     * The hotspot dialog's Send over the live session ([WifiLinkSetup.send]), then what Carlink does about that session
     * ([LinkRestart.setUp]: the reset once the adapter took it over USB), both on this manager's scope: a pane left
     * mid-way cuts neither.
     */
    suspend fun sendHotspotLink(
        ssid: String,
        password: String,
    ): LinkRestart.Answer =
        detached("the hotspot link's set-up") {
            val sent = wifiSetup.send(ssid, password)
            LinkRestart.Answer(sent, withContext(Dispatchers.IO) { linkRestart.setUp(LinkRestart.Action.HOTSPOT, sent) })
        }

    /** Set up of the adapter's Wi-Fi on [band] ([WifiLinkSetup.sendAp]), as [sendHotspotLink]. */
    suspend fun setUpAdapterWifi(band: ApBand): LinkRestart.Answer =
        detached("the AP link's set-up") {
            val sent = wifiSetup.sendAp(band)
            LinkRestart.Answer(sent, withContext(Dispatchers.IO) { linkRestart.setUp(LinkRestart.Action.AP, sent) })
        }

    /** Android's own USB prompt, for USB direct. */
    private val directUsbPermission by lazy { DirectUsbPermission(context) }

    private val directUsbState = MutableStateFlow(DirectUsb.IDLE)

    /** Where Carlink's own USB attempt stands: what the bridge's install panel goes by ([BridgePanel]). */
    val directUsb: StateFlow<DirectUsb> = directUsbState.asStateFlow()

    /** The live session takes MGMT_WIFI_LINK (CAP_WIFI_LINK); null with no session to ask. */
    val wifiLinkSupported: Boolean? get() = client?.takeIf { it.helloAcked }?.supportsWifiLink

    /**
     * With Wi-Fi chosen and set up, the head unit is known to be off the link's network (on no Wi-Fi network, or another):
     * what gets Wi-Fi back for a session on USB starts with joining it ([RouteText]). From the watch's last change.
     */
    val headUnitOffLink: Boolean get() = wifiLink.current.wifiActive && wifiWatch.offLink

    /** The set-up's view of the live session, whichever way it reached the adapter; null with none. */
    private fun wifiSetupSession(): WifiLinkSetup.Session? {
        val c = client?.takeIf { it.helloAcked && it.isRunning } ?: return null
        val overWifi = transport is WifiBulkTransport
        return object : WifiLinkSetup.Session {
            override val takesWifiLink: Boolean get() = c.supportsWifiLink
            override val overWifi: Boolean = overWifi

            override fun wifiLink(body: ByteArray): ByteArray? = c.mgmtAnswer(Ocbm.MGMT_WIFI_LINK, body, WIFI_LINK_ANSWER_MS)
        }
    }

    /** The hotspot picker's networks as the adapter's own station hears them ([AdapterScan]), over whatever session is up. */
    val hotspotScan = AdapterScan(::scanSession, log = { logInfo(it, tag = Logger.Tags.ADAPTR) }, forceWithheld = ::forcedScanWithheld)

    /** The live session's adapter lists the networks it hears; null with no session to ask. */
    val hotspotScanSupported: Boolean? get() = scanSession()?.takesScan

    /**
     * A phone call is on: iOS reports one, ringing, dialling, connecting, active or held (the call pane's state, the
     * `[CALL_STATE]` records), or the call's audio is up (the display-off logic's `call=`). The hotspot picker's scan
     * anyway (Refresh's forced scan), which restarts a phone's CarPlay, waits for it to end.
     */
    val phoneCallActive: Boolean get() = callActive() || callPresentationState.value != CallRoster.Presentation.None

    /**
     * A phone is in CarPlay on the adapter, or on its way in: the adapter names a projection (CT_PROJ_MODE) or says a phone
     * is on it (SEV_PHONE_PRESENT). The hotspot picker's scan anyway restarts that phone's CarPlay. With none it interrupts
     * nothing: with no link stored, the adapter's CarPlay Wi-Fi is up for as long as Carlink is connected, phone or no phone
     * (enigy/ocbm c55b93d), and only goes down and back for the scan.
     */
    val phoneInCarPlay: Boolean get() = projectionMode != Ocbm.PM_NONE || phoneOnAdapter

    /**
     * Why the hotspot picker's forced scan (MGMT_WIFI_SCAN FORCE), which takes CarPlay's Wi-Fi down and so restarts a phone's
     * CarPlay, mustn't go to the adapter now; null when it may. The picker's Refresh forces a scan only parked and with no
     * call; this is asked again as each FORCE is sent ([AdapterScan.force]), Refresh's asks again while busy included.
     */
    private fun forcedScanWithheld(): String? =
        when {
            phoneCallActive -> "a phone call is on"
            !isParked -> "the vehicle isn't known to be parked"
            else -> null
        }

    /**
     * The scan's view of the live session, whichever way it reached the adapter; null with none. MGMT_WIFI_SCAN goes only to
     * an adapter with CAP_WIFI_SCAN: one without answers nothing to the verb.
     */
    private fun scanSession(): AdapterScan.Session? {
        val c = client?.takeIf { it.helloAcked && it.isRunning } ?: return null
        return object : AdapterScan.Session {
            override val takesScan: Boolean get() = c.supportsWifiScan

            override fun wifiScan(kind: Byte): ByteArray? = c.mgmtAnswer(Ocbm.MGMT_WIFI_SCAN, WifiScan.request(kind), WIFI_SCAN_ANSWER_MS)
        }
    }

    // Wake lock to prevent CPU sleep during streaming. PARTIAL keeps the CPU running but lets
    // the screen turn off.
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val wakeLock: PowerManager.WakeLock =
        powerManager
            .newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "Carlink::UsbStreamingWakeLock",
            ).apply {
                // Non-reference-counted so the periodic refresh (a repeat acquire that restarts
                // the safety timeout) still fully releases on one release().
                setReferenceCounted(false)
            }

    // Renews the wake lock's safety timeout while a session is active; without it a continuous
    // session longer than the timeout silently lost the lock mid-drive.
    @Volatile private var wakeLockRefreshJob: Job? = null

    // ---- video ------------------------------------------------------------------------------

    /**
     * One video generation: a pipe, the renderer bound to a Surface, and the thread draining it.
     *
     * These three live and die together because [VideoRenderer] binds its `Surface` at
     * construction and its `consume` owns the codec for the life of the call. A new Surface
     * therefore means a new epoch, never a mutation of the old one.
     *
     * Note the asymmetry with audio, which is session-scoped: only video is surface-scoped, which
     * is exactly why `VideoSeam`'s pipe is swappable while the seam itself (holding the session's
     * decrypt key) is not.
     */
    private data class VideoEpoch(
        override val seq: Int,
        val pipe: SeamPipe,
        val renderer: VideoRenderer,
        val thread: Thread,
        /** Its renderer's side of the picture: the picture watchdog reads its first video. */
        val watch: PictureWatch,
        override val openedAtMs: Long,
        /** The wait the picture watchdog's rebuild opened it for ([EpochKeeper.Reopen.PICTURE]), else none. */
        override val rebuiltFor: Long = PictureGate.NONE,
        /** Opened without building ahead because the one before held a decoder built ahead with no phone ([EpochKeeper.Reopen.IDLE]). */
        override val idleDropped: Boolean = false,
    ) : EpochKeeper.Epoch {
        override val idleAheadSince: Long get() = renderer.idleAheadSince

        // Unread video in the pipe counts: a phone's VideoConfig waiting there would be closed with it, and the seam never re-sends it.
        override val hasVideo: Boolean get() = renderer.bytesIn.get() != 0L || pipe.available() > 0

        override fun firstVideoAt(wait: Long): Long = watch.firstVideoAt(wait)
    }

    @Volatile private var videoEpoch: VideoEpoch? = null
    private val videoEpochSeq =
        java.util.concurrent.atomic
            .AtomicInteger(0)

    @Volatile private var videoSurface: Surface? = null

    /** True when video start is deferred until a session exists and a valid Surface is present. */
    private var codecDeferred = true

    /** The phone's first frame, which lifts the loading screen: a wait started at each session, each phone's key, each phone leaving. */
    private val pictureGate = PictureGate()

    /**
     * The last stream's decoder setup, as its renderer configured for it: each new video epoch builds its decoder from it
     * before its stream ([VideoRenderer]), so a wake's first frame (the same phone, the same parameter sets) waits for no
     * decoder. Memory only, this manager's life; none for a new process.
     */
    private val streamSetups = StreamSetups()

    /**
     * The first frame the decoder drew for the phone's session now on, or null while there is none: what lifts the loading
     * screen and lets touch through (MainScreen, with [LoadingLift][com.carlink.ui.LoadingLift]). Set from the renderer's
     * thread as the frame is handed to the surface; reset on the USB read thread at the phone's first video key.
     */
    val picture: StateFlow<PictureWatch.FirstFrame?> get() = pictureGate.picture

    /**
     * The picture watchdog's last resort for this wait ([PictureWatchdog]): the screen lifts by 3.20's rule, at STREAMING,
     * with no frame, until the next session, phone or phone key.
     */
    val pictureFallback: StateFlow<Boolean> get() = pictureGate.fallenBack

    /**
     * The picture watchdog ([PictureWatchdog]) and a decoder built ahead with no phone ([IdleAheadWatch]), over the current
     * epoch: it decides, and [reopenVideoEpoch] does. Main thread ([watchPicture], [watchVideoStall], the phone's signs).
     */
    private val epochKeeper =
        EpochKeeper(
            pictureGate,
            object : EpochKeeper.Epochs {
                override val current: EpochKeeper.Epoch? get() = videoEpoch
                override val phoneKeyed: Boolean get() = streamingStamp.phoneKeyedIn(state)
                override val canBuildAhead: Boolean get() = streamSetups.buildAhead.on && streamSetups.last != null

                override fun reopen(
                    epoch: EpochKeeper.Epoch,
                    why: EpochKeeper.Reopen,
                    forWait: Long,
                ): Boolean = reopenVideoEpoch(epoch, why, forWait)

                override fun blame(epoch: EpochKeeper.Epoch) {
                    (epoch as? VideoEpoch)?.let { blameBuiltAhead(it.renderer) }
                }

                override fun keyframeSoon() = scheduleDelayedKeyframe()

                override fun fellBack(wait: Long) =
                    logWarn(
                        "[LIFECYCLE] still no frame of the phone's: the loading screen goes by STREAMING, as 3.20's did, until the " +
                            "next phone or session",
                        tag = Logger.Tags.VIDEO,
                    )
            },
        )

    @Volatile private var pictureDogJob: Job? = null

    /** Rebuilds a video epoch that takes access units and draws nothing (9 Nov bench). Main thread. */
    private val videoStall = VideoStallWatch()

    /**
     * The box's state at the bring-up SUBSCRIBE (mode, phone, first video key), held until it proves to be this
     * session's and not the last host's ([HelloReplay]); [helloReplayJob] ends the hold after [HELLO_REPLAY_HOLD_MS].
     */
    private val helloReplay = HelloReplay()

    @Volatile private var helloReplayJob: Job? = null

    /** When this phone's session reaches STREAMING: its media once keyed, or its key when its media came first. */
    private val streamingStamp = StreamingStamp()

    /**
     * The head unit's GPS for the phone (Settings › Vehicle › Car GPS for the iPhone), started and stopped by the box's
     * `{"kind":"location"}` records, which come only when Carlink pushed `location:`. Made by the first record.
     */
    @Volatile private var carGps: CarGpsFeed? = null
    private val hudRegion by lazy { HudRegion(context.applicationContext) }

    /** The truck's status for the phone (Settings › Vehicle), sent once the box says the phone asked for it. */
    private val vehicleStatusFeed = VehicleStatusFeed(scope, VehicleStore.get(context).shares) { values -> client?.sendVehicleStatus(values) ?: false }

    /** One-time [initialize] work (mic manager, MediaSession attach) has run. */
    private var initializedOnce = false

    /**
     * Who the connected phone is, from `CT_PHONE_IDENT` — the phone's own AirPlay SETUP plist.
     *
     * Keyed by lower-cased `deviceID` (the BR/EDR MAC), which is the join key against MGMT_INFO's
     * bonded list. Retained across the session so a device list rebuilt later still gets the name.
     */
    private val phoneNames = java.util.Collections.synchronizedMap(mutableMapOf<String, String>())

    /** The phone on the adapter: who it says it is (CT_PHONE_IDENT), and the one Settings marks Connected. */
    private val adapterPhone = AdapterPhone()

    private val _phoneNews = MutableStateFlow(0L)

    /**
     * Bumped when the adapter says which phone is on it, or that none is, or how it is connected (CT_PHONE_IDENT,
     * SEV_PHONE_PRESENT/ABSENT, CT_PROJ_MODE), so Settings reads it at once (11-03 bench: on its 1 s poll the Phones page
     * lagged a switch, while the Connect outcome, which it follows directly, ran ahead and the two rows contradicted
     * each other).
     */
    val phoneNews: StateFlow<Long> = _phoneNews.asStateFlow()

    /**
     * Durable known-device history. Survives process death; cleared only by the user or by clearing
     * app storage. This is what lets the list render before any adapter session exists.
     */
    private var knownStore: KnownDeviceStore? = null

    // Keeps the connected phone's "Last seen" current through its session ([keepLastSeen]).
    private var lastSeenJob: Job? = null

    /**
     * The device the box should prefer when it initiates a reconnect, or null for
     * "follow most-recently-connected".
     *
     * Persisted here today; the box-side verb that acts on it is Phase 3. Storing it now is not
     * speculative — the ordering it drives is already visible in the list.
     */
    val preferredBtMac: String? get() = knownStore?.snapshot?.preferredMac

    /** Command verbs already logged as unhandled, so each is named once rather than per arrival. */
    private val unhandledCommands = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /** AAOS drive-state source. Null off automotive; see [DriveStateMonitor]. */
    private var driveMonitor: DriveStateMonitor? = null

    /** The truck is being driven, as AAOS says (UX restrictions). False off automotive. */
    val isDriving: Boolean get() = driveMonitor?.driving == true

    /**
     * The truck is known to be parked: AAOS's car service is connected and its last reading needs no distraction
     * optimization. False off automotive, before the car service answers, and once it's lost, so not knowing counts
     * as moving ([DriveStateMonitor.parked]). What parked-only actions wait for: route A's video, the adapter and
     * bridge updates, Copy logs.
     */
    val isParked: Boolean get() = driveMonitor?.parked == true

    /** NAVIGATION app-focus claim, edge-driven from route guidance. Null off automotive. */
    private var appFocusClaimer: AppFocusClaimer? = null

    /** CallStyle notification for iPhone calls; answer/decline/hang-up route to [sendTelephony]. */
    private var callNotificationHost: CallNotificationHost? = null

    /** Whether MainActivity (the projection) is on screen; the call card stays out of its way while it is. */
    @Volatile private var appVisible = true

    /**
     * MainActivity started or stopped. While Carlink is on screen CarPlay's own call screen is the
     * call UI, so the Android call card is not posted (on AAOS a call card stays heads-up over the
     * projection until it is acted on). Main thread.
     */
    fun setAppVisible(visible: Boolean) {
        appVisible = visible
        callNotificationHost?.setAppVisible(visible)
        connectTimer.appVisible(visible, SystemClock.elapsedRealtime()) // ledger
    }

    /**
     * This host session's identity on the wire, sent in every CT_HELLO this manager's clients make.
     *
     * Random per manager instance, never zero (0 is the wire's "not supplied"). It exists so the box
     * can tell a REPLACEMENT host from a reattaching one: a process killed without CT_STOP leaves the
     * box believing a host is present, and a relaunch inside the heartbeat grace keeps that belief
     * alive from the new process — so projection is never re-armed and the session comes up with no
     * A/V. Verified on hardware before the fix; see OCBMANDROID.md.
     *
     * Stable across USB blips (a reattach is the same host), rotated ONLY by [cleanSlateReset] —
     * whose whole point is that the box must see a new host, not a reattaching one.
     */
    @Volatile private var instanceNonce: Int = HostInstanceNonce.fresh()

    /** The nonce the next CT_HELLO will carry. Exposed for logs and tests. */
    val hostInstanceNonce: Int get() = instanceNonce

    private var actualSurfaceWidth = 0
    private var actualSurfaceHeight = 0

    // ---- audio ------------------------------------------------------------------------------
    // Session-scoped (as in the reference implementation, where only the video renderer is
    // surface-scoped). MediaAudioPlayer holds a resting AUDIOFOCUS_GAIN so AAOS has an owner to return
    // to; VoiceRouter takes per-purpose transient focus with distinct listener identities,
    // because AAOS CarAudioFocus keys on the listener object.
    private var mediaPlayer: MediaAudioPlayer? = null
    private var voiceRouter: VoiceRouter? = null

    // ---- microphone -------------------------------------------------------------------------
    private var microphoneManager: MicrophoneCaptureManager? = null

    @Volatile private var isMicrophoneCapturing = false

    // Negotiated by the box and delivered on CT_UPLINK. Never guessed: a wrong rate here is a
    // pitch-shifted uplink that Siri mishears with no error anywhere.
    @Volatile private var micRate = 16000

    @Volatile private var micChannels = 1

    @Volatile private var micCodec = MicProfile.CODEC_PCM

    /** The input the running capture was pinned to (null = the OS's choice), so a call can tell whether to move it. */
    @Volatile private var micInput: android.media.AudioDeviceInfo? = null

    // Dedicated single-thread scheduler for the 20 ms mic send cadence. Deliberately NOT
    // shared-pool coroutines (broke mic timing — revisions [19]/[21]). A single-thread executor
    // also serializes old/new tasks across format switches, and the generation token skips stale
    // queued runs entirely.
    private val micSendExecutor =
        java.util.concurrent
            .ScheduledThreadPoolExecutor(1) { r ->
                Thread({
                    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO)
                    r.run()
                }, "MicSend")
            }.apply { removeOnCancelPolicy = true }
    private var micSendFuture: java.util.concurrent.ScheduledFuture<*>? = null

    private val micSendGeneration =
        java.util.concurrent.atomic
            .AtomicInteger(0)

    // ---- MediaSession -----------------------------------------------------------------------
    // Service-scope-owned. This manager only borrows access — [initialize] attaches the transport
    // callback, [release] detaches it. Resolved DYNAMICALLY: if the system restarts the MBS
    // mid-run, a cached reference dangles and every update silently early-returns.
    private val mediaSessionEnabled = injectedMediaSessionManager != null
    private val mediaSessionManager: MediaSessionManager?
        get() = if (mediaSessionEnabled && !released) MediaSessionManager.instance() else null

    private var attachedMediaControlCallback: MediaSessionManager.MediaControlCallback? = null

    private var frameIntervalJob: Job? = null

    /** Current phone type. Null when no phone is connected. */
    @Volatile var currentPhoneType: PhoneType? = null
        private set

    // ---- reconnect / escalation -------------------------------------------------------------
    @Volatile private var reconnectJob: Job? = null

    // The coroutine running [startImpl] now (or the last one, done); [disconnect] cancels it.
    @Volatile private var startingJob: Job? = null
    private val reconnects = ReconnectBudget(MAX_RECONNECT_ATTEMPTS, INITIAL_RECONNECT_DELAY_MS, MAX_RECONNECT_DELAY_MS, RECONNECT_STABLE_MS)

    // ---- head unit display power ([DisplayOff]) ---------------------------------------------
    // The display as MainActivity last reported it; the grace wait after it went off; dormant once that wait ended
    // the session (no starts, no reconnects until the display is on); and the settle before connecting on a wake.
    @Volatile private var displayOn = true

    @Volatile private var displayOffJob: Job? = null

    @Volatile private var dormantForDisplayOff = false

    /** Dormant since the display stayed off ([endForDisplayOff]) until it is on again: the bench's flicker starts from here. */
    val dormant: Boolean get() = dormantForDisplayOff

    /**
     * The connect ledger's timer (M2): told what happened, after it happened, by the calls marked "ledger" here and by the
     * screen's picture ([pictureShown]). It only watches; nothing it does changes how Carlink connects. Each connect it
     * ends goes to the ledger on the head unit ([ConnectLedgerStore]) and into the log.
     */
    private val connectTimer: ConnectTimer =
        ConnectTimer(
            processStartMs = android.os.Process.getStartElapsedRealtime(),
            commit = { record ->
                ConnectLedgerStore.get(context).add(record)
                logInfo("[LEDGER] ${ConnectLedgerText.line(record)}", tag = Logger.Tags.USB)
            },
            schedule = { atMs ->
                scope.launch {
                    delay((atMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
                    connectTimer.tick(SystemClock.elapsedRealtime())
                }
            },
            note = { logInfo(it, tag = Logger.Tags.ADAPTR) },
            lastExit = { LastExit.read(context) },
        ).also {
            // MainActivity builds the manager as its screen comes up, after its onStart: in front from now.
            it.appVisible(true, SystemClock.elapsedRealtime())
        }

    /** The adapter's USB attaches ([onUsbDeviceAttached]): a not-listed wake connects at one, and the adapter search looks again. */
    private val usbAttaches = UsbAttaches()

    /** The starts, the display wake's and the undo of one a display OFF cut short ([WakeStarts]). */
    private val starts =
        WakeStarts(
            scope,
            lifecycleMutex,
            object : WakeStarts.Host {
                override fun stateName(): String = state.name

                override fun disconnected(): Boolean = state == State.DISCONNECTED

                override fun connecting(): Boolean = state == State.CONNECTING

                override fun subscribed(): Boolean = client?.subscribed == true

                override fun released(): Boolean = released

                override fun displayOn(): Boolean = displayOn

                override fun adapterListed(): Boolean = BridgeBulkTransport.findAdapter(context) != null

                override fun cancelReconnect() = this@CarlinkManager.cancelReconnect()

                override suspend fun start(helloMs: Long) = startImpl(helloMs)

                override fun stop() = stopImpl()

                override fun log(line: String) = logInfo(line, tag = Logger.Tags.USB)

                override fun wakeConnecting(
                    displayOnMs: Long,
                    adapterListed: Boolean,
                ) = connectTimer.wake(displayOnMs, adapterListed, SystemClock.elapsedRealtime()) // ledger
            },
            attaches = usbAttaches,
        )

    /** The adapter's boot radio preload state, logged once per session. */
    private val preloadNote = PreloadNote()

    private var hadPriorSession: Boolean = false
    private var consecutiveNoResponse: Int = 0
    private var shortLivedStreamingCount: Int = 0
    private var lastStreamingStartMs: Long = 0L

    // ---- surface debounce -------------------------------------------------------------------
    private var surfaceUpdateJob: Job? = null
    private var pendingSurface: Surface? = null
    private var pendingSurfaceWidth: Int = 0
    private var pendingSurfaceHeight: Int = 0
    private var pendingCallback: Callback? = null

    // ---- media metadata ---------------------------------------------------------------------
    private var lastMediaSongName: String? = null
    private var lastMediaArtistName: String? = null
    private var lastMediaAlbumName: String? = null
    private var lastMediaAppName: String? = null
    private var lastMediaGenre: String? = null
    private var lastMediaComposer: String? = null
    private var lastTrackNumber: Int = 0
    private var lastTrackCount: Int = 0
    private var lastAlbumCover: ByteArray? = null
    private var lastDuration: Long = 0L
    private var lastPosition: Long = 0L

    /** `elapsedRealtime()` when [lastPosition] last came from the phone, so the media card can run it forward; 0 = never. */
    private var lastPositionAtMs: Long = 0L
    private var lastIsPlaying: Boolean = true

    /** The phone's last `playbackStatus`, for [logPlayStatusChange]; null until the first record that carries one. */
    private var lastPlayStatus: Int? = null

    private val trackSequence = TrackSequence()
    private var titleDeadline: Job? = null
    private var skipAtMs: Long? = null

    /** `elapsedRealtime()` when a song length last arrived; a title change right after it keeps that length ([TrackChangeHold.lengthLedTitle]). */
    private var lastLengthAtMs: Long = 0L

    /**
     * Album art arrives out of band from the track that references it, so it is cached by id
     * until the two meet.
     *
     * Match on `artworkId and 0xFF`: the wire id is ONE byte while `nowPlaying.artworkId` is the
     * full iAP2 integer. A full-int comparison silently dropped every artwork with an id ≥ 256 —
     * a bug already paid for once on the macOS host.
     */
    private val artworkById = HashMap<Int, ByteArray>()

    @Volatile private var pendingArtworkId: Int? = null

    // ---- device list ------------------------------------------------------------------------
    @Volatile private var _pairedDevices: List<DeviceInfo> = emptyList()

    private val deviceListLock = Any()

    // MAC -> elapsedRealtime expiry. Forgetting a device restarts the box's wireless stack, and
    // its device list during that window still contains the device; suppress the MAC from merges
    // until expiry or the card resurrects seconds after the user removed it.
    private val recentlyForgotten = mutableMapOf<String, Long>()

    /**
     * Atomically mutate the device list under [deviceListLock], filtering out recently-forgotten
     * MACs. Returns the committed list.
     */
    private fun mutateDeviceList(mutation: (List<DeviceInfo>) -> List<DeviceInfo>): List<DeviceInfo> {
        synchronized(deviceListLock) {
            val now = SystemClock.elapsedRealtime()
            recentlyForgotten.entries.removeIf { it.value <= now }
            var next = mutation(_pairedDevices)
            if (recentlyForgotten.isNotEmpty()) {
                next = next.filter { it.btMac !in recentlyForgotten }
            }
            _pairedDevices = next
            return next
        }
    }

    /**
     * MACs the box currently holds a bond for, from the last `MGMT_INFO`.
     *
     * Kept SEPARATE from [_pairedDevices] on purpose. That list now also carries history-only
     * entries, so any membership question asked of it would be wrong — most sharply the
     * single-bonded-device heuristic below, which would see two entries for a user with one phone
     * and silently stop marking it Connected.
     */
    @Volatile private var bondedMacs: Set<String> = emptySet()

    // This session's MGMT_INFO has said which phones the adapter is paired with ([canForget]).
    @Volatile private var bondsRead = false

    /**
     * Forget can reach the adapter: the link is up and this session's bond list has been read. Unplugged, every
     * phone looked unpaired and Forget only dropped Carlink's history, leaving the adapter's pairing (bench, 5 Nov).
     */
    val canForget: Boolean get() = client != null && bondsRead

    /**
     * This session's MGMT_INFO says the adapter holds no paired phone. btd keeps such an adapter pairable with no window
     * (`pairing_allowed = window || bonds == 0`), so BH_PAIR_WINDOW stays set and Settings shows pairing open with no
     * countdown (9 Nov bench: it counted down to 0:00 and stayed there).
     */
    val noPhoneBonded: Boolean get() = client != null && bondsRead && bondedMacs.isEmpty()

    /** The adapter's list of paired wireless devices. */
    val pairedDevices: List<DeviceInfo> get() = _pairedDevices

    /** BT MAC of the currently connected phone (null if none). */
    val connectedBtMac: String? get() = adapterPhone.shown

    /** 0 = wired, 1 = wireless, null = unknown. */
    @Volatile var currentWifi: Int? = null
        private set

    /** Clears cached media metadata to prevent stale data on reconnect. */
    private fun clearCachedMediaMetadata() {
        lastMediaSongName = null
        lastMediaArtistName = null
        lastMediaAlbumName = null
        lastMediaAppName = null
        lastMediaGenre = null
        lastMediaComposer = null
        lastTrackNumber = 0
        lastTrackCount = 0
        lastAlbumCover = null
        lastDuration = 0L
        lastPosition = 0L
        lastPositionAtMs = 0L
        lastIsPlaying = true
        lastPlayStatus = null
        nowPlayingState.value = NowPlayingState.NONE
        titleDeadline?.cancel()
        trackSequence.reset()
        skipAtMs = null
        lastLengthAtMs = 0L
        synchronized(artworkById) { artworkById.clear() }
        pendingArtworkId = null
        adapterPhone.clearShown()
        currentWifi = null
    }

    // LogCallback for Java/legacy components — routes to Logger with proper tags
    private val logCallback =
        object : LogCallback {
            override fun log(message: String) {
                this@CarlinkManager.log(message)
            }

            override fun log(
                tag: String,
                message: String,
            ) {
                Logger.d(message, tag)
            }

            override fun logPerf(
                tag: String,
                message: String,
            ) {
                if (Logger.isDebugLoggingEnabled() && Logger.isTagEnabled(tag)) {
                    Logger.d(message, tag)
                }
            }
        }

    /**
     * Initialize the manager with a Surface and actual surface dimensions.
     *
     * Preconditions and call contract:
     * - Must be called from the main thread.
     * - Safe to call repeatedly (size changes go through a 150 ms debounce).
     * - The callback reference is retained until the next initialize() call or [release].
     * - The FIRST call bypasses the debounce; only subsequent calls coalesce.
     */
    fun initialize(
        surface: Surface,
        surfaceWidth: Int,
        surfaceHeight: Int,
        callback: Callback,
    ) {
        // Round to even — 4:2:0 chroma subsampling cannot express an odd dimension.
        val evenWidth = surfaceWidth and 1.inv()
        val evenHeight = surfaceHeight and 1.inv()

        actualSurfaceWidth = evenWidth
        actualSurfaceHeight = evenHeight

        // Config resolution was pre-computed from stable WindowMetrics in MainActivity. Do NOT
        // override with surface dimensions — SurfaceView size oscillates during Compose layout
        // because systemBars insets apply asynchronously on AAOS.
        logInfo(
            "[RES] Using resolution ${config.width}x${config.height} (surface: ${evenWidth}x$evenHeight)",
            tag = Logger.Tags.VIDEO,
        )

        // Do NOT use reference equality to decide the Surface is "the same". After the app goes
        // to background the Java object may be identical while the native BufferQueue has been
        // destroyed and recreated — rendering into it yields "BufferQueue has been abandoned".
        // Keyed on one-time setup having run, NOT on a live decoder. Under riddleBox the renderer
        // existed from the first call so this branch was equivalent — but the epoch is now only
        // created once a SESSION exists, and MainScreen re-calls initialize() on every surface or
        // container-size change. Without this flag every pre-session call would redo the one-time
        // work below, rebuilding the mic manager and re-attaching the MediaSession callback.
        if (initializedOnce) {
            pendingSurface = surface
            pendingSurfaceWidth = evenWidth
            pendingSurfaceHeight = evenHeight
            pendingCallback = callback

            surfaceUpdateJob?.cancel()
            surfaceUpdateJob =
                scope.launch {
                    delay(SURFACE_DEBOUNCE_MS)

                    val finalSurface = pendingSurface ?: return@launch
                    val finalCallback = pendingCallback ?: return@launch

                    logInfo(
                        "[LIFECYCLE] Surface stabilized at ${pendingSurfaceWidth}x$pendingSurfaceHeight",
                        tag = Logger.Tags.VIDEO,
                    )

                    checkSurfaceDimensions()

                    this@CarlinkManager.callback = finalCallback
                    // A new screen over a live session (a rebuilt activity adopted this manager) heard nothing
                    // since it was seeded; bring it up to date rather than wait for the next change.
                    replayTo(finalCallback)
                    this@CarlinkManager.videoSurface = finalSurface

                    // A new Surface is a new epoch: retire the old one first so its codec is
                    // released before a second is configured. This VPU's codec pool is small.
                    retireVideoEpoch("surface changed")
                    if (client?.lanes != null) openVideoEpoch(finalSurface)
                }
            return
        }

        this.callback = callback
        this.videoSurface = surface
        initializedOnce = true

        logInfo(
            "[RES] Initializing with surface ${evenWidth}x$evenHeight @ ${config.fps}fps, ${config.dpi}dpi",
            tag = Logger.Tags.VIDEO,
        )

        // Video starts when a session exists AND a Surface is valid; both orders happen.
        codecDeferred = true

        // Load the remembered devices. On IO because it reads a file, and NOT under lifecycleMutex
        // so it cannot serialise against start(). This is what makes the list appear before any
        // adapter session exists — the requirement's "shouldn't wait to populate until a device
        // connects".
        knownStore =
            KnownDeviceStore(context).also { store ->
                scope.launch(Dispatchers.IO) {
                    val snap = store.load()
                    // Seed the in-memory name cache so a session that starts before the first
                    // MGMT_INFO still labels its phone.
                    snap.devices.values.forEach { d -> d.name?.let { phoneNames[d.mac] = it } }
                    withContext(Dispatchers.Main) { rebuildDeviceList() }
                }
            }

        // Drive state is vehicle state, not UI state, so it is owned here rather than in Compose
        // (unlike night mode, which rides isSystemInDarkTheme). The monitor primes itself on
        // connect, and setLimitedUI no-ops until a client exists, so an early edge is not lost —
        // onSessionKeyed re-pushes the current value.
        driveMonitor =
            DriveStateMonitor(context).also { m ->
                m.onDriveStateChanged = { driving ->
                    DrivingState.set(driving)
                    setLimitedUI(driving)
                }
                m.onParkedChanged = { parked -> videoPlayback.onParked(parked) }
                m.start()
            }
        watchCarPlayLimit()
        appFocusClaimer = AppFocusClaimer(context).also { it.start() }
        callNotificationHost = CallNotificationHost(context) { idx -> sendTelephony(idx) }
        callNotificationHost?.setAppVisible(appVisible)

        microphoneManager =
            MicrophoneCaptureManager(context, logCallback).also { mgr ->
                // Wiring this is NOT optional. MicrophoneCaptureManager invokes it and nothing
                // else clears our flag, so without it a fatal AudioRecord error leaves the
                // pipeline dead-but-"capturing": isMicrophoneCapturing stays true, the 20 ms
                // timer keeps pushing, readChunk() returns null forever, and the next gate-on
                // early-returns — Siri or a whole phone call silent until the box cycles the
                // gate. Its contract forbids a synchronous stop() (that would join the calling
                // thread), hence the scope hop.
                mgr.onCaptureError = { why -> scope.launch { onMicCaptureDied(why) } }
            }

        // MediaSession lifetime is owned by MainActivity. We only attach our transport-control
        // callback so routed Play/Pause/Skip reach the box. Never construct a MediaSessionManager
        // here — that bypasses the app-scope ownership invariant and resurrects the
        // blank-homescreen-card bug.
        val session = mediaSessionManager
        if (session != null) {
            val transportCallback =
                object : MediaSessionManager.MediaControlCallback {
                    override fun onPlay() {
                        // The car's own play() (boot autoplay, media power back, Media Center) lands
                        // some 40 s before the phone is connected (drive log 10-25 22:06) and used to
                        // be dropped by sendMediaButton for want of a client. Remembered instead, and
                        // delivered when the phone reports its music ([ConnectPlay]).
                        if (state != State.STREAMING) {
                            val from = mediaSessionManager?.lastCommandSender ?: "the car"
                            connectPlay.defer(from)
                            logInfo("[MEDIA] play from $from before CarPlay is up — deferred until the phone reports its music", tag = Logger.Tags.MEDIA_SESSION)
                            return
                        }
                        sendMediaButton(Ocbm.MEDIA_BTN_PLAY)
                    }

                    override fun onPause() {
                        sendMediaButton(Ocbm.MEDIA_BTN_PAUSE)
                    }

                    override fun onStop() {
                        // The car stops the old source when its primary source changes — after a
                        // steering-wheel skip the car also gave to the radio (10-25 11:26), or when
                        // the driver picked another source. The music is left to the phone either
                        // way: if the new source plays, the audio focus loss pauses the phone
                        // (onLanesArmed); if it does not, there is nothing to pause for. Answering
                        // with a Pause here was what silenced the music after a skip (1.00).
                        logInfo("[MEDIA_SESSION] stop from the car (its primary source changed) — music left to the phone; a focus loss pauses it", tag = Logger.Tags.MEDIA_SESSION)
                    }

                    override fun onSkipToNext() {
                        sendMediaButton(Ocbm.MEDIA_BTN_NEXT)
                    }

                    override fun onSkipToPrevious() {
                        sendMediaButton(Ocbm.MEDIA_BTN_PREV)
                    }

                    override fun onPlayPause() {
                        sendMediaButton(Ocbm.MEDIA_BTN_PLAY_PAUSE)
                    }

                    /**
                     * Headset-hook short press is call-aware, the way Android's own dispatcher
                     * treats it: answer a ringing call, otherwise toggle playback. It never ENDS a
                     * call — a mis-press hanging up is worse than one pausing music.
                     */
                    override fun onHeadsetHook() {
                        if (callPresentation is CallRoster.Presentation.Incoming) {
                            sendTelephony(Ocbm.TEL_ANSWER)
                        } else {
                            sendMediaButton(Ocbm.MEDIA_BTN_PLAY_PAUSE)
                        }
                    }

                    override fun onVoiceAssist() {
                        requestSiri()
                    }

                    // [SWC] Read by the routing watch as a wheel press arrives (main); it changes nothing. The phone's
                    // music is what the session reports to the car, which sends the wheel to the source that plays.
                    // Lock-free reads only, since a HUD-service skip is watched before Media3 runs it: the call is
                    // phoneCallActive without VoiceRouter's lock, which is held while a voice sink is built or released.
                    override fun countsWheelPress(): Boolean =
                        WheelRoutingWatch.counts(
                            streaming = state == State.STREAMING,
                            holdsFocus = mediaPlayer?.holdsFocus == true,
                            musicPlaying = lastIsPlaying,
                            inCall = callPresentationState.value != CallRoster.Presentation.None || voiceRouter?.callAudioUp == true,
                        )

                    // [SWC] The song info hint pops up only when this says parked: the live drive monitor, never
                    // DrivingState, which can stay parked after Carlink closes while parked and reopens while moving.
                    // No monitor: false, so quiet.
                    override fun knownParked(): Boolean = isParked
                }
            attachedMediaControlCallback = transportCallback
            session.setMediaControlCallback(transportCallback)
            logInfo("MediaSession transport callback attached", tag = Logger.Tags.ADAPTR)
        } else {
            logInfo("MediaSession not provided (owner skipped)", tag = Logger.Tags.ADAPTR)
        }

        logInfo("CarlinkManager initialized (OCBM)", tag = Logger.Tags.ADAPTR)
        checkCallPathIfNeeded()
    }

    /**
     * Start the OCBM session.
     *
     * Runs under [lifecycleMutex] on Dispatchers.IO: the body performs blocking USB opens and
     * writes. Main-safe to call from anywhere.
     */
    suspend fun start() =
        lifecycleMutex.withLock {
            withContext(Dispatchers.IO) { startImpl() }
        }

    /**
     * [start], but only if nothing has started meanwhile — checked under the lifecycle lock, so two
     * triggers for the same attach (the broadcast and an attach intent, or the reboot fallback) can't
     * tear down the session the first one just began ([startImpl] restarts a live client).
     */
    suspend fun startIfDisconnected(reason: String): Unit = starts.startIfDisconnected(reason)

    /**
     * Find the adapter and open it through the USB bridge, or null if we should abandon the start.
     *
     * With the bridge installed and USB bridge chosen, the default, this is the way Carlink has always connected:
     * no USB permission or dialog of its own. Otherwise [acquireByRoutes]: Wi-Fi, or Android asked for the adapter
     * directly (USB direct, back on 24 Nov), whose refusal brings up the bridge's setup panel when the bridge app is
     * chosen; MainActivity starts again once the bridge is installed.
     *
     * The [released] re-checks in [acquireBridgeTransport] matter: finding the adapter can take
     * ~30 s and the permission prompt up to 30 s more, and `release()` runs OUTSIDE [lifecycleMutex],
     * so the flag can flip under an in-flight start. Without them a released manager goes on to open
     * the adapter and bring up a full session — a zombie holding it against its own replacement.
     */
    private suspend fun acquireTransport(): RawBulkTransport? {
        val settings = wifiLink.current
        val bridge = CarlinkBridge.isInstalled(context)
        startRoute = StartRoute(settings)
        // USB bridge, the default, with the bridge there: exactly the way Carlink has always connected, and no route line.
        if (settings.link == AdapterLink.USB_BRIDGE && bridge) return acquireBridgeTransport()
        return acquireByRoutes(settings, bridge)
    }

    /**
     * This start's one route line ([StartRoute.lineFor]): a USB road's as the start takes it, after which nothing else is
     * tried; Wi-Fi's at its CT_HELLO_ACK, since a Wi-Fi link that gets none still hands on to the bridge ([helloed]).
     */
    private fun logRoute(route: ConnectOrder.Route) {
        startRoute.lineFor(route)?.let { logInfo(it, tag = Logger.Tags.USB) }
    }

    /**
     * The other ways ([ConnectOrder]): Wi-Fi first when it is chosen and set up, then the bridge only when installed; USB
     * with no bridge installed (or USB direct chosen) asks Android for the adapter itself. The bridge is never asked for
     * once Wi-Fi or USB direct is chosen. A handover to another app (a bridge's) leaves the adapter alone on every road.
     * In Wi-Fi mode a USB road is taken only once Wi-Fi has had its fair chance ([usbVerdict]), asked as the road is reached,
     * after this start's own search, and a USB road that fails leaves the Wi-Fi search going ([keepLookingOnWifi]).
     */
    private suspend fun acquireByRoutes(
        settings: WifiLinkSettings,
        bridge: Boolean,
    ): RawBulkTransport? {
        if (bridge && handedOver()) return null
        val routes = ConnectOrder.routes(settings, bridge)
        // USB only (not chosen, or not set up): the USB road reports its own failures, as always.
        if (ConnectOrder.Route.WIFI !in routes) return acquireUsbRoute(routes.first(), settings)
        // The start's own search: the quiet one stops (unless this start is its hand-over), so two searches never link at once.
        if (currentCoroutineContext()[CoroutineName]?.name != QUIET_SEARCH) wifiSearchJob?.cancel()
        val wifi = wifiFirst(bridge)
        if (wifi != null || released) return wifi
        // USB only once Wi-Fi's fair chance is over; until then the quiet search hands over when it is.
        val usb = routes.firstOrNull { it != ConnectOrder.Route.WIFI }
        if (usb != null && usbVerdict().usb) return acquireUsbRoute(usb, settings).also { if (it == null) usbFailedInWifiMode() }
        val words = RouteText.statusLine(wifiMissState.value, settings.linkedMode, usbInMs())
        logWarn("[WIFI] no way to the adapter this start: $words (bridge installed=$bridge)", tag = Logger.Tags.USB)
        handleFailedStart(words)
        keepLookingOnWifi()
        return null
    }

    /**
     * Wi-Fi's turn in a start: its own search ([acquireWifiTransport]), or none when Wi-Fi's fair chance is already over and
     * the quiet search looked to the last moment ([bridge] there to go on to): then on to USB, the last miss its cause.
     */
    private suspend fun wifiFirst(bridge: Boolean): RawBulkTransport? {
        if (bridge && foundOnWifi == null && usbVerdict().usb) {
            startRoute.missed(wifiMissState.value ?: SessionRoute.WifiSkip.NOT_FOUND)
            return null
        }
        return acquireWifiTransport()
    }

    /**
     * A USB road ([route]): in Wi-Fi mode, taken as Wi-Fi's fair chance allows it, with the real reason and time logged
     * ([WifiChance.usbLine]) and the Wi-Fi search kept going beside its waits ([acquireUsbBesideWifi]). The route line
     * names why Wi-Fi isn't the road: not chosen, not set up here (29 Nov), its key, or the cause of a miss.
     */
    private suspend fun acquireUsbRoute(
        route: ConnectOrder.Route,
        settings: WifiLinkSettings,
    ): RawBulkTransport? {
        if (settings.wifiActive) {
            val now = SystemClock.elapsedRealtime()
            logInfo(wifiChance.usbLine(usbVerdict(now), now), tag = Logger.Tags.USB)
        }
        logRoute(route)
        return if (route == ConnectOrder.Route.USB_BRIDGE) acquireUsbBesideWifi(settings) else acquireDirectTransport()
    }

    /**
     * A USB start in Wi-Fi mode didn't connect (no adapter on USB in its time, a refused or unanswered prompt): Wi-Fi is
     * searched on, and USB tried again only after another fair time, not a start every few seconds.
     */
    private fun usbFailedInWifiMode() {
        beginWifiChance(WifiChance.Trigger.USB_FAILED)
        keepLookingOnWifi()
    }

    /** Whether a start may give Wi-Fi up for USB now, and if not for how long not ([WifiChance.verdict]). */
    private fun usbVerdict(now: Long = SystemClock.elapsedRealtime()): WifiChance.Verdict = wifiChance.verdict(now, wifiLink.current.wifiActive, UsbGateStamps.process.gates())

    /** Until USB through the bridge is tried, for the connecting screen; null when it won't be (no bridge, or now). */
    private fun usbInMs(): Long? {
        if (!CarlinkBridge.isInstalled(context)) return null
        return usbVerdict().takeUnless { it.usb }?.waitMs
    }

    /**
     * A trigger ([WifiChance.Trigger]): Wi-Fi's fair chance starts again from now, its clock and its refusals new. Not while
     * a road is held (a session, or a start past its search): that one's end brings a trigger of its own. Said in the log
     * only while Wi-Fi is chosen and set up; for everyone else USB is as it always was.
     */
    private fun beginWifiChance(trigger: WifiChance.Trigger) {
        if (released || transport != null) return
        val now = SystemClock.elapsedRealtime()
        val chance = WifiChance(trigger, now, onLinkNetwork = wifiWatch.counts())
        wifiChance = chance
        if (wifiLink.current.wifiActive) logInfo(chance.startLine(wifiWatch.words(), now, UsbGateStamps.process.gates()), tag = Logger.Tags.USB)
    }

    /**
     * USB direct: the adapter from the USB list, Android's own permission (asked once per attach, as the bridge asks;
     * an answer that comes late still connects: [UsbPermissionWait.watch]), then the adapter opened in Carlink's process.
     * Where Android refuses, or no answer comes within the wait, it says so and what gets USB back ([directUsb]).
     */
    private suspend fun acquireDirectTransport(): RawBulkTransport? {
        val dev = awaitAdapterListed()
        if (dev == null) {
            logError("Failed to find the OCBM adapter", tag = Logger.Tags.USB)
            handleFailedStart(ADAPTER_NOT_FOUND_STATUS)
            return null
        }
        if (released) return null
        if (dev.vendorId != BridgeBulkTransport.VID_CARLINKIT || dev.productId != BridgeBulkTransport.PID_OCBM) {
            // A stock adapter or a shared stick: its conversion opens it through the bridge only.
            logInfo("[USB_DIRECT] ${dev.deviceName} isn't an OCBM adapter: nothing to open directly", tag = Logger.Tags.USB)
            directUsbState.value = DirectUsb.STOCK
            heldOff = HELD_NOT_OCBM
            cancelReconnect()
            handleFailedStart(if (StockAdapters.isStock(dev.vendorId, dev.productId)) STOCK_ADAPTER_STATUS else STICK_IN_ADAPTER_STATUS)
            return null
        }
        ColdStart.process.adapterSeen(SystemClock.elapsedRealtime())
        val name = dev.deviceName
        val port = directUsbPermission.port(name)
        directUsbState.value = DirectUsb.WAITING
        when (usbPermission.await(port, name, USB_DIRECT_LABEL) { setStatusText(ALLOW_USB_STATUS) }) {
            UsbPermissionWait.Outcome.GRANTED -> {
                directUsbState.value = DirectUsb.GRANTED
                return openDirect(dev)
            }
            UsbPermissionWait.Outcome.CLOSED, UsbPermissionWait.Outcome.BLOCKED -> {
                directUsbState.value = DirectUsb.REFUSED
                logWarn("[USB_DIRECT] Android denied Carlink $name", tag = Logger.Tags.USB)
                heldOff = HELD_USB_REFUSED
                handleFailedStart(USB_DIRECT_DENIED_STATUS)
            }
            UsbPermissionWait.Outcome.GONE -> {
                // The adapter left during the ask (the wait logged it): no refusal, so nothing points to a replug or the bridge.
                directUsbState.value = DirectUsb.IDLE
                handleFailedStart(ADAPTER_NOT_FOUND_STATUS)
            }
            UsbPermissionWait.Outcome.PENDING -> {
                // No answer within the wait: the prompt left open, or none shown. A late OK still connects, as on the bridge's path.
                directUsbState.value = DirectUsb.REFUSED
                heldOff = HELD_USB_UNANSWERED
                cancelReconnect()
                usbPermission.watch(port, name, stillWanted = { !released }, label = USB_DIRECT_LABEL) { startIfDisconnected("late USB permission grant") }
                logWarn("[USB_DIRECT] Android didn't answer for $name: no USB without the bridge on this head unit?", tag = Logger.Tags.USB)
                handleFailedStart(USB_DIRECT_NO_ANSWER_STATUS)
            }
        }
        return null
    }

    /** The adapter, permitted, opened in this process; null (reported) when it couldn't be, or released meanwhile. */
    private fun openDirect(dev: UsbDevice): RawBulkTransport? {
        setStatusText("Adapter found — opening...")
        val usb = context.getSystemService(UsbManager::class.java)
        val t = usb?.let { UsbDirectTransport.open(it, dev, usbLog) }
        if (t == null) {
            handleFailedStart("USB could not open the adapter")
            return null
        }
        if (released) {
            t.stop()
            return null
        }
        return t
    }

    /**
     * The adapter over the Wi-Fi link, found by [WifiBoxSearch] within [WIFI_SEARCH_MS] (a head unit on no Wi-Fi network
     * waits for one meanwhile), or sooner given up when the adapter's own address refused twice ([refusalWatch]); null when
     * it wasn't found.
     */
    private suspend fun acquireWifiTransport(): RawBulkTransport? {
        foundOnWifi?.let { found ->
            foundOnWifi = null
            if (!released) return takeWifi(found)
            found.transport.stop()
        }
        val key = withContext(Dispatchers.IO) { wifiLink.linkKey() }
        if (key == null) {
            startRoute.keyUnreadable()
            logWarn("[WIFI] the link key can't be read on this head unit: Wi-Fi needs setting up again", tag = Logger.Tags.USB)
            return null
        }
        setStatusText(WIFI_SEARCH_STATUS)
        val began = SystemClock.elapsedRealtime()
        return when (val outcome = searchWifi(key, began)) {
            is WifiBoxSearch.Outcome.Found -> {
                if (released) {
                    outcome.transport.stop()
                    return null
                }
                takeWifi(outcome)
            }
            is WifiBoxSearch.Outcome.NotFound -> {
                val cause = SessionRoute.missOf(outcome.why, wifiWatch.links())
                wifiMissState.value = cause
                startRoute.missed(cause)
                // The search's own line, with the real time and cause; a USB road taken after it says so in its route line.
                val took = WifiChance.seconds(SystemClock.elapsedRealtime() - began)
                logWarn("[WIFI] the adapter wasn't reached on Wi-Fi after $took: ${SessionRoute.skipWords(cause, wifiLink.current.linkedMode)}", tag = Logger.Tags.USB)
                null
            }
        }
    }

    /**
     * One search from [began] until [until] ([WIFI_SEARCH_MS] by default), its refusals told to this attempt's chance. A start
     * or a search cancelled as it links (Close app, a display OFF, a USB start's end) must not leave that link open with the box.
     */
    private suspend fun searchWifi(
        key: ByteArray,
        began: Long,
        until: Long = began + WIFI_SEARCH_MS,
    ): WifiBoxSearch.Outcome {
        // Searching time is what the fair time counts, and a search begun in the quiet after Carlink's CT_STOP stretches it.
        wifiChance.searching(began)
        UsbGateStamps.process.searching()
        var linked: RawBulkTransport? = null
        return try {
            withContext(Dispatchers.IO) {
                wifiSearch.find(key, until, { SystemClock.elapsedRealtime() }, refusalWatch).also {
                    if (it is WifiBoxSearch.Outcome.Found) linked = it.transport
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            linked?.stop()
            throw e
        }
    }

    /**
     * M2: Wi-Fi mode looks for the adapter for as long as it lasts, since the hotspot may come up at any point (addendum 3):
     * another start [WifiAttach.SEARCH_GAP_MS] after one that found nothing, in place of the reconnect budget, which gives
     * up. Not after Close app or a handover ([disconnect], [handOverImpl] cancel it), nor while the display is off.
     */
    private fun keepLookingOnWifi() {
        if (!stillLookingOnWifi()) return
        cancelReconnect()
        wifiSearchJob?.cancel()
        wifiSearchJob = scope.launch(CoroutineName(QUIET_SEARCH)) { lookQuietly() }
    }

    private fun stillLookingOnWifi(): Boolean {
        val stopped = released || dormantForDisplayOff || !isInteractive()
        return WifiAttach.keepLooking(wifiLink.current.wifiActive, state == State.DISCONNECTED, stopped)
    }

    /**
     * The searches between starts, made cheap and quiet (the reviewer's 24 Nov finding 7): Carlink stays DISCONNECTED, so
     * no connect-ledger record, no CONNECTING and no foreground service comes and goes for a search that found nothing.
     * Only when the adapter answers (its link handed to the start, [foundOnWifi]) or Wi-Fi's fair chance is over
     * ([handOverToUsb]) does a start run. Each round browses mDNS afresh, and within a round every few seconds
     * ([WifiFair.BROWSE_FRESH_MS]): NSD tells a browse of a service once, so a browse kept open would never offer again an
     * advert seen while the adapter wasn't ready.
     */
    private suspend fun lookQuietly() {
        while (true) {
            delay(WifiAttach.SEARCH_GAP_MS)
            if (!stillLookingOnWifi()) return quietSearchEnded()
            if (handOverToUsb()) return
            val key = withContext(Dispatchers.IO) { wifiLink.linkKey() } ?: return quietSearchEnded("the link key can't be read just now")
            val now = SystemClock.elapsedRealtime()
            // A round ends by the time USB comes due, so the hand-over isn't a round late.
            val outcome = searchWifi(key, now, now + (usbInMs() ?: WIFI_SEARCH_MS).coerceIn(WIFI_ROUND_MIN_MS, WIFI_SEARCH_MS))
            if (outcome is WifiBoxSearch.Outcome.Found) {
                foundOnWifi = outcome
                startIfDisconnected("the adapter answered on Wi-Fi")
                return
            }
            val cause = SessionRoute.missOf((outcome as WifiBoxSearch.Outcome.NotFound).why, wifiWatch.links())
            wifiMissState.value = cause
            // The cause, and while the head unit isn't on the link's network the time until USB is tried, as it changes.
            val words = RouteText.statusLine(cause, wifiLink.current.linkedMode, usbInMs())
            if (words != lastStatusText) setStatusText(words)
            // A shut door or the fair time's end hands over at once, not a gap later.
            if (stillLookingOnWifi() && handOverToUsb()) return
        }
    }

    /**
     * The quiet search ends without handing over: said in the log for a change of the link's settings ([why], else Wi-Fi no
     * longer chosen and set up), whose own start follows ([followLinkChanges]), and for a key the KeyStore can't open now,
     * which the connect watch takes up ([watchConnect]). The display going off, a start and Close app say so themselves.
     */
    private fun quietSearchEnded(why: String? = null) {
        val because = why ?: "Wi-Fi isn't chosen and set up any more".takeIf { !released && !wifiLink.current.wifiActive } ?: return
        logInfo("[WIFI] the search between starts ends: $because", tag = Logger.Tags.USB)
    }

    /** The quiet search hands over to USB through the bridge once Wi-Fi's fair chance is over ([usbVerdict]); true when it did. */
    private suspend fun handOverToUsb(): Boolean {
        if (!CarlinkBridge.isInstalled(context) || !usbVerdict().usb) return false
        startIfDisconnected("Wi-Fi's fair chance is over: USB through the bridge")
        return true
    }

    /** A link the quiet search made, for the start it triggers to take ([acquireWifiTransport]); null otherwise. */
    @Volatile private var foundOnWifi: WifiBoxSearch.Outcome.Found? = null

    private fun stopLookingOnWifi() {
        wifiSearchJob?.cancel()
        wifiSearchJob = null
        foundOnWifi?.transport?.stop()
        foundOnWifi = null
    }

    /**
     * M2: over Wi-Fi the adapter already runs a session in [mode], its video parked (the box's live CT_PROJ_MODE right after
     * its SUBSCRIBE replay, or the replay hold running out: [HelloReplay]). Ask for the screen (requestUI) and a keyframe.
     * The mode is no sign of a phone in it ([WifiAttach.statusOnDecided]): the phone counts as connected at its first video
     * key ([sessionKeyed]), which the box's re-key of a running CarPlay sends at once (0.35 s after the attach on the 30 Nov
     * truck). Main thread, before the held key (if any) is released: the phone's first now-playing record went out before
     * Carlink attached, so STREAMING comes at the key ([StreamingStamp.onAttached]), not at a media frame that may never come.
     */
    private fun attachToRunningSession(mode: Byte) {
        val c = client ?: return
        attachedToRunning = true
        logInfo(
            "[WIFI] attached to the session the adapter already runs (${Ocbm.pmName(mode)}): asking for the screen and a keyframe; " +
                "the phone counts as connected at its first video key, since the mode alone doesn't say a phone is in it",
            tag = Logger.Tags.ADAPTR,
        )
        c.sendCommand(Ocbm.CMD_REQUEST_UI)
        c.requestKeyframe()
        if (streamingStamp.onAttached(state) == State.STREAMING) markStreaming()
    }

    /**
     * A Wi-Fi link found, this start's: the search is over, its address kept for next time. The fair chance learns it at
     * the adapter's CT_HELLO_ACK ([WifiChance.linked]), when it is a session's.
     */
    private fun takeWifi(found: WifiBoxSearch.Outcome.Found): RawBulkTransport {
        wifiMissState.value = null
        startRoute.wifiTaken()
        if (found.at.remember) wifiLink.rememberAddress(found.at.host, found.at.port)
        ColdStart.process.adapterSeen(SystemClock.elapsedRealtime())
        return found.transport
    }

    /**
     * USB through the bridge in Wi-Fi mode, with the Wi-Fi search going on beside its waits ([SideSearch]): the adapter not
     * yet listed on USB (up to ~30 s), its boot ([WifiFair.ADAPTER_BOOT_GRACE_MS]) and a USB prompt. On 30 Nov an adapter
     * that was there on Wi-Fi was found ~25 s late, after a USB wait. A find there wins, before any USB frame is sent.
     */
    private suspend fun acquireUsbBesideWifi(settings: WifiLinkSettings): RawBulkTransport? {
        if (!settings.wifiActive) return acquireBridgeTransport()
        val key = withContext(Dispatchers.IO) { wifiLink.linkKey() } ?: return acquireBridgeTransport()
        val side = SideSearch(key)
        side.start()
        val usb =
            try {
                acquireBridgeTransport(wifiWon = side::won)
            } catch (e: kotlinx.coroutines.CancellationException) {
                side.take()?.transport?.stop()
                throw e
            }
        val found = side.take() ?: return usb
        // Nothing was sent on the USB one: CT_HELLO goes only over the transport the start takes.
        usb?.stop()
        logInfo("[WIFI] the adapter answered on Wi-Fi while USB waited: Wi-Fi it is, no USB frame sent", tag = Logger.Tags.USB)
        return takeWifi(found)
    }

    /**
     * The Wi-Fi search a USB start runs beside its waits ([acquireUsbBesideWifi]), round after round until [take]n. A link
     * it makes is [take]'s to use; one made after it was taken is closed at once.
     */
    private inner class SideSearch(
        private val key: ByteArray,
    ) {
        private val lock = Any()
        private var found: WifiBoxSearch.Outcome.Found? = null
        private var taken = false
        private var job: Job? = null

        /** The search found the adapter: the USB waits end. */
        fun won(): Boolean = synchronized(lock) { found != null }

        fun start() {
            job =
                scope.launch(Dispatchers.IO) {
                    while (isActive && !won()) {
                        val o = searchWifi(key, SystemClock.elapsedRealtime())
                        if (o is WifiBoxSearch.Outcome.Found) {
                            if (!keep(o)) o.transport.stop()
                        } else {
                            // A round can end at once (a shut door): never back to back.
                            delay(WifiAttach.SEARCH_GAP_MS)
                        }
                    }
                }
        }

        /** Stop searching; the link it made, if any, is the caller's now. */
        fun take(): WifiBoxSearch.Outcome.Found? {
            job?.cancel()
            return synchronized(lock) {
                taken = true
                found.also { found = null }
            }
        }

        private fun keep(o: WifiBoxSearch.Outcome.Found): Boolean =
            synchronized(lock) {
                if (taken || found != null) return@synchronized false
                found = o
                true
            }
    }

    /**
     * The sideloaded bridge (`android.car.usb.handler`, module `:bridge`) holds the USB permission the
     * platform grants it silently on every attach and relays the raw bulk stream over a socket, so
     * this app never asks for USB permission itself and stays Play-shippable. Device discovery only
     * needs `UsbManager.deviceList`, which is readable without permission. A boot-time attach the
     * platform never granted gets the bridge's one-tap prompt ([ICarlinkBridge.requestPermission]).
     */
    private suspend fun acquireBridgeTransport(wifiWon: () -> Boolean = { false }): RawBulkTransport? {
        if (handedOver()) return null
        val dev = awaitAdapterListed(wifiWon)
        if (dev == null) {
            // Wi-Fi found the adapter meanwhile: no failure, the start takes Wi-Fi.
            if (!wifiWon()) {
                logError("Failed to find the OCBM adapter", tag = Logger.Tags.USB)
                handleFailedStart(ADAPTER_NOT_FOUND_STATUS)
            }
            return null
        }
        if (released || wifiWon() || noSessionFor(dev)) return null
        stockConversion.reset() // an OCBM adapter: a converted one back in its trial, or another
        ColdStart.process.adapterSeen(SystemClock.elapsedRealtime())
        if (!outlastAdapterBoot(wifiWon)) return null
        return openThroughBridge(dev.deviceName, wifiWon)?.also { ColdStart.process.bridgeOpen(SystemClock.elapsedRealtime()) }
    }

    /**
     * In Wi-Fi mode, no USB sooner than [WifiFair.ADAPTER_BOOT_GRACE_MS] after the adapter's USB attach: its first USB frame
     * makes that start USB-only, while its station is still joining the hotspot (30 Nov: opened ~4 s into its boot, twice).
     * The wait ends early when Wi-Fi, searched beside it, finds the adapter ([wifiWon]); false then.
     */
    private suspend fun outlastAdapterBoot(wifiWon: () -> Boolean): Boolean {
        if (!wifiLink.current.wifiActive) return true
        val until = UsbGateStamps.process.gates().bootGraceUntilMs
        val left = until - SystemClock.elapsedRealtime()
        if (left <= 0L) return !wifiWon()
        logInfo(
            "[WIFI] the adapter attached under ${WifiFair.ADAPTER_BOOT_GRACE_MS / 1000} s ago: USB waits ${WifiChance.seconds(left)} more, for its Wi-Fi first",
            tag = Logger.Tags.USB,
        )
        while (SystemClock.elapsedRealtime() < until && !wifiWon()) delay(WIFI_WON_POLL_MS)
        return !wifiWon()
    }

    /**
     * Bridge API 6: true when the owner handed the adapter to another app. Carlink opens nothing then (any open of
     * Carlink's takes the adapter back) and doesn't retry; the connecting screen offers Take back, and
     * [BridgeAccessHub.onHandoverEnded] connects again when the handover ends. An older bridge has no handover.
     */
    private suspend fun handedOver(): Boolean {
        val bridge = CarlinkBridge.connect(context) ?: return false
        val access = withContext(Dispatchers.IO) { BridgeAccessHub.read(bridge) }
        val words = AdapterHandover.connectBlockedBy(access) ?: return false
        logInfo("[BRIDGE_ACCESS] the adapter is handed to ${access.handedTo?.packageName}: Carlink leaves it alone", tag = Logger.Tags.USB)
        heldOff = HELD_HANDED_OVER
        cancelReconnect()
        setState(State.DISCONNECTED)
        setStatusText(words)
        return true
    }

    private val handover =
        AdapterHandover(
            // On the manager's scope: a pane left mid-handover can't skip the stop after the start was cancelled.
            stopSession = { lifecycleMutex.withLock { withContext(Dispatchers.IO) { stopImpl() } } },
            bridgeHandOver = { BridgeAccessHub.handOver(context, it) },
            bridgeTakeBack = { BridgeAccessHub.takeBack(context) },
            // On this manager's scope, never the caller's: a UI scope cancelled mid-start would strand CONNECTING.
            connect = { scope.launch { startIfDisconnected("the adapter is Carlink's again") } },
        )

    /**
     * Settings › Bridge Config › Hand over: Carlink's session ends (CarPlay stops), then the bridge hands the
     * adapter to [packageName]. Null when it did; otherwise the bridge's refusal, and Carlink connects again. The whole
     * handover runs on the manager's scope, the pane only awaiting it: a pane left while the stop waited for the lock ended
     * with no session, no handover and no reconnect (the Mac's 14 Nov review, W3).
     */
    suspend fun handOverAdapter(packageName: String): String? = detached("the handover") { handOverImpl(packageName) }

    private suspend fun handOverImpl(packageName: String): String? {
        connectTimer.closing(SystemClock.elapsedRealtime()) // ledger: a connect in flight ended early
        heldOff = HELD_HANDED_OVER // a refusal connects again, and that start clears it
        cancelReconnect()
        stopLookingOnWifi()
        starts.closing() // no wake may start a session after the handover, nor arm a cut
        startingJob?.let { if (it.isActive) it.cancel() }
        logInfo("[BRIDGE_ACCESS] handing the adapter to $packageName", tag = Logger.Tags.USB)
        val refusal = handover.handOver(packageName)
        if (refusal == null) {
            setStatusText(BridgeAccessText.usingAdapter(BridgeAccessHub.state.value.labelOf(packageName)))
        } else {
            logWarn("[BRIDGE_ACCESS] the bridge refused the handover: $refusal", tag = Logger.Tags.USB)
        }
        return refusal
    }

    /**
     * [block] on the manager's own scope, the caller only awaiting it: a pane left mid-way cancels the wait, not the work
     * (release() still does). A failure is logged here as well, since once the caller is gone nothing else would (W4).
     */
    private suspend fun <T> detached(
        what: String,
        block: suspend () -> T,
    ): T =
        scope
            .async {
                try {
                    block()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logError("[LIFECYCLE] $what failed: $e", tag = Logger.Tags.ADAPTR)
                    throw e
                }
            }.await()

    /** Take back (Settings, or the connecting screen): the bridge ends the handover, then Carlink connects as usual. */
    suspend fun takeBackAdapter(): String? = handover.takeBack()

    /** True when [dev] gets no OCBM session: the conversion holds the bridge, or it is a shared stick or a stock adapter. */
    private suspend fun noSessionFor(dev: UsbDevice): Boolean {
        when {
            stockConversion.holdsStick -> {
                // The bridge relays one session and the conversion's stick has it: opening anything would cut the stick off.
                logInfo("[CONVERT] ${dev.deviceName} left alone: the conversion holds the bridge for its stick", tag = Logger.Tags.USB)
                setState(State.DISCONNECTED)
                setStatusText(STOCK_ADAPTER_STATUS)
            }
            SharedStick.isAdapterStick(dev.vendorId, dev.productId) -> {
                // Most likely the adapter, started with a stick in it: the conversion shows guidance, nothing opens the stick.
                logInfo("[CONVERT] ${dev.deviceName}: an adapter's shared stick, no adapter; guidance only", tag = Logger.Tags.USB)
                cancelReconnect()
                setState(State.DISCONNECTED)
                setStatusText(STICK_IN_ADAPTER_STATUS)
            }
            StockAdapters.isStock(dev.vendorId, dev.productId) -> takeStockAdapter(dev)
            else -> return false
        }
        // The conversion's, or guidance: until a start finds an OCBM adapter (each start clears it).
        heldOff = HELD_NOT_OCBM
        return true
    }

    /**
     * Bind the bridge, hold USB permission for [name] and open it; null (reported) on any failure, and null unreported when
     * Wi-Fi, searched beside it, found the adapter first ([wifiWon]).
     */
    private suspend fun openThroughBridge(
        name: String,
        wifiWon: () -> Boolean = { false },
    ): RawBulkTransport? {
        val bridge = bindRawStreamBridge() ?: return null
        if (usbPermission.watching(name)) {
            // This adapter's prompt is still open and watched; the watch connects on the OK. Asking again would race it.
            logInfo("[BRIDGE] a start while the USB prompt for $name is watched: leaving it to the watch", tag = Logger.Tags.USB)
            handleFailedStart(ALLOW_USB_STATUS)
            return null
        }
        val port = permissionPort(bridge, name)
        when (usbPermission.await(port, name) { setStatusText(ALLOW_USB_STATUS) }) {
            UsbPermissionWait.Outcome.GRANTED -> return if (wifiWon()) null else openViaBridge(bridge, name)
            UsbPermissionWait.Outcome.BLOCKED -> {
                cancelReconnect()
                heldOff = "USB Bridge authorization required"
                handleFailedStart("USB Bridge access blocked. Check Bridge Configuration in Carlink settings.")
            }
            UsbPermissionWait.Outcome.CLOSED -> {
                logError("[BRIDGE] no USB permission for $name — ${runCatching { bridge.status }.getOrNull()}", tag = Logger.Tags.USB)
                // The bridge asks once per attach and a denial sticks until the adapter re-enumerates.
                heldOff = HELD_USB_REFUSED
                handleFailedStart("USB permission denied — unplug and replug the adapter")
            }
            UsbPermissionWait.Outcome.GONE -> {
                // The adapter dropped off USB during the ask (29 Nov, 19:06:54; the wait logged it). Nothing was denied: an
                // adapter that isn't there, as when none is found, so a reconnect under way goes on and its attach starts again.
                handleFailedStart(ADAPTER_NOT_FOUND_STATUS)
            }
            UsbPermissionWait.Outcome.PENDING -> {
                // Still unanswered, not denied: the driver may tap OK after the wait (8 Nov bench, and 2.20). The watch
                // keeps the prompt flag and connects on the OK, so no reconnect runs beside it, nor after a late refusal.
                cancelReconnect()
                heldOff = HELD_USB_UNANSWERED
                usbPermission.watch(port, name, stillWanted = { !released }) { startIfDisconnected("late USB permission grant") }
                handleFailedStart(ALLOW_USB_STATUS)
            }
        }
        return null
    }

    /**
     * The adapter from `UsbManager.deviceList` (no permission needed), looked for up to ~30 s, every 3 s and at once as an
     * adapter attaches: the OCBM adapter, or else a stock one on Carlinkit firmware, which [takeStockAdapter] hands to the
     * conversion, or else a shared stick that looks like an adapter's, for which the conversion shows guidance
     * ([StockConversion.strayStick]). A conversion's USB stick never comes this way ([openConversionStick]). Before the
     * attach ended the wait, an adapter that came during it waited out the rest of the 3 s (12 Nov, 08:00:10: 1.8 s).
     */
    private suspend fun awaitAdapterListed(wifiWon: () -> Boolean = { false }): UsbDevice? {
        val deadline = SystemClock.elapsedRealtime() + USB_FIND_ATTEMPTS * USB_WAIT_PERIOD_MS
        // With Wi-Fi searched beside it ([SideSearch]), the wait looks every half second whether that found the adapter.
        val slice = if (wifiLink.current.wifiActive) WIFI_WON_POLL_MS else USB_WAIT_PERIOD_MS
        while (true) {
            val seen = usbAttaches.seen
            (BridgeBulkTransport.findAdapter(context) ?: StockAdapters.find(context) ?: strayStick())?.let { return it }
            val left = deadline - SystemClock.elapsedRealtime()
            if (left <= 0L || wifiWon()) return null
            usbAttaches.await(seen, minOf(slice, left))
        }
    }

    /** A shared stick for which the conversion now shows "take the stick out" guidance; it is never opened. */
    private fun strayStick(): UsbDevice? =
        usbDevices().firstOrNull {
            SharedStick.isAdapterStick(it.vendorId, it.productId) &&
                stockConversion.strayStick(it.vendorId, it.productId, it.version, it.deviceName)
        }

    /**
     * A stock adapter instead of an OCBM one. Carlink can't run a session on Carlinkit firmware, so no
     * reconnects follow; the adapter goes to [stockConversion], which opens it (through the bridge, like
     * the OCBM adapter) only when it converts it, and the connecting screen shows its panel.
     */
    private suspend fun takeStockAdapter(dev: UsbDevice) {
        val id = StockAdapters.usbId(dev.vendorId, dev.productId)
        logInfo("[CONVERT] $id is a stock adapter (Carlinkit firmware)", tag = Logger.Tags.USB)
        cancelReconnect()
        oneFileInstall.onStockAdapter()
        if (stockConversion.claim(id)) stockConversion.attach(openThroughBridge(dev.deviceName) ?: return, id)
        setState(State.DISCONNECTED)
        setStatusText(STOCK_ADAPTER_STATUS)
    }

    /**
     * The USB stick the conversion asked for, shared by the adapter, opened through the bridge as its one
     * session and handed back. This is apart from the adapter's connect path, which leaves the bridge alone
     * while the conversion holds the stick. The bridge asks for permission if it has none, and claims the
     * stick's interface with force, which takes it from the head unit's own mount while the installer goes on.
     */
    private suspend fun openConversionStick(name: String) {
        if (released) return
        val bridge = bindRawStreamBridge()
        val api = bridge?.let { b -> runCatching { b.apiVersion }.getOrDefault(-1) } ?: -1
        if (bridge != null && api < BridgeContract.ON_REQUEST_API_VERSION) {
            // A stick needs reads of an exact length, on request; an older bridge only has the adapter's read pump.
            logWarn("[CONVERT] bridge API $api can't open a stick on request (needs ${BridgeContract.ON_REQUEST_API_VERSION})", tag = Logger.Tags.USB)
            stockConversion.stickOpened(null, bridgeTooOld = true)
            return
        }
        val t = bridge?.takeIf { stickPermitted(it, name) }?.let { BridgeStickTransport.open(it, name, trace = BuildConfig.DEBUG) }
        if (t == null) {
            val why = bridge?.let { b -> runCatching { b.status }.getOrNull() } ?: "no bridge"
            logWarn("[CONVERT] the stick $name didn't open — $why", tag = Logger.Tags.USB)
        } else {
            logInfo("[CONVERT] the stick $name is open on request: ${runCatching { bridge.status }.getOrNull()}", tag = Logger.Tags.USB)
        }
        stockConversion.stickOpened(t)
    }

    /** USB permission for the conversion's stick; a prompt still unanswered after the wait is given up on. */
    private suspend fun stickPermitted(
        bridge: ICarlinkBridge,
        name: String,
    ): Boolean =
        when (usbPermission.await(permissionPort(bridge, name), name) { setStatusText(ALLOW_USB_STATUS) }) {
            UsbPermissionWait.Outcome.GRANTED -> true
            UsbPermissionWait.Outcome.CLOSED, UsbPermissionWait.Outcome.BLOCKED, UsbPermissionWait.Outcome.GONE -> false
            UsbPermissionWait.Outcome.PENDING -> false.also { usbPermission.abandon() }
        }

    /** Bind the bridge and require the raw-stream API; reports the failure and returns null otherwise. */
    private suspend fun bindRawStreamBridge(): ICarlinkBridge? {
        val bridge = CarlinkBridge.connect(context)
        if (bridge == null) {
            logError("[BRIDGE] bind failed: ${CarlinkBridge.lastFailure}", tag = Logger.Tags.USB)
            handleFailedStart("USB bridge isn't responding")
            return null
        }
        val api = runCatching { bridge.apiVersion }.getOrDefault(-1)
        if (api < BridgeContract.RAW_STREAM_API_VERSION) {
            logError(
                "[BRIDGE] API $api is older than the raw-stream API ${BridgeContract.RAW_STREAM_API_VERSION}",
                tag = Logger.Tags.USB,
            )
            // Until the bridge is updated (its update connects again: BridgeUpdateHub.onUpdated).
            heldOff = HELD_BRIDGE_OLD
            handleFailedStart("USB bridge is out of date")
            return null
        }
        return bridge
    }

    /** The bridge, for [name], as [UsbPermissionWait] asks it. */
    private fun permissionPort(
        bridge: ICarlinkBridge,
        name: String,
    ) = object : UsbPermissionWait.Port {
        override fun hasPermission(): Boolean = bridge.hasPermission(name)

        override fun requestPermission(): Int = bridge.requestPermission(name)
    }

    /**
     * The USB permission prompt, from the first ask until it is answered or the watch for a late OK ends; the one owner
     * of [UsbPermissionPrompt], so MainActivity keeps its cluster activity off the prompt the whole time. Each prompt's
     * ask and end go to the connect in flight's ledger record.
     */
    private val usbPermission = UsbPermissionWait(scope, events = ::promptToLedger)

    private fun promptToLedger(
        event: UsbPermissionWait.Event,
        atMs: Long,
    ) {
        val how =
            when (event) {
                UsbPermissionWait.Event.ASKED -> return connectTimer.usbPromptAsked(atMs)
                UsbPermissionWait.Event.ALLOWED -> ConnectRecord.UsbPrompt.ALLOWED
                UsbPermissionWait.Event.REFUSED -> ConnectRecord.UsbPrompt.REFUSED
                UsbPermissionWait.Event.NO_ANSWER -> ConnectRecord.UsbPrompt.NO_ANSWER
                UsbPermissionWait.Event.GONE -> ConnectRecord.UsbPrompt.GONE
                UsbPermissionWait.Event.LATE_ALLOWED -> ConnectRecord.UsbPrompt.LATE_ALLOWED
                UsbPermissionWait.Event.LATE_REFUSED -> ConnectRecord.UsbPrompt.LATE_REFUSED
            }
        connectTimer.usbPromptEnded(how, atMs)
    }

    /** Open [name] through the bridge and wrap the returned socket; null (reported) on failure or if released meanwhile. */
    private fun openViaBridge(
        bridge: ICarlinkBridge,
        name: String,
    ): RawBulkTransport? {
        setStatusText("Adapter found — opening...")
        val t = BridgeBulkTransport.open(bridge, name, usbLog)
        if (t == null) {
            logError("[BRIDGE] open failed — ${runCatching { bridge.status }.getOrNull()}", tag = Logger.Tags.USB)
            handleFailedStart("USB bridge could not open the adapter")
            return null
        }
        if (released) {
            logWarn("[LIFECYCLE] released during bridge open — closing and abandoning", tag = Logger.Tags.ADAPTR)
            t.stop()
            return null
        }
        logInfo("[BRIDGE] ${t.bridgeStatus()}", tag = Logger.Tags.USB)
        return t
    }

    private suspend fun startImpl(helloMs: Long = OcbmClient.HELLO_TIMEOUT_MS) {
        val previous = resetRetry.firstStart()
        if (released) {
            logWarn("[LIFECYCLE] start() on a released manager — ignoring", tag = Logger.Tags.ADAPTR)
            return
        }
        if (dormantForDisplayOff) {
            logInfo("[POWER] start skipped: dormant while the display is off", tag = Logger.Tags.USB)
            return
        }
        // A start is the next trigger after whatever held Carlink off: this one sets it again if it still holds.
        heldOff = null
        connectWatch.started()
        connectTimer.startBegan(SystemClock.elapsedRealtime()) // ledger
        pictureGate.expect() // a session of its own: no picture until its phone draws one
        // The coroutine running this start, for [disconnect] to cancel: it may sit ~30 s looking for the adapter.
        startingJob = currentCoroutineContext()[Job]
        attachedToRunning = false

        // Tear down any existing session BEFORE entering CONNECTING, so the FGS started at
        // CONNECTING isn't immediately stopped by the teardown's DISCONNECTED transition.
        if (client != null) stopImpl()

        setState(State.CONNECTING)
        setStatusText("Searching for adapter...")

        val first = openClient(acquireTransport() ?: return)

        // CT_HELLO, retransmitted until ACK. Failure here is Pattern A's trigger — keep the
        // "no initial response" substring, which remote log filters match on.
        setStatusText("Connecting to adapter...")
        // A stop of Carlink's own seconds ago: the box is still tearing that session down, which OCBM before 251b590 doesn't
        // wait for (the Mac's 14 Nov review, W1). Cancellable: Close app and a handover cancel any start; an OFF only the
        // wake's own.
        val hold = BoxTeardown.process.holdMs()
        if (hold > 0) {
            logInfo("[LIFECYCLE] waiting $hold ms for the box to finish tearing down the session stopped before", tag = Logger.Tags.USB)
            delay(hold)
        }
        val c = helloed(first, helloMs) ?: return
        // The road from the transport this session holds, never from the setting (the owner's 29 Nov truck test).
        val route =
            when (transport) {
                is WifiBulkTransport -> ConnectOrder.Route.WIFI
                is UsbDirectTransport -> ConnectOrder.Route.USB_DIRECT
                else -> ConnectOrder.Route.USB_BRIDGE
            }
        linkedOverState.value = startRoute.session(route)
        // Wi-Fi's route line is due now; a USB road logged its own as the start took it, and this gives nothing then.
        logRoute(route)
        // The adapter answered: once the link has stayed up RECONNECT_STABLE_MS, the next loss starts a fresh chain ([ReconnectBudget]).
        if (reconnects.used > 0) logInfo("[RECONNECT] reconnected after ${reconnects.used} attempt(s)", tag = Logger.Tags.USB)
        reconnects.linkUp(SystemClock.elapsedRealtime())
        preloadNote.newSession()

        // The box has no RTC battery, so its clock is bogus at every boot and CarPlay's TLS
        // pairing needs a real one. Non-fatal: a wrong clock degrades pairing, a missing
        // SETTIME ack does not mean the link is bad.
        c.setTime()

        // THE APP IS THE IGNITION: this is the presence latch that brings the box's radios up.
        setStatusText(STARTING_PROJECTION_STATUS)
        holdHelloReplay()
        if (!c.subscribe(VehicleConfigYaml.renderBytes(vehicleConfigSpec()))) {
            handleError("usb — CT_SUBSCRIBE write failed")
            return
        }
        starts.sessionUp() // every start, not only a wake: the session is up, and a cut wake is no longer one to restart
        val subscribedAt = SystemClock.elapsedRealtime()
        connectTimer.subscribed(subscribedAt) // ledger
        ColdStart.process.subscribed(subscribedAt)?.let { logInfo(it, tag = Logger.Tags.USB) }
        c.startHeartbeat()
        armBoxLogStream(c)
        syncPhonePolicyAfterSubscribe()
        oneFileInstall.onSubscribed()
        adapterUpdate.onSubscribed()
        phoneSetup.onSubscribed()

        showWaitingForPhone()
        previous?.let { watchResetPhone(it.mac, it.ticket) }
    }

    /** After SUBSCRIBE: "Waiting for phone...", unless (M2, over Wi-Fi) the box's held state is still to say whether one is there. */
    private fun showWaitingForPhone() {
        if (transport is WifiBulkTransport && (helloReplay.holding || attachedToRunning)) return
        setStatusText("Waiting for phone...")
    }

    /**
     * CT_HELLO on [c] until its ACK: the client that got it, or null once the failure is handled. Over Wi-Fi the box refuses
     * a host it won't take by closing the link, so that wait ends with it, and USB through the bridge, when it is
     * installed, gets its turn in this same start. Over USB it is the wait it always was.
     */
    private suspend fun helloed(
        c: OcbmClient,
        helloMs: Long,
    ): OcbmClient? {
        val overWifi = transport is WifiBulkTransport
        if (c.hello(helloMs, untilLinkDead = overWifi)) {
            // A session over Wi-Fi: no USB frame for as long as the link lasts ([WifiChance.linked]).
            if (overWifi) wifiChance.linked()
            return c
        }
        // A box found but refusing is a Wi-Fi failure too: the bridge only once Wi-Fi's fair chance is over ([WifiChance]).
        val now = SystemClock.elapsedRealtime()
        val bridgeNext = overWifi && !released && CarlinkBridge.isInstalled(context)
        val verdict = usbVerdict(now)
        if (bridgeNext && verdict.usb) {
            startRoute.noHelloAck()
            logInfo(wifiChance.usbLine(verdict, now), tag = Logger.Tags.USB)
            logRoute(ConnectOrder.Route.USB_BRIDGE)
            closeClient(c)
            val usb = openClient(acquireBridgeTransport() ?: return null)
            if (usb.hello(helloMs)) return usb
        }
        starts.helloMissed(helloMs)
        handleError(if (transport is WifiBulkTransport) "wi-fi — no CT_HELLO_ACK over the Wi-Fi link" else "no initial response — no CT_HELLO_ACK from the adapter")
        return null
    }

    /** The session's client on [t], wired and reading: one transport and one client per session, by contract. */
    private fun openClient(t: RawBulkTransport): OcbmClient {
        clientGeneration++
        transport = t
        val c = OcbmClient(t, ocbmLog)
        if (t is BridgeBulkTransport) t.streamMetrics = { c.lanes?.performance }
        if (t is UsbDirectTransport) {
            t.readIssue = { elapsed, bytes -> c.lanes?.performance?.add(Metric.USB, detail = "elapsedMs=$elapsed result=$bytes") }
        }
        c.onInfo = ::noteAdapterInfo
        // Stable for this manager's whole life, NOT per client: a reattach after a USB blip is the same
        // host and should warm-reuse the box's live session, whereas a new process must force a re-arm.
        c.instanceNonce = instanceNonce
        client = c
        wireClientCallbacks(c)
        c.start()
        return c
    }

    /** A client that never got its HELLO_ACK, closed before the start tries another road. */
    private fun closeClient(c: OcbmClient) {
        c.stop(sendStop = false)
        if (client === c) client = null
        transport?.stop()
        transport = null
    }

    /**
     * The session is gone: how it reached the adapter, and what the adapter said of its Wi-Fi, with it, and what a set-up of
     * the driver's left waiting in it ([LinkRestart.sessionEnded]).
     */
    private fun linkEnded() {
        linkedOverState.value = null
        wifiSetup.sessionEnded()
        linkRestart.sessionEnded()
    }

    /**
     * The config document pushed on SUBSCRIBE.
     *
     * Derived from [config] so the decoder, the box's `/info` advertisement and the coordinate
     * space the box scales touch into all come from ONE number and cannot drift.
     */
    private fun vehicleConfigSpec(): VehicleConfigSpec {
        // Detected panel first (DisplayProfile.geometry, already clamped and legalised); the stored
        // AdapterConfig only fills in when no profile exists. The spec's own checks are a backstop.
        val g = sessionPanel
        // Advertise HEVC only when this head unit can actually decode it at the negotiated geometry:
        // `enablesHEVC` drives the box's `hevcInfo` lever (carplayd main.rs), and a stream iOS
        // encodes in a codec the decoder cannot take is a black screen with no error anywhere.
        val caps = VideoCodecs.probe(g.width, g.height, g.maxFps)
        // Settings › Cluster › Ask iPhone for lanes: the proven set plus lane guidance only.
        val askLanes = LaneGuidanceStore.get(context).current.ask
        // Settings › Display › Layout: CarPlay's side of the split, or null for the whole panel. A
        // panel with no legal area (below the floor) stays full screen rather than failing.
        val layout = projection?.layout ?: LayoutStore.get(context).current
        val advertiseHevc = if (projection?.reason != null) caps.hevc else layout.codec.advertiseHevc(caps.hevc, caps.h264Decoder != null)
        val split = layout.carPlayArea(g.width, g.height)
        declaredSplitArea = split
        val driveSide = DriveSideStore.get(context).current
        val vehicle = VehicleStore.get(context)
        val shares = vehicle.shares.value
        if (layout.split) {
            val area = split?.let { "${it.width}x${it.height}@${it.x},${it.y}" } ?: "NONE (illegal for this panel; full screen)"
            logInfo("[VIEW_AREA] layout ${layout.layout.name} ${layout.width.percent}%: CarPlay area $area", tag = Logger.Tags.VIDEO)
        }
        logInfo(
            "[CONFIG] decoders at ${g.width}x${g.height}@${g.maxFps}: h264=${caps.h264Decoder ?: "NONE"} " +
                "hevc=${caps.hevcDecoder ?: "NONE"} -> enablesHEVC=$advertiseHevc",
            tag = Logger.Tags.VIDEO,
        )
        val spec =
            VehicleConfigSpec(
                enablesHevc = advertiseHevc,
                name = config.boxName,
                width = g.width,
                height = g.height,
                maxFps = g.maxFps,
                safeOriginX = g.safe.x,
                safeOriginY = g.safe.y,
                safeWidth = g.safe.width,
                safeHeight = g.safe.height,
                // Wallpaper under the cutout, interactive UI inside the safe rect — see PanelGeometry.
                drawUIOutsideSafeArea = g.drawUiOutsideSafeArea,
                dpi = g.dpi,
                diagonalInches = g.diagonalInches,
                // The OEM icon is the CarPlay home-screen tile that returns the driver here; its tap
                // comes back as an inbound `requestUI` (see onCommandPlist). Rendered once and cached:
                // it is three PNG encodes, and this runs on the connect path.
                oemIconImages = oemIconImages,
                oemIconLabel = context.getString(R.string.app_name),
                rightHandDrive = driveSide == DriveSide.RIGHT,
                viewArea2 = split,
                viewAreaAnimMs = if (split != null) SplitViewArea.TRANSITION_MS else null,
                metadataTier = if (askLanes) "extended" else "proven",
                metadataSkip = if (askLanes) VehicleConfigSpec.LANES_ONLY_SKIP else emptyList(),
                // Settings › Vehicle: the truck's GPS (with the location permission), the data points the driver shares, and
                // always the engine type, the car's own unless the driver picked one.
                location = if (vehicle.carGps.value && CarGpsFeed.permitted(context)) CarGpsFeed.DECLARED else emptyList(),
                vehicleStatus = VehicleStatusValues.declared(shares),
                engineTypes = VehicleStatusValues.declaredEngines(vehicle.engineChoice.value.engines, startFuelTypes.forConnect(VehicleReadings.state.value.fuelTypes)),
            )
        logInfo("[VEHICLE] declared: location=${spec.location} vehicleStatus=${spec.vehicleStatus} engineTypes=${spec.engineTypes}", tag = Logger.Tags.ADAPTR)
        dockOnRight = spec.rightHandDrive
        pushedSettings = SessionSettings(displayMode, layout, driveSide, askLanes)
        LaneActivity.noteAsked(askLanes)
        if (askLanes) logWarn("[LANES] asking the iPhone for lane guidance: tier extended, skip ${VehicleConfigSpec.LANES_ONLY_SKIP}", tag = Logger.Tags.NAVI)
        logInfo("[CONFIG] ${g.describe()}", tag = Logger.Tags.ADAPTR)
        return spec
    }

    /** The fuel types this start's SUBSCRIBEs carry: the kept report as it stood at the first connect ([StartFuelTypes]). */
    private val startFuelTypes = StartFuelTypes { VehicleStore.get(context).reportedFuelTypes.value }

    init {
        // The car's fuel types, kept across starts as it reports them (here, after [scope] exists): the next start sends
        // a changed report; this one keeps what its first connect sent. No re-SUBSCRIBE mid-session, as before.
        scope.launch {
            VehicleReadings.state
                .map { it.fuelTypes }
                .distinctUntilChanged()
                .collect { types -> if (!types.isNullOrEmpty()) VehicleStore.get(context).keepReportedFuelTypes(types) }
        }
        scope.launch { holdAdapterNetwork() }
        scope.launch { watchHeadUnitWifi() }
        scope.launch { followLinkChanges() }
        scope.launch { watchConnect() }
    }

    /**
     * Each change of the link's settings, judged against the one before ([ConnectWatch.linkChanged]): one that changes how
     * Carlink connects starts an attempt under the new settings at once while no session is up, on a coroutine of its own,
     * so the next change is judged meanwhile. The emulator, 30 Nov: Remove during "USB in 20 s" started nothing.
     */
    private suspend fun followLinkChanges() {
        var before = wifiLink.current
        wifiLink.flow.collect { after ->
            val was = before
            before = after
            if (was != after && !released) scope.launch { connectWatch.linkChanged(was, after) }
            // A road chosen during a session: the adapter's link follows it over that session, when it can carry it.
            if (was.link != after.link) followWifiRoad()
        }
    }

    /**
     * The adapter's Wi-Fi link follows the road chosen (the owner, 1 Dec, A3; [WifiLinkSetup.followRoad]): with USB chosen it
     * is removed from the adapter and its set-up kept here, and with Wi-Fi chosen again the kept set-up goes back to that
     * adapter by itself. Off the caller's thread: MGMT_INFO's hearer runs on whichever asked for it. What it did goes to
     * [linkRestart], which restarts the session only for Wi-Fi chosen by the driver in this very session, never for a
     * session's own start.
     */
    private fun followWifiRoad() {
        if (released || client?.helloAcked != true) return
        scope.launch(Dispatchers.IO) { linkRestart.followed(wifiSetup.followRoad()) }
    }

    /**
     * The one safety net under every wait ([ConnectWatch.look]), for this manager's life: a look every
     * [ConnectWatch.PERIOD_MS], and a start when two in a row found Carlink disconnected with nothing scheduled or holding it
     * off and an adapter to reach. The start is the usual one under the lifecycle lock, awaited here: no look overlaps it.
     */
    private suspend fun watchConnect() {
        while (!released) {
            delay(ConnectWatch.PERIOD_MS)
            val why = connectWatch.look(lookNow()) ?: continue
            logWarn("[CONNECT] Carlink was disconnected with nothing scheduled to connect, and $why: a start", tag = Logger.Tags.USB)
            startIfDisconnected("the connect watch ($why)")
        }
    }

    /** One look for the connect watch: the display, the state, what is scheduled or holds Carlink off, and an adapter to reach. */
    private fun lookNow(): ConnectWatch.Look {
        val on = displayOn && !dormantForDisplayOff && isInteractive()
        val disconnected = state == State.DISCONNECTED && client == null
        val scheduled = scheduledToConnect()
        val held = heldOff
        // The USB list (a binder call) only when the rest says idle.
        val idle = on && disconnected && scheduled == null && held == null
        return ConnectWatch.Look(
            displayOn = on,
            disconnected = disconnected,
            scheduled = scheduled,
            held = held,
            adapterOnUsb = idle && BridgeBulkTransport.findAdapter(context) != null,
            wifiActive = wifiLink.current.wifiActive,
        )
    }

    /** What is under way or scheduled to connect, for the connect watch ([ConnectWatch.Look.scheduled]); null for nothing. */
    private fun scheduledToConnect(): String? =
        when {
            lifecycleMutex.isLocked -> "a start or stop under way"
            reconnectJob?.isActive == true -> "a reconnect's backoff"
            wifiSearchJob?.isActive == true -> "Wi-Fi's search between starts"
            starts.waking -> "the display wake"
            usbPermission.watching -> "a USB prompt watched for its answer"
            rebootWait?.isActive == true -> "the wait for the adapter after Reboot adapter"
            connectWatch.relinking -> "a start after a change of the Wi-Fi link"
            setupNetwork.phase.value.let { it != SetupOverNetwork.Phase.IDLE && it != SetupOverNetwork.Phase.DONE } ->
                "the set-up over the adapter's set-up Wi-Fi"
            else -> null
        }

    /**
     * The head unit's Wi-Fi is watched while Wi-Fi is chosen and set up ([wifiWatch]), and only then: nothing is said or
     * asked for any other driver. Its judgement of the link's network follows the link's mode and names. The app's start,
     * once the watch has looked, gives Wi-Fi its first fair chance ([WifiChance.Trigger.APP_START]).
     */
    private suspend fun watchHeadUnitWifi() {
        var first = true
        wifiLink.flow
            .map { it.wifiActive to listOf(it.linkedMode, it.ssid, it.apName) }
            .distinctUntilChanged()
            .collect { (on, _) ->
                if (on && !released) wifiWatch.start() else wifiWatch.stop()
                wifiWatch.refresh()
                if (first) beginWifiChance(WifiChance.Trigger.APP_START)
                first = false
            }
    }

    /**
     * The AP link's network, asked of Android for as long as the AP link is chosen and set up ([adapterNetwork]): from a
     * set-up, a choice of Wi-Fi, or the start, until Remove, another choice, or a switch to the hotspot link. Off
     * otherwise, and so for every driver who never chose Wi-Fi: nothing is asked and nothing is said.
     */
    private suspend fun holdAdapterNetwork() {
        wifiLink.flow
            .map { AdapterNetworkRequest.wanted(it) }
            .distinctUntilChanged()
            .collect { on -> if (on && !released) adapterNetwork.hold() else adapterNetwork.release() }
    }

    /** Lazily rendered once per manager; the launcher icon cannot change under a running process. */
    private val oemIconImages: List<OemIcon.Image> by lazy { OemIcon.render(context) }

    /**
     * Stop and disconnect.
     *
     * @param reboot when true, also asks the box to reboot. Expect ~50 s of device absence and a
     *   fresh Android USB permission grant afterwards; grants are per-attachment.
     */
    fun stop(reboot: Boolean = false) {
        // Synchronous by contract (release()/onDestroy needs teardown before returning).
        stopImpl(reboot)
    }

    /**
     * @param preserveEscalation keep Pattern A/C context across the stop. Adapter-initiated
     *   restarts are exactly the "phone left and may not return" scenario the escalation exists
     *   to diagnose; user-initiated stops keep the full reset.
     */
    private fun stopImpl(
        reboot: Boolean = false,
        preserveEscalation: Boolean = false,
    ) {
        bondsRead = false
        logDebug("[LIFECYCLE] stop()", tag = Logger.Tags.VIDEO)
        cancelDelayedKeyframe()
        cancelReconnect()
        OcbmNavigationFeed.clear() // Carlink: drop the route so the cluster does not show a stale trip
        oneFileInstall.reset()
        stockRemoval.reset()
        adapterUpdate.reset()
        phoneSetup.reset()
        helloReplayJob?.cancel()
        helloReplay.reset()
        streamingStamp.reset()
        carGps?.stop("Carlink stopped")
        vehicleStatusFeed.stop()
        // Always clear the streaming-start timestamp: with preserveEscalation a stale value
        // would let the NEXT error measure "session duration" from the PREVIOUS session's start,
        // producing phantom Pattern C increments for attempts that never reached STREAMING.
        lastStreamingStartMs = 0L
        if (!preserveEscalation) {
            hadPriorSession = false
            consecutiveNoResponse = 0
            shortLivedStreamingCount = 0
        }
        currentPhoneType = null
        currentWifi = null
        codecDeferred = true
        callback?.onPhoneTypeChanged(PhoneType.UNKNOWN)
        clearCachedMediaMetadata()
        clearSessionUiState()
        stopMicrophoneCapture()

        if (reboot) {
            // Manual verb only, never automated: the device disappears for ~50 s and
            // re-enumerates, and Android's USB permission grant does not survive that.
            logWarn("[LIFECYCLE] MGMT_REBOOT requested", tag = Logger.Tags.ADAPTR)
            runCatching { client?.mgmtAction(Ocbm.MGMT_REBOOT) }
        }

        retireVideoEpoch("session stopping")
        releaseAudio()

        // CT_STOP is a session-end indicator: the box goes idle IMMEDIATELY (ocbmd `go_idle`;
        // STOP_GRACE was removed 2026-09-03, docs/ops/06_CORRECTIONS_LEDGER.md). Nothing is reused
        // by a relaunch — the next SUBSCRIBE is a fresh session. A stop that sent CT_STOP is stamped, so the next HELLO waits
        // out the box's teardown (BoxTeardown, W1); decided by the stop itself, so a SUBSCRIBE still in flight counts.
        val overUsb = transport.isUsb()
        if (client?.stop() == true) {
            BoxTeardown.process.stopped()
            if (overUsb) quietAfterUsbStop()
        }
        client = null
        transport?.stop()
        transport = null
        linkEnded()

        setState(State.DISCONNECTED)
        setStatusText("Disconnected")
    }

    /** The transport is USB, the bridge's or Carlink's own. */
    private fun RawBulkTransport?.isUsb(): Boolean = this is BridgeBulkTransport || this is UsbDirectTransport

    /**
     * Carlink ended a USB session on purpose with CT_STOP (display off, Close app, Reset connection, Reboot adapter): in
     * Wi-Fi mode, no USB frame to the adapter for [WifiFair.USB_QUIET_AFTER_STOP_MS], so it can turn its Wi-Fi link back on;
     * the next start looks on Wi-Fi first ([UsbGates], [usbVerdict]).
     */
    private fun quietAfterUsbStop() {
        if (!wifiLink.current.wifiActive) return
        UsbGateStamps.process.stoppedOverUsb()
        logInfo(
            "[WIFI] CT_STOP sent over USB: no USB frame to the adapter for ${WifiFair.USB_QUIET_AFTER_STOP_MS / 1000} s, so it can turn its Wi-Fi link back on",
            tag = Logger.Tags.USB,
        )
    }

    /**
     * User-initiated Disconnect Adapter / Close App: [stopImpl] under the lifecycle mutex on IO,
     * so it neither blocks the main thread on USB teardown nor interleaves with a start() in
     * flight. [stop] stays synchronous for [release] / onDestroy, which need teardown before they
     * return.
     *
     * A start in flight is cancelled first: with no adapter plugged in, a reconnect searches for it for up to
     * ~30 s holding the lifecycle mutex, and Close app waited behind it with its dialog up (owner, 5 Nov).
     */
    suspend fun disconnect() {
        reconnectReport.finish(SystemClock.elapsedRealtime(), "disconnected")?.let { logInfo(it) }
        resetRetry.cancel()
        connectTimer.closing(SystemClock.elapsedRealtime()) // ledger: a connect in flight ended early
        // Off on purpose until the next trigger: Disconnect adapter "stays off until you reset the connection or replug", and
        // the connect watch leaves it so (a display wake connects, as it always did).
        heldOff = HELD_DISCONNECTED
        cancelReconnect()
        stopLookingOnWifi()
        starts.closing() // nor may the wake start a session after Close app, or arm a cut again
        startingJob?.let { job ->
            if (job.isActive) logInfo("[LIFECYCLE] disconnect(): cancelling the start in flight", tag = Logger.Tags.ADAPTR)
            job.cancel()
        }
        // On the manager's scope, awaited: a caller cancelled now (a pane left) can't skip the stop after the start was cut.
        detached("Close app's stop") {
            lifecycleMutex.withLock {
                withContext(Dispatchers.IO) {
                    logInfo("[LIFECYCLE] disconnect() — user-initiated", tag = Logger.Tags.ADAPTR)
                    stopImpl()
                }
            }
        }
    }

    /**
     * Settings → Adapter → Save Logs: pull the box's `/tmp/box.log` over the live link (it lives in
     * RAM on the box and is gone at power-off, so this is the only way to keep it after a drive) and
     * save it next to this process's own logcat under Downloads/Carlink, with the trail and the connect
     * ledger as text. Returns where they went. With no OCBM adapter connected (a stock adapter
     * mid-conversion, say) it saves the app's own logs alone.
     */
    suspend fun saveLogs(): Result<String> =
        withContext(Dispatchers.IO) {
            val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())
            val saved = ArrayList<String>(6)
            val c = client
            if (c == null) {
                logWarn("[LOGS] no OCBM adapter connected: saving the app's logs without the box's", tag = Logger.Tags.ADAPTR)
            } else {
                saveBoxLogs(c, stamp, saved).onFailure { return@withContext Result.failure(it) }
            }
            // The app's own INFO+ trail, independent of logcat and its filters (Logger.recordTrail).
            // Stamped with the flag states so a thin logcat file can be told from a filter problem.
            logWarn(
                "[LOGS] saving trail: verboseInRelease=${Logger.isReleaseVerbose()} debugLogging=${Logger.isDebugLoggingEnabled()} " +
                    "clusterNav=${ClusterNavigation.isEnabled(context)} state=$state",
                tag = Logger.Tags.ADAPTR,
            )
            val trail = LogTrail.snapshot().toByteArray(Charsets.UTF_8)
            saved += LogExport.save(context, "carlink-trail-$stamp.log", trail).getOrElse { return@withContext Result.failure(it) }
            // The connect ledger as text, newest first, through the same redaction as every saved log (LogExport).
            connectTimer.tick(SystemClock.elapsedRealtime())
            val ledger = ConnectLedgerText.text(ConnectLedgerStore.get(context).snapshot()).toByteArray(Charsets.UTF_8)
            saved += LogExport.save(context, "carlink-ledger-$stamp.log", ledger).getOrElse { return@withContext Result.failure(it) }
            LogExport.appLogcat()?.let { app ->
                saved += LogExport.save(context, "carlink-app-$stamp.log", app).getOrElse { return@withContext Result.failure(it) }
            }
            logInfo("[LOGS] saved ${saved.joinToString(", ")} (trail ${trail.size} bytes)", tag = Logger.Tags.ADAPTR)
            Result.success(saved.joinToString(" and "))
        }

    /**
     * The last [lines] of a file on the box ([path], e.g. `/tmp/box.log`), over the live link as Save Logs pulls it. A
     * failure says why: no adapter connected, or the pull's own error. Blocks. Debug builds' bench hooks.
     */
    fun boxFileTail(
        path: String,
        lines: Int,
    ): Result<List<String>> {
        val c = client ?: return Result.failure(java.io.IOException("no adapter connected"))
        return c.pullFile(path).map { it.toString(Charsets.UTF_8).lines().takeLast(lines) }
    }

    /** Write [bytes] to [path] on the box over CH_FILE; a failure says why. Blocks. Debug builds' bench hooks. */
    fun pushToBox(
        path: String,
        bytes: ByteArray,
    ): Result<Unit> = client?.pushFile(path, bytes) ?: Result.failure(java.io.IOException("no adapter connected"))

    /** The box's logs into [saved]: box.log (a failure fails Save Logs), then each daemon's, best effort. */
    private fun saveBoxLogs(
        c: OcbmClient,
        stamp: String,
        saved: MutableList<String>,
    ): Result<Unit> {
        logInfo("[LOGS] pulling $BOX_LOG_PATH", tag = Logger.Tags.ADAPTR)
        val box = c.pullFile(BOX_LOG_PATH).getOrElse { return Result.failure(it) }
        saved += LogExport.save(context, "carlink-box-$stamp.log", box).getOrElse { return Result.failure(it) }
        logInfo("[LOGS] box log ${box.size} bytes", tag = Logger.Tags.ADAPTR)
        // The per-daemon logs, best effort: a daemon that never ran has no file, which is fine.
        for ((path, label) in BOX_DAEMON_LOGS) {
            val pulled = c.pullFile(path, timeoutMs = 10_000)
            pulled.onSuccess { bytes -> LogExport.save(context, "carlink-$label-$stamp.log", bytes).onSuccess { saved += it } }
            pulled.onFailure { logInfo("[LOGS] $path: ${it.message}", tag = Logger.Tags.ADAPTR) }
        }
        return Result.success(Unit)
    }

    /**
     * `MGMT_RESTART_WIRELESS`: bounce the box's wireless stack (btd + radios; the box re-advertises).
     *
     * Drops a WIRELESS phone; a wired phone is untouched — the supervisor's `wireless_down` leaves
     * a wired-owned carplayd running (tools/session_supervisor.sh, the "carplayd are wired-owned"
     * branch). Same verb and semantics as MacHost's "Restart wireless stack".
     */
    fun restartWireless() {
        logWarn("[LIFECYCLE] MGMT_RESTART_WIRELESS requested", tag = Logger.Tags.ADAPTR)
        setStatusText("Restarting wireless...")
        scope.launch(Dispatchers.IO) {
            val status = client?.mgmtAction(Ocbm.MGMT_RESTART_WIRELESS)
            logInfo("[LIFECYCLE] RESTART_WIRELESS status=$status", tag = Logger.Tags.ADAPTR)
        }
    }

    internal val appearance =
        com.carlink.ui.settings
            .AppearanceStore(context)

    /** Enqueue in order on the UI thread. The transport's own writer handles I/O. */
    internal fun applyAppearance(
        vehicleDark: Boolean,
        settings: com.carlink.ui.settings.CarPlayAppearance,
    ) {
        val link = client ?: return
        val dark = settings.darkInterface(vehicleDark)
        val map = settings.darkMap(vehicleDark)
        val nightQueued = link.sendNightMode(dark)
        val uiQueued = link.sendAppearance(dark = dark, isMap = false)
        val mapQueued = link.sendAppearance(dark = map, isMap = true)
        logInfo("[NIGHT] vehicle=$vehicleDark ui=$dark map=$map queued=$nightQueued/$uiQueued/$mapQueued", tag = Logger.Tags.ADAPTR)
    }

    /**
     * Switch CarPlay to declared view area [index] — 0 the whole panel, 1 the split layout's CarPlay
     * area — the deterministic form of the Dock resize button (`CMD_VIEW_AREA`). The box answers
     * `updateViewArea` and iOS animates the crop; [viewArea] follows from the stream's own header.
     * The box refuses an index the pushed config did not declare, so this is a no-op in full screen.
     */
    fun requestViewArea(index: Int) {
        val c = client ?: return
        logInfo("[VIEW_AREA] requesting view area $index", tag = Logger.Tags.VIDEO)
        scope.launch(Dispatchers.IO) { c.sendCommand(Ocbm.CMD_VIEW_AREA, index.toByte()) }
    }

    /**
     * Bring a CarPlay app forward on the main screen by URL (`requestUI` with `url`): `nowplaying:` for
     * the app that is playing when the pane's source name is tapped, `maps:` to put Maps back. Which
     * URLs iOS honours on this box is being benched (Settings › Troubleshoot in debug builds).
     */
    fun openCarPlayApp(url: String) {
        val c = client ?: return
        logInfo("[CARPLAY_UI] requestUI url=$url", tag = Logger.Tags.ADAPTR)
        scope.launch(Dispatchers.IO) { c.sendRequestUiUrl(url) }
    }

    /**
     * CarPlay's route preview to [at] ([Directions]): a station tapped on the Fuel card. GO starts
     * guidance; with a route running, CarPlay offers Add Stop (the Mac's bench, 11 Nov). The coordinates aren't logged:
     * a log of stations tapped near home says where the driver lives.
     */
    fun openDirections(at: GeoPoint) {
        val c = client ?: return
        val url = Directions.url(at)
        logInfo("[CARPLAY_UI] requestUI directions to a station (${url.length} B)", tag = Logger.Tags.ADAPTR)
        scope.launch(Dispatchers.IO) { c.sendRequestUiUrl(url) }
    }

    /**
     * A finger lifted from CarPlay at [x], [y] (0..1 of the frame), from MainScreen's touch forwarding.
     * A lift on the Dock counts in [dockTaps]. Lifts out to twice the Dock's taken width are logged with
     * their depth, so a drive log shows where the Dock really ends ([CarPlayDock.SHARE] is not measured).
     */
    fun onCarPlayTap(
        x: Float,
        y: Float,
    ) {
        val area = viewAreaState.value ?: return
        val depth = CarPlayDock.depth(area, dockOnRight, x)
        val width = CarPlayDock.width(area)
        if (depth < 0f || depth > width * 2) return
        val onDock = CarPlayDock.contains(area, dockOnRight, x, y)
        logInfo("[CARPLAY_UI] tap ${depth.toInt()} px in from the Dock edge (Dock taken as ${width.toInt()} px): ${if (onDock) "Dock" else "not Dock"}", tag = Logger.Tags.ADAPTR)
        if (onDock) dockTapsState.value += 1
    }

    /** A transport button from the pane's media card: the same HID tap the steering wheel and the media session send. */
    fun mediaControl(control: MediaControl) {
        logInfo("[UI_ACTION] pane media ${control.name}", tag = Logger.Tags.MEDIA_SESSION)
        sendMediaButton(control.button)
    }

    /**
     * Limit features while driving flipped mid-drive, or a different iPhone's choice loaded: push the
     * result now, not at the next gear change.
     */
    private fun watchCarPlayLimit() {
        scope.launch {
            CarPlayLimitStore.get(context).flow.drop(1).collect {
                driveMonitor?.let { m -> if (m.connected) setLimitedUI(m.driving) }
            }
        }
    }

    /**
     * Restrict the CarPlay UI as if the vehicle were in Drive, or release it.
     *
     * The box turns this into `/command setLimitedUI {limitedUI: <bool>}`
     * (`airplayd/src/main.rs:1065-1066`), which is a runtime command — no reconnect, no `/info`
     * change. iOS hides the on-screen keyboard, the phone keypad and long scrollable lists.
     *
     * WHICH elements get limited is the pushed config's `limitedUIConfig`; this is only the
     * on/off. We push no `limitedUIConfig` today, so iOS applies its own defaults.
     *
     * Settings › Vehicle › Limit features while driving off ([CarPlayLimitStore]): never limited, so
     * CarPlay stays as it is when parked.
     */
    fun setLimitedUI(driving: Boolean) {
        val limitOn = CarPlayLimitStore.get(context).limitWhileDriving
        val limited = driving && limitOn
        logInfo("[DRIVE] limitedUI=$limited (driving=$driving${if (limitOn) "" else ", limit while driving off"})", tag = Logger.Tags.ADAPTR)
        val c = client ?: return
        scope.launch(Dispatchers.IO) {
            c.sendCommand(if (limited) Ocbm.CMD_LIMITED_UI_ON else Ocbm.CMD_LIMITED_UI_OFF)
        }
    }

    /**
     * Route A: tell the phone, through the box, whether its video may play now and the play queue's [status]
     * (`setVideoPlaybackAllowed`, as LIVI sends it). [VideoPlayback] decides when. A box without route A drops it.
     */
    private fun sendVideoAllowed(
        allowed: Boolean,
        status: VideoPlayback.Status,
    ) {
        val c = client ?: return
        scope.launch(Dispatchers.IO) {
            val sent = c.sendCommand(Ocbm.CMD_VIDEO_ALLOWED, (if (allowed) 1 else 0).toByte(), status.wire)
            logInfo("[VIDEO] the phone is told video ${if (allowed) "may play" else "may not play"} ($status): sent=$sent", tag = Logger.Tags.ADAPTR)
        }
    }

    // ==================== Device Management ====================

    /** Settings › Adapter connection, while it shows: MGMT_INFO again, for the adapter's `wifi_link` ([noteAdapterInfo]). */
    fun refreshAdapterInfo() {
        scope.launch(Dispatchers.IO) { client?.takeIf { it.helloAcked }?.mgmtGetInfo() }
    }

    /**
     * Ask the box for a fresh device snapshot.
     *
     * Blocking with a 5 s timeout box-side, so never called from a property getter — `PhonesTab`
     * polls those at 1 Hz.
     */
    fun refreshDeviceList() {
        logInfo("[DEVICE_MGMT] Requesting device snapshot", tag = Logger.Tags.ADAPTR)
        scope.launch(Dispatchers.IO) { pollBoxInfo() }
    }

    /**
     * Every MGMT_INFO, whoever asked: the adapter's name, followed when it changes, for Settings and the pairing screen; its
     * `wifi_link` and which adapter it is, for the Wi-Fi link, whose link then follows the road chosen ([followWifiRoad]).
     */
    private fun noteAdapterInfo(json: String) {
        val info = runCatching { JSONObject(json) }.getOrNull() ?: return
        wifiSetup.onAdapterInfo(WifiLinkInfo.from(info), AdapterUnit.from(info))
        followWifiRoad()
        preloadNote.line(info.optString("preload"))?.let { logInfo(it, tag = Logger.Tags.ADAPTR) }
        val name = info.optString("name").takeIf { it.isNotBlank() } ?: return
        val was = ocbmAdapterName
        if (name == was) return
        ocbmAdapterName = name
        logInfo("[PAIRING] the adapter is named $name${was?.let { " (was $it)" }.orEmpty()}", tag = Logger.Tags.ADAPTR)
        phoneSetup.onAdapterName(name)
    }

    private fun pollBoxInfo() {
        val json = client?.mgmtGetInfo() ?: return
        val info = runCatching { JSONObject(json) }.getOrNull() ?: return

        val macs = info.optJSONArray("devices")
        if (macs != null) {
            val bonded =
                (0 until macs.length())
                    .mapNotNull { i -> macs.optString(i).takeIf { it.isNotEmpty() }?.lowercase() }
                    .toSet()
            bondedMacs = bonded
            bondsRead = true

            // Learn any bond we have never seen — a fresh install over existing bonds, or app data
            // cleared while the box kept its link keys. It shows as a bare MAC until the phone next
            // connects and CT_PHONE_IDENT names it. Suppressed MACs are deliberately NOT learned:
            // the box's snapshot lags its own forget, and persisting one here would defeat the
            // suppression window permanently.
            val suppressed = synchronized(deviceListLock) { recentlyForgotten.keys.toSet() }
            val unknown = bonded - (knownStore?.snapshot?.devices?.keys ?: emptySet()) - suppressed
            if (unknown.isNotEmpty()) {
                val now = System.currentTimeMillis()
                knownStore?.update { snap ->
                    snap.copy(devices = snap.devices + unknown.associateWith { KnownDevice(mac = it, firstSeenMs = now) })
                }
            }
            rebuildDeviceList()
        }

        val wireless = info.optString("transport") == "wireless"
        val phonePresent = info.optBoolean("phone_present", false)
        currentWifi =
            if (wireless) {
                1
            } else if (phonePresent) {
                0
            } else {
                null
            }

        // `CT_PHONE_IDENT` names the live phone outright, so it wins. Otherwise the single-bonded-device
        // heuristic, the fallback for a box that has not sent one yet: MGMT_INFO reports no connected MAC,
        // so with two or more BONDED phones the "Connected" card will be wrong. Asked of `bondedMacs`, never
        // of `_pairedDevices` — the latter now includes history-only entries, which would make
        // `singleOrNull()` null for a one-phone user and silently kill the highlight.
        adapterPhone.info(phoneOn = wireless || phonePresent, bonded = bondedMacs)
    }

    // There is deliberately NO connectToDevice(): OCBM has no targeted-connect verb, and the
    // previous implementation sent MGMT_RESTART_WIRELESS in its place — wrong with more than one
    // bonded phone, and a full radio bounce for a wired one. The Phones cards are information-only
    // until the box grows the verb (btd's control port already has `{"cmd":"connect","address"}`,
    // crates/vendor/wireless/src/control.rs; the MGMT relay is the missing piece —
    // docs/ops/04_OPEN_ITEMS.md).

    /** True when the box currently holds a link key for [btMac] (from the last MGMT_INFO). */
    fun isBonded(btMac: String): Boolean = btMac.lowercase() in bondedMacs

    /**
     * Remove a device.
     *
     * A BONDED record is forgotten on the box too (`MGMT_FORGET_DEVICE`; the box restarts wireless
     * as part of the forget, which drops a live wireless session). An UNBONDED record — one the app
     * remembers but the box holds no link key for — is a LOCAL history delete only: the box has
     * nothing to forget, and its FORGET_DEVICE handler unconditionally restarts wireless
     * (`ccpa/ocbmd/src/main.rs`, the `MGMT_FORGET_DEVICE` arm), so sending it would bounce the
     * radios for nothing.
     */
    fun forgetDevice(btMac: String) {
        resetRetry.cancel()
        val mac = btMac.lowercase()
        val bonded = mac in bondedMacs
        logInfo("[DEVICE_MGMT] Forget device: $btMac (bonded=$bonded${if (bonded) "" else " — local history delete, nothing sent"})", tag = Logger.Tags.ADAPTR)

        // Optimistically remove for a responsive UI, and suppress the MAC from merges while the
        // box processes the forget — its snapshot still contains the device for a while.
        synchronized(deviceListLock) {
            recentlyForgotten[mac] = SystemClock.elapsedRealtime() + FORGET_SUPPRESS_MS
        }
        // Delete the remembered record in the same breath. `recentlyForgotten` is in-memory and
        // elapsedRealtime-based, so it cannot cover storage: without this the device returns when
        // the window expires, or on the next app launch.
        knownStore?.update { snap ->
            snap.copy(
                devices = snap.devices - mac,
                preferredMac = snap.preferredMac?.takeIf { it != mac },
                priority = snap.priority - mac,
            )
        }
        bondedMacs = bondedMacs - mac
        // Its Cluster and Driving settings go with it ([DriverProfiles]).
        DriverProfiles.forget(context, mac)
        mutateDeviceList { list -> list.filter { it.btMac.lowercase() != mac } }
        callback?.onDeviceListChanged(_pairedDevices)
        notifyDeviceListeners()

        if (!bonded) return
        // The box restarts wireless for the forget: no BOND_LOST from it, and a window waits for it (8 Nov bench).
        phoneSetup.onForgetSent()
        scope.launch(Dispatchers.IO) {
            val status = client?.mgmtAction(Ocbm.MGMT_FORGET_DEVICE, btMac.toByteArray(Charsets.US_ASCII))
            logInfo("[DEVICE_MGMT] FORGET_DEVICE($btMac) status=$status", tag = Logger.Tags.ADAPTR)
            delay(1000)
            pollBoxInfo()
        }
    }

    private val resetRetry = ResetPhoneRetry()
    private val reconnectReport = ReconnectReport()

    internal fun settingsRestart() = SettingsRestart(resetPhone(), SystemClock.elapsedRealtime())

    private fun resetPhone(): String? =
        bondedMacs.singleOrNull()?.takeIf {
            bondsRead && projectionMode == Ocbm.PM_WIRELESS_CP && it.equals(connectedBtMac, ignoreCase = true)
        }

    // Apply and restart builds a new manager. Only its first start may use the previous phone.
    internal fun resumeAfterSettings(restart: SettingsRestart) {
        reconnectReport.begin("settings", restart.startedMs)
        restart.phone?.let(resetRetry::armFirstStart)
    }

    private fun canRetrySession(session: OcbmClient): Boolean {
        if (released || resetInFlight || heldOff != null) return false
        return client === session && session.subscribed
    }

    private fun watchResetPhone(
        mac: String,
        ticket: Long,
    ) {
        val session = client ?: return
        if (!session.subscribed) return
        scope.launch {
            logInfo("[RECONNECT] Watching for phone progress after reset")
            delay(ResetPhoneRetry.WAIT_MS)
            if (!canRetrySession(session)) return@launch
            val idle = state == State.CONNECTING && !phoneInCarPlay && connectAttempt.value == null
            val ready = boxHealthKnown && !pairWindowOpen && pairingCode == null && phonePolicySupported && bondsRead
            if (!resetRetry.take(ticket, mac, bondedMacs, idle, ready)) {
                logInfo("[RECONNECT] action=skip idle=$idle ready=$ready sameSoleBond=${bondedMacs.singleOrNull() == mac} state=$state")
                return@launch
            }
            reconnectReport.retry()
            logInfo("[RECONNECT] reason=idle_after_30s action=request_phone")
            connectPhone(mac)
        }
    }

    /**
     * The clean-slate reset behind BOTH Settings ▸ Reset Connection and the overlay's Reset Device.
     *
     * CT_STOP → close OCBM → release the USB interface → wait for the box's own session-end
     * lifecycle → reclaim USB → HELLO with a NEW instance nonce → SUBSCRIBE. The sequence, the
     * stage order and the wait's derivation live in [CleanSlateReset]; this is only its binding
     * to the manager. Runs entirely under [lifecycleMutex] so nothing (a USB-attach start, a
     * link-dead error) can interleave with the half-torn-down state.
     *
     * Ending the phone session is intended: the box tears projection down on the GONE edge
     * (`tools/session_supervisor.sh` `teardown`), and the new session re-arms it.
     */
    suspend fun cleanSlateReset(retryPhone: Boolean = true): Boolean {
        // One at a time, claimed as it is asked: a second one asked while the first waits for the lifecycle lock or runs is
        // refused at once, rather than running again after it (Reset connection tapped during the automatic one, say).
        if (released || !cleanSlate.claim()) return false
        // On the manager's scope, the caller only awaiting it: a Troubleshoot pane left mid-reset cancelled the reset's
        // own coroutine, so the session it ended never came back (the 13 Nov lifecycle review). release() still stops it.
        return detached("Reset connection") {
            reconnectReport.begin("reset", SystemClock.elapsedRealtime())
            val mac = if (retryPhone) resetPhone() else null
            val ticket = resetRetry.begin()
            runClaimedReset()
            if (mac != null) watchResetPhone(mac, ticket)
            true
        }
    }

    /**
     * The automatic reset after a Wi-Fi set-up ([linkRestart]): [cleanSlateReset]'s, started on this manager's scope with
     * nobody awaiting it, [done] once it is over however it ends; false, with nothing started, while one is asked or runs.
     */
    private fun resetForLink(done: () -> Unit): Boolean {
        if (released || !cleanSlate.claim()) return false
        scope.launch {
            try {
                runClaimedReset()
            } finally {
                done()
            }
        }
        return true
    }

    /** The claimed reset's sequence under the lifecycle lock, its claim let go however it ends. */
    private suspend fun runClaimedReset() {
        try {
            lifecycleMutex.withLock { withContext(Dispatchers.IO) { cleanSlate.sequence() } }
        } finally {
            cleanSlate.release()
        }
    }

    /**
     * Ends the session for a rebuild with new settings (Settings' "Reset now", owner 10-28): the
     * clean-slate reset's stop and box settle, without its reconnect, because a new manager connects
     * next with a new instance nonce. [resetInFlight] stays true from here on, so the deferred
     * display-mode apply does not rebuild while the box is still ending the phone session.
     */
    suspend fun endForRebuild() {
        if (released) return
        endingForRebuild = true
        heldOff = HELD_REBUILD
        lifecycleMutex.withLock {
            withContext(Dispatchers.IO) {
                stopImpl(preserveEscalation = true)
                setStatusText("Applying settings...")
            }
            delay(CleanSlateReset.BOX_TEARDOWN_SETTLE_MS)
        }
    }

    @Volatile private var endingForRebuild = false

    /** True while [cleanSlateReset] or [endForRebuild] is in flight — the UI keeps its spinner on this. */
    val resetInFlight: Boolean get() = cleanSlate.isInFlight || endingForRebuild

    /** Reset connection is asked or runs, Settings' or the automatic one after a Wi-Fi set-up: Troubleshoot's rows follow it. */
    val resetRunning: StateFlow<Boolean> get() = cleanSlate.inFlight

    private val cleanSlate =
        CleanSlateReset(
            object : CleanSlateReset.Steps {
                override fun stopSession() {
                    // Escalation context preserved: a reset is diagnostic recovery, not a fresh
                    // install — the NEXT failure should still read as "after a prior session".
                    stopImpl(preserveEscalation = true)
                    beginWifiChance(WifiChance.Trigger.RESET)
                }

                override fun rotateInstanceNonce(): Int {
                    val old = instanceNonce
                    instanceNonce = HostInstanceNonce.fresh(previous = old)
                    logInfo(
                        "[LIFECYCLE] host instance nonce rotated %#010x -> %#010x".format(old, instanceNonce),
                        tag = Logger.Tags.ADAPTR,
                    )
                    return instanceNonce
                }

                override suspend fun reconnect() {
                    if (released) {
                        logWarn("[LIFECYCLE] released during clean-slate wait — not reconnecting", tag = Logger.Tags.ADAPTR)
                        return
                    }
                    startImpl()
                }

                override fun onStage(stage: CleanSlateReset.Stage) {
                    logInfo("[LIFECYCLE] clean-slate reset: $stage", tag = Logger.Tags.ADAPTR)
                    when (stage) {
                        CleanSlateReset.Stage.STOPPING -> setStatusText("Resetting...")
                        CleanSlateReset.Stage.WAITING_FOR_ADAPTER -> setStatusText("Waiting for adapter...")
                        CleanSlateReset.Stage.RECONNECTING -> setStatusText("Reconnecting...")
                        CleanSlateReset.Stage.DONE -> Unit // startImpl set the live text
                    }
                }
            },
        )

    private fun sendMediaButton(index: Byte) {
        val c = client ?: return
        mediaControlGeneration.incrementAndGet()
        if (index == Ocbm.MEDIA_BTN_NEXT || index == Ocbm.MEDIA_BTN_PREV) {
            val now = SystemClock.elapsedRealtime()
            skipAftermath.skipSent(now)
            scope.launch(Dispatchers.Main.immediate) {
                if (client !== c) return@launch
                titleDeadline?.cancel()
                trackSequence.skip(now)
                lastLengthAtMs = 0L
                skipAtMs = now
            }
        }
        scope.launch(Dispatchers.IO) { c.sendMediaButton(index) }
    }

    /**
     * The window after a skip this app sent in which a focus loss or a car-issued stop is the same
     * press reaching another source too, not the driver changing source ([SkipAftermath]).
     */
    private val skipAftermath = SkipAftermath()

    /** The one Play pressed for the phone at connect: the car's deferred `play()`, or the resume setting. */
    private val connectPlay = ConnectPlay(resumeOnConnect = { MusicStore.get(context).resumeOnConnect })

    /**
     * The phone's offer to carry route A's video over its own network (`setProxyParameters`), for this session;
     * its key and authorization are never logged.
     */
    @Volatile private var phoneProxy: PhoneProxy? = null

    /** Route A's tunnels to the phone's proxy, through the box ([Tunnels]). */
    private val tunnels = Tunnels(send = { op, id, data -> client?.sendTunnel(op, id, data) ?: false })

    /** Route A's player ([ExoVideoEngine]): built only when the phone queues a video, freed when it stops. */
    val videoEngine =
        ExoVideoEngine(
            context,
            mayPlay = { isParked },
            network = { phoneProxy?.let { TunnelDataSource.Factory(tunnels, it) } },
        )

    /** The phone offered (or withdrew) its network for route A's video. */
    private fun onPhoneProxy(params: Map<*, *>?) {
        val offer = PhoneProxy.from(params)
        phoneProxy = offer
        val what = if (offer != null) "its proxy on port ${offer.port}, so video comes over the phone's network" else "an offer that isn't usable"
        logInfo("[VIDEO] the phone offers $what", tag = Logger.Tags.ADAPTR)
    }

    /** The session ended: its proxy offer and every tunnel with it. */
    private fun forgetPhoneProxy(why: String) {
        phoneProxy = null
        tunnels.closeAll(why)
    }

    /** Route A: the phone's video Playback channel, relayed by the box ([VideoPlayback]). Inert unless the box offers video. */
    val videoPlayback =
        VideoPlayback(
            send = { stream, json -> client?.sendDataStream(stream, json) ?: false },
            engine = videoEngine,
            parked = { isParked },
            announce = { allowed, status -> sendVideoAllowed(allowed, status) },
            pausePhone = { sendMediaButton(Ocbm.MEDIA_BTN_PAUSE) },
            viaPhone = { phoneProxy != null },
        )
    private val mediaControlGeneration = AtomicLong()
    private var connectPlayJob: Job? = null

    /**
     * The first status of a session: a stopped phone may get one Play ([ConnectPlay]). True when it
     * was pressed; the session then reports PLAYING at once, as the car asked, so the connect-time
     * stop never becomes the state the car persists. If the phone has not started within
     * [CONNECT_PLAY_GRACE_MS] the report is taken back.
     */
    private fun connectPlayFor(playStatus: Int?): Boolean {
        val reason = playStatus?.let { connectPlay.onStatus(it) } ?: return false
        val generation = mediaControlGeneration.get()
        val checkAgain = mediaPlayer?.isAudible == true
        connectPlayJob?.cancel()
        connectPlayJob =
            scope.launch {
                // During reconnect the first STOP can trail the first audible PCM burst.
                // Allow a following phone status or an explicit control to supersede auto-resume.
                if (checkAgain) {
                    delay(120L)
                    if (generation != mediaControlGeneration.get() || lastPlayStatus != playStatus) {
                        if (PlayStatus.stopped(lastPlayStatus)) {
                            lastIsPlaying = false
                            pushPlaybackState()
                        }
                        return@launch
                    }
                }
                logInfo("[MEDIA] $reason: pressing Play for the stopped phone, rechecked=$checkAgain", tag = Logger.Tags.MEDIA_SESSION)
                sendMediaButton(Ocbm.MEDIA_BTN_PLAY)
                delay(CONNECT_PLAY_GRACE_MS)
                if (PlayStatus.stopped(lastPlayStatus)) {
                    logInfo("[MEDIA] the phone did not start within ${CONNECT_PLAY_GRACE_MS}ms of Play — reporting it paused", tag = Logger.Tags.MEDIA_SESSION)
                    lastIsPlaying = false
                    pushPlaybackState()
                }
            }
        return true
    }

    // ==================== Siri / telephony (3P shell) ====================

    /**
     * Trigger Siri: the `CMD_SIRI_DOWN`/`CMD_SIRI_UP` hold pair as one tap, exactly what the macOS
     * host's `siriPress()` sends (the bare `CMD_REQUEST_SIRI` is deprecated; iOS ignores it).
     * Non-blocking; false when no subscribed session exists. Any thread.
     */
    fun requestSiri(): Boolean {
        val c = client ?: return false
        val ok = c.sendSiriPress()
        logInfo("[SIRI] press -> ${if (ok) "sent" else "dropped (not subscribed)"}", tag = Logger.Tags.ADAPTR)
        return ok
    }

    /** Press-and-hold form for an in-app button: DOWN on touch, [siriUp] on release. */
    fun siriDown(): Boolean = client?.sendSiriDown() ?: false

    fun siriUp(): Boolean = client?.sendSiriUp() ?: false

    /**
     * `[INPUT_TELEPHONY][index]` on CH_INPUT — one tap of the uid-5 telephony HID (`Ocbm.TEL_*`;
     * DTMF digit d = `TEL_DIGIT0 + d`). The call-audio path drives this for answer / end / mute and
     * keypad; the CallStyle notification's actions land here too. Non-blocking (tx queue offer);
     * false = dropped because no subscribed session exists or the queue is full. Any thread.
     */
    fun sendTelephony(index: Byte): Boolean {
        val c = client ?: return false
        val ok = c.sendTelephony(index)
        logInfo("[TEL] button $index -> ${if (ok) "sent" else "dropped"}", tag = Logger.Tags.PHONE)
        return ok
    }

    /** Main thread. Reduce one iOS call record into the notification and fan it out. */
    private fun onCallState(cs: CallState) {
        callState = if (cs.isEnded) null else cs
        logInfo(
            "[CALL_STATE] ${CallState.statusName(cs.status)} dir=${cs.direction} ${cs.logLabel}" +
                (cs.label?.let { " ($it)" } ?: ""),
            tag = Logger.Tags.PHONE,
        )
        val host = callNotificationHost ?: return
        val before = host.presentation
        host.onCallState(cs)
        val after = host.presentation
        if (after != before) notifyCallListeners(after)
    }

    private fun notifyCallListeners(p: CallRoster.Presentation) {
        callPresentationState.value = p
        val snapshot = synchronized(callStateListeners) { callStateListeners.toList() }
        snapshot.forEach { it.onCallPresentation(p) }
    }

    /**
     * Session-scoped UI state that every teardown path must drop: no session means no call, no
     * route, and the box's last PROJ_MODE/HEALTH words are stale (it re-emits both on SUBSCRIBE).
     * Posts to main because the notification host and the focus claimer are main-thread objects
     * and the teardown paths run on IO under the lifecycle mutex.
     */
    private fun clearSessionUiState() {
        scope.launch {
            callState = null
            callNotificationHost?.let { h ->
                val before = h.presentation
                h.clear()
                if (before != CallRoster.Presentation.None) notifyCallListeners(CallRoster.Presentation.None)
            }
            appFocusClaimer?.setNavigating(false)
            if (pairingCode != null) {
                pairingCode = null
                callback?.onPairingCodeChanged(null)
            }
            onBoxStatus(Ocbm.PM_NONE, 0, false)
        }
    }

    /**
     * Just before the bring-up SUBSCRIBE: what the box replays to it may be the last host's session (9 Nov bench), so
     * hold it ([HelloReplay]) until a live CT_PROJ_MODE says whose it is, or [HELLO_REPLAY_HOLD_MS] passes. Any thread.
     */
    private fun holdHelloReplay() {
        helloReplayJob?.cancel()
        streamingStamp.reset()
        helloReplay.start()
        helloReplayJob =
            scope.launch {
                delay(HELLO_REPLAY_HOLD_MS)
                helloReplay.onTimeout()?.let { onReplayDecided(it, "still up after $HELLO_REPLAY_HOLD_MS ms") }
            }
    }

    /** Main thread. CT_PROJ_MODE, through the [helloReplay] hold. */
    private fun onProjMode(
        mode: Byte,
        replay: Boolean,
    ) {
        when (val v = helloReplay.onProjMode(mode, replay)) {
            HelloReplay.Verdict.Apply -> applyProjMode(mode)
            HelloReplay.Verdict.Hold ->
                logInfo("[SESSION] holding the box's replayed ${Ocbm.pmName(mode)}: it may be the last host's session", tag = Logger.Tags.ADAPTR)
            is HelloReplay.Verdict.Decided -> onReplayDecided(v.release, "PROJ_MODE ${Ocbm.pmName(mode)}${if (replay) " (replay)" else ""}")
        }
    }

    /** Main thread. A phone's session ending (a mode to NONE) is the phone leaving ([phoneSessionEnded]). */
    private fun applyProjMode(mode: Byte) {
        val before = projectionMode
        onBoxStatus(mode, boxHealth, boxHealthKnown)
        if (mode == Ocbm.PM_NONE && before != Ocbm.PM_NONE) phoneSessionEnded()
    }

    /**
     * Main thread. The phone's session ended inside this Carlink session (PROJ_MODE to NONE, SEV_PHONE_ABSENT): no phone
     * is connected for the pairing screen, and the next phone starts from no track. On the 9 Nov bench a phone that
     * played nothing showed the last phone's track, app and art: its first, empty frame was merged with the cache, which
     * only a stop, an adapter reboot or an error cleared.
     *
     * The keyed edge is re-armed too, so the next phone's first video key runs [sessionKeyed] as the first phone's did.
     * The client raises it once per A/V generation, and after a switch nothing told the pairing screen a phone was
     * connected: an Add phone window opened before the switch ran out over the connected phone and said "No iPhone
     * paired" (9 Nov bench, eb41fcab).
     */
    private fun phoneSessionEnded() {
        phoneSetup.onPhoneLeft()
        carGps?.stop("the phone's session ended")
        vehicleStatusFeed.stop()
        clearCachedMediaMetadata()
        client?.reannounceKeyed()
        streamingStamp.reset()
    }

    /** Main thread. The hold is over: apply what was held when it is this session's, drop it when it was the last host's. */
    private fun onReplayDecided(
        r: HelloReplay.Release,
        why: String,
    ) {
        helloReplayJob?.cancel()
        val action = WifiAttach.onDecided(r.live, r.mode, transport is WifiBulkTransport)
        if (action == WifiAttach.Action.ATTACH) r.mode?.let(::attachToRunningSession)
        // Attached or not, no phone is known to be in a session yet: its first video key says "Phone connected".
        WifiAttach.statusOnDecided(action, lastStatusText)?.let(::setStatusText)
        if (!r.live) {
            logInfo("[SESSION] the box's replayed session ended at once ($why): the last host's; its phone and video key dropped", tag = Logger.Tags.ADAPTR)
            client?.reannounceKeyed()
            streamingStamp.reset()
            r.mode?.let(::applyProjMode)
            // The epoch opens now, as it does once a live state is known, not at the phone's own key seconds later: opened
            // there, on main, it lost the race with the read thread, and the phone's first codec config and frames went to
            // no pipe (15 Nov, 10:24:30: nopipe=3, the decoder waited for the next config; the 16 Nov 17:15 app start opened
            // it only as the key's handler ran on main). The last host's replay came before this NONE, with no pipe to go to.
            startCodecIfDeferred()
            return
        }
        logInfo("[SESSION] the box's state at SUBSCRIBE is live ($why)", tag = Logger.Tags.ADAPTR)
        r.mode?.let(::applyProjMode)
        r.identity?.let(::onPhoneIdentity)
        if (r.keyed) sessionKeyed()
        startCodecIfDeferred()
    }

    /** Main thread. */
    private fun onBoxStatus(
        mode: Byte,
        health: Int,
        known: Boolean,
    ) {
        if (mode == projectionMode && health == boxHealth && known == boxHealthKnown) return
        val modeChanged = mode != projectionMode
        if (modeChanged) logInfo("[STATUS] adapter mode -> ${Ocbm.pmName(mode)}", tag = Logger.Tags.ADAPTR)
        // The pairing window just closed (it closes 10 s after a new phone bonds): ask for the bond
        // list again, so a phone added through "Add phone" shows up without reopening Settings.
        val pairWindowClosed = boxHealthKnown && boxHealth and Ocbm.BH_PAIR_WINDOW != 0 && health and Ocbm.BH_PAIR_WINDOW == 0
        projectionMode = mode
        boxHealth = health
        boxHealthKnown = known
        if (modeChanged) _phoneNews.update { it + 1 } // the phone's transport: wired or wireless
        callback?.onBoxStatusChanged(mode, health, known)
        if (pairWindowClosed) {
            logInfo("[PAIRING] window closed — refreshing the phone list", tag = Logger.Tags.ADAPTR)
            refreshDeviceList()
        }
        val text = boxStatusText()
        synchronized(boxStatusListeners) { boxStatusListeners.toList() }.forEach { it.onBoxStatus(text) }
    }

    /** One line for the dashboard: "WIRED_CP · HCI|iap2d|airplayd", or "" before the box has said anything. */
    fun boxStatusText(): String {
        val mode = if (projectionMode == Ocbm.PM_NONE && !boxHealthKnown) "" else Ocbm.pmName(projectionMode)
        val health = if (boxHealthKnown) Ocbm.bhString(boxHealth) else ""
        return listOf(mode, health).filter { it.isNotEmpty() }.joinToString(" · ")
    }

    /**
     * Send a multi-touch event.
     *
     * Signature preserved so `MainScreen.handleTouchEvent` is untouched, including its deadband,
     * ACTION_CANCEL UP-synthesis and DOWN→MOVE demotion.
     *
     * **Two contacts, because that is exactly what Apple's descriptor holds.** The box now
     * advertises `HIDTouchScreenMultiCreateDescriptor`, which declares two `Finger` collections —
     * enough for pinch, zoom and rotate. Pointers beyond the first two are dropped rather than
     * remapped: `airplayd` would have to evict a live contact to make room, which breaks the
     * gesture already in progress.
     *
     * Ordering by [MessageSerializer.TouchPoint.id] keeps a given finger on a stable slot for the
     * life of the gesture. That matters because the box routes by the id we send here, and a
     * contact that changed slot mid-pinch would read as a jump.
     *
     * One `INPUT_TOUCH` frame goes out per pointer; the box coalesces them into the single
     * two-finger HID report the descriptor requires.
     */
    fun sendMultiTouch(touches: List<MessageSerializer.TouchPoint>) {
        val c = client ?: return
        if (touches.isEmpty()) return
        for (t in touches.sortedBy { it.id }.take(MAX_CONTACTS)) {
            val phase =
                when (t.action) {
                    MultiTouchAction.DOWN -> Ocbm.TOUCH_DOWN
                    MultiTouchAction.MOVE -> Ocbm.TOUCH_MOVE
                    MultiTouchAction.UP -> Ocbm.TOUCH_UP
                    else -> continue
                }
            // Non-blocking by construction (the client queues), so no dispatch hop is needed and the
            // touches keep their ordering with respect to each other and to earlier frames.
            c.sendTouch(phase, t.x, t.y, finger = t.id)
        }
    }

    suspend fun rebootAdapter() {
        lifecycleMutex.withLock {
            withContext(Dispatchers.IO) { rebootAdapterImpl() }
        }
        // Normally the adapter's USB_DEVICE_ATTACHED broadcast reconnects ([onUsbDeviceAttached]).
        // Should that broadcast never come, search anyway once the adapter has had time to return
        // (the OCBM box was back on USB within ~10 s on the emulator, 2026-10-20); the search itself
        // keeps scanning for a while, so a slower box is still found.
        rebootWait =
            scope.launch {
                delay(REBOOT_FALLBACK_MS)
                if (rebootAtMs != 0L) startIfDisconnected("no attach broadcast ${REBOOT_FALLBACK_MS / 1000}s after the reboot")
            }
    }

    /** When [rebootAdapter] ran (elapsedRealtime), until the adapter is seen again; 0 = not waiting. */
    @Volatile private var rebootAtMs = 0L

    /**
     * A known adapter attached (USB_DEVICE_ATTACHED broadcast, MainActivity's USB receiver).
     *
     * With the USB bridge installed this broadcast is Carlink's only sign that the adapter is back:
     * the platform hands the attach INTENT to the bridge (the fixed USB handler), so MainActivity's
     * onNewIntent never sees it. Without this, Reboot adapter left Carlink DISCONNECTED until the
     * app was reopened (emulator, 2026-10-20). Carlink2's receiver had the attach action; the port
     * dropped it. A replug after Disconnect adapter reconnects the same way, as its text promises.
     */
    fun onUsbDeviceAttached() {
        if (released) return
        val now = SystemClock.elapsedRealtime()
        ColdStart.process.adapterSeen(now)
        val since = rebootAtMs
        if (since != 0L) {
            rebootAtMs = 0L
            logInfo("[REBOOT] adapter back on USB ${(android.os.SystemClock.elapsedRealtime() - since) / 1000}s after the reboot", tag = Logger.Tags.USB)
        }
        // Ends a display-on wake's wait for it, and an adapter search's wait between its looks, at once.
        usbAttaches.attached(now)
        // The adapter's boot: in Wi-Fi mode no USB for a while ([WifiFair.ADAPTER_BOOT_GRACE_MS]), and Wi-Fi a fair chance.
        UsbGateStamps.process.attached()
        beginWifiChance(WifiChance.Trigger.ADAPTER_ATTACHED)
        if (starts.awaitingAttach) {
            // That wake connects to it with its short HELLO; a start of this one's would take the lock first, with 20 s.
            logInfo("[USB] Adapter attached — the display-on wake connects to it", tag = Logger.Tags.USB)
            return
        }
        scope.launch { startIfDisconnected("Adapter attached") }
    }

    /** The head unit's display is on, by the system's word; fails open, so a failed query never blocks connecting. */
    private fun isInteractive(): Boolean = runCatching { powerManager.isInteractive }.getOrDefault(true)

    private fun callActive(): Boolean = voiceRouter?.isCallActive() == true

    /**
     * The head unit's display went off (MainActivity: its display listener and the screen-off broadcast, both; the
     * second is a no-op). Starts the [DisplayOff] wait; the session itself carries on through it.
     */
    fun onDisplayOff(source: String) {
        if (released || !displayOn) return
        displayOn = false
        connectTimer.displayOff(SystemClock.elapsedRealtime(), SystemClock.uptimeMillis()) // ledger
        starts.displayOff()
        logInfo(
            "[POWER] display OFF ($source): state=$state driving=$isDriving call=${callActive()}; the session ends in " +
                "${DisplayOff.waitText()} unless the display comes back",
            tag = Logger.Tags.USB,
        )
        displayOffJob?.cancel()
        displayOffJob =
            scope.launch {
                while (true) {
                    delay(DisplayOff.graceMs)
                    val decision = DisplayOff.atGraceEnd(displayOn, isDriving, callActive())
                    logInfo("[POWER] display off ${DisplayOff.waitText()}: state=$state driving=$isDriving call=${callActive()} -> $decision", tag = Logger.Tags.USB)
                    when (decision) {
                        DisplayOff.Decision.DISPLAY_ON -> return@launch
                        DisplayOff.Decision.KEEP_DRIVING, DisplayOff.Decision.KEEP_CALL -> continue
                        DisplayOff.Decision.END_SESSION -> {
                            endForDisplayOff()
                            return@launch
                        }
                    }
                }
            }
    }

    /**
     * The display stayed off, parked, with no call: end the session as Close app does (CT_STOP, close OCBM, release
     * USB; DISCONNECTED drops the wake lock and the foreground service) and stay dormant. The box then goes idle and
     * finishes a confirmed install ("Remove stock CarPlay") once Carlink stays away.
     */
    private suspend fun endForDisplayOff() {
        dormantForDisplayOff = true
        cancelReconnect()
        logWarn("[POWER] display still off, parked, no call: ending the session; dormant until the display is on", tag = Logger.Tags.USB)
        disconnect()
        releaseWakeLock()
        CarlinkMediaBrowserService.stopConnectionForeground(context)
    }

    /**
     * The head unit's display came on. Within the wait the session was never touched; after it, Carlink wakes and
     * connects ([WakeStarts.displayOn]).
     */
    fun onDisplayOn(source: String) {
        if (released || displayOn) return
        displayOn = true
        displayOffJob?.cancel()
        val wasDormant = dormantForDisplayOff
        dormantForDisplayOff = false
        reconnects.reset()
        logInfo("[POWER] display ON ($source): state=$state dormant=$wasDormant", tag = Logger.Tags.USB)
        beginWifiChance(WifiChance.Trigger.DISPLAY_ON)
        // One reading for both: the ledger matches the wake WakeStarts reports back by this time.
        val now = SystemClock.elapsedRealtime()
        connectTimer.displayOn(now, SystemClock.uptimeMillis()) // ledger
        starts.displayOn(wasDormant, now)
    }

    private fun rebootAdapterImpl() {
        // Escalation counters are deliberately preserved: reboot is user-initiated recovery, not
        // a clean-slate reset, so a user who reboots after several short sessions still gets the
        // right escalation messaging on the next attempt.
        logWarn("[LIFECYCLE] Reboot adapter requested (~50 s absence expected)", tag = Logger.Tags.ADAPTR)
        connectTimer.sessionDown(SystemClock.elapsedRealtime()) // ledger
        cancelReconnect()
        cancelDelayedKeyframe()
        stopMicrophoneCapture()

        runCatching { client?.mgmtAction(Ocbm.MGMT_REBOOT) }

        retireVideoEpoch("adapter rebooting")
        releaseAudio()
        val overUsb = transport.isUsb()
        client?.stop()
        // The adapter's next start comes up in Wi-Fi mode; its boot grace (at the attach) and this quiet keep USB off it.
        if (overUsb) quietAfterUsbStop()
        client = null
        transport?.stop()
        transport = null
        linkEnded()

        codecDeferred = true
        currentPhoneType = null
        currentWifi = null
        callback?.onPhoneTypeChanged(PhoneType.UNKNOWN)
        clearCachedMediaMetadata()
        clearSessionUiState()
        setState(State.DISCONNECTED)
        rebootAtMs = android.os.SystemClock.elapsedRealtime()
        setStatusText("Adapter rebooting...")
        beginWifiChance(WifiChance.Trigger.REBOOT)
    }

    /**
     * Release all resources. IRREVERSIBLE — a new instance is required afterwards.
     */
    fun release() {
        reconnectReport.finish(SystemClock.elapsedRealtime(), "released")?.let { logInfo(it) }
        // Gate future starts FIRST (covers callers on foreign scopes this manager cannot cancel),
        // then cancel the scope so in-flight coroutines die at their next suspension point rather
        // than racing the synchronous teardown below.
        released = true
        endPerformance()
        connectTimer.closing(SystemClock.elapsedRealtime()) // ledger: a connect in flight ended early
        scope.cancel()
        adapterNetwork.release() // the AP link's network request: this manager's, never left behind
        wifiWatch.stop() // the head unit's Wi-Fi watch: this manager's too

        stop()
        stockConversion.reset()

        releaseAudio()

        driveMonitor?.stop()
        driveMonitor = null
        appFocusClaimer?.stop()
        appFocusClaimer = null
        callNotificationHost?.release()
        callNotificationHost = null
        videoPlayback.reset() // frees route A's player, if one was built
        forgetPhoneProxy("Carlink is closing")
        if (live === this) live = null

        // Every mutation is written through, so this only drains a queued last delta — the history
        // itself is already on disk.
        knownStore?.close()
        knownStore = null

        microphoneManager?.stop()
        microphoneManager = null
        micSendExecutor.shutdownNow()

        // Unconditional, because the only other callers of these two sit inside setState's
        // DISCONNECTED branch and BOTH ways in can be swallowed: setState dispatches through
        // `scope` when off-main and scope.cancel() above kills that post, while a teardown that
        // already reached DISCONNECTED makes the later setState a no-op (oldState == newState).
        // Losing the race leaked a partial wake lock until its 2 h timeout plus an FGS
        // notification outliving the manager.
        releaseWakeLock()
        CarlinkMediaBrowserService.stopConnectionForeground(context)

        // MediaSession is service-scope owned — do NOT release it here. Detaching our callback is
        // sufficient and necessary: releasing the session fires onSessionDestroyed on every bound
        // controller, and CarLauncher does not rebind to a new token.
        //
        // Direct instance() call, not the gated getter: `released` is already true, so the getter
        // returns null and the detach would silently no-op. Compare-and-clear so we never clobber
        // a callback a newer manager already attached.
        attachedMediaControlCallback?.let { mine ->
            MediaSessionManager.clearMediaControlCallbackIf(mine)
        }
        attachedMediaControlCallback = null

        logInfo("CarlinkManager released", tag = Logger.Tags.ADAPTR)
    }

    /**
     * Handle USB device detachment, for immediate detection of a physical unplug rather than
     * waiting for transfer errors.
     */
    fun onUsbDeviceDetached() {
        logWarn("[USB] Device detached broadcast received", tag = Logger.Tags.USB)
        if (state == State.DISCONNECTED) {
            logInfo("[USB] Already disconnected, ignoring detach", tag = Logger.Tags.USB)
            return
        }
        val overUsb = transport is BridgeBulkTransport || transport is UsbDirectTransport
        if (!WifiAttach.detachEndsSession(wifiLink.current.wifiChosen, overUsb)) {
            // Wi-Fi mode, USB not the road in use (linked over Wi-Fi, or a start still searching): the Wi-Fi link decides.
            logInfo("[USB] detach in Wi-Fi mode with USB not in use: ignored", tag = Logger.Tags.USB)
            return
        }
        handleError("USB device physically disconnected")
    }

    // ==================== Video lifecycle ====================

    /**
     * Open a video epoch on [surface].
     *
     * Ordering is load-bearing: the renderer must be constructed and started before the seam is
     * pointed at its pipe, or the first frames land in a pipe nobody is draining.
     *
     * [buildAhead] false: its decoder is built at the stream's parameter sets, not ahead (the picture watchdog's rebuild,
     * an idle decoder released), and its stream's setup is still left for the next epoch ([StreamSetups.notAhead]).
     * [rebuiltFor]: the wait the picture watchdog's rebuild opened it for. [idleDropped]: it was opened to release an idle
     * one, and is built ahead again when a phone shows up ([EpochKeeper.phoneComing]).
     */
    @Synchronized
    private fun openVideoEpoch(
        surface: Surface,
        buildAhead: Boolean = true,
        rebuiltFor: Long = PictureGate.NONE,
        idleDropped: Boolean = false,
    ) {
        val lanes = client?.lanes ?: return
        if (videoEpoch != null) return
        if (helloReplay.holding) {
            // The box's replayed video may be the last host's session; it would latch that phone's codec (9 Nov bench).
            logDebug("[LIFECYCLE] Video epoch held: the box's state at SUBSCRIBE isn't known to be live yet", tag = Logger.Tags.VIDEO)
            return
        }
        if (!surface.isValid) {
            logWarn("[LIFECYCLE] Video epoch skipped — surface invalid", tag = Logger.Tags.VIDEO)
            return
        }

        val seq = videoEpochSeq.incrementAndGet()
        val openedAt = SystemClock.elapsedRealtime()
        val pipe = SeamPipe(VIDEO_PIPE_BYTES, VIDEO_PIPE_DEPTH, name = "cp-video", log = ocbmLog, stallLimitMs = VIDEO_PIPE_STALL_LIMIT_MS)
        val watch =
            PictureWatch({ pictureGate.waiting }, SystemClock::elapsedRealtime, pictureGate::videoIn) { wait, frame ->
                onPictureDrawn(seq, wait, frame)
            }
        val setups = if (buildAhead) streamSetups else streamSetups.notAhead()
        val renderer =
            VideoRenderer(config.width, config.height, surface, picture = watch, setups = setups) {
                client?.requestKeyframe()
            }
        if (projection?.custom == true) {
            renderer.onStartupFailure = { if (startup.failed()) projectionFailed.value = true }
            renderer.onFirstOutput = startup::rendered
        }
        renderer.performance = { lanes.performance }
        pipe.onShed = { lanes.performance?.add(Metric.VIDEO_QUEUE) }
        renderer.start()
        val thread = lanes.runConsumer("cp-video", pipe) { renderer.consume(it) }
        // The current epoch before any video can reach it: its first frame is offered as the picture only as the current one's.
        videoEpoch = VideoEpoch(seq, pipe, renderer, thread, watch, openedAt, rebuiltFor, idleDropped)
        lanes.videoSeam.attach(pipe)
        codecDeferred = false

        // Every epoch MUST ask for one, and it has to happen here rather than at the call sites.
        // A fresh VideoRenderer has an empty parameter-set cache, and VideoSeam emits the
        // opcode-1 VideoConfig exactly once per session — attach() re-emits nothing. So a
        // mid-session epoch sees only frame AUs, and it cannot ask for a keyframe itself:
        // handleMessage returns at `if (!configured)` BEFORE reaching its own !sawKeyframe
        // request. VideoSeam.onGap cannot cover it either, because frames keep decrypting and
        // seq keeps advancing whether or not a pipe is attached, so there is no gap to detect.
        // Under gm_ccpa this was free — attaching a renderer dropped the seam socket and the box
        // force-keyframed on re-dial. A virtual pipe is invisible to the box, so we ask.
        // Throttled at 500 ms client-side, so the paths that already request are unharmed.
        client?.requestKeyframe()

        logInfo("[LIFECYCLE] Video epoch #$seq open at ${config.width}x${config.height}" + if (buildAhead) "" else " (not built ahead)", tag = Logger.Tags.VIDEO)
        watchVideoStall(seq)
        watchPicture()
    }

    /**
     * Rebuild epoch [seq] if access units keep arriving and it draws nothing ([VideoStallWatch]): on the 9 Nov bench a
     * decoder latched to the wrong codec froze the frame, with touch dead, until the overlay watchdog happened to run.
     * The same 2 s look releases a decoder built ahead that has waited with no phone ([EpochKeeper.idleLook]).
     */
    private fun watchVideoStall(seq: Int) {
        scope.launch {
            while (true) {
                delay(videoStall.timing.sampleMs)
                val e = videoEpoch ?: return@launch
                if (e.seq != seq) return@launch
                val r = e.renderer
                val now = SystemClock.elapsedRealtime()
                if (epochKeeper.idleLook(now, e)) return@launch
                if (!videoStall.sample(seq, now, r.bytesIn.get(), r.framesRendered.get())) continue
                logWarn(
                    "[LIFECYCLE] Video epoch #$seq: access units arriving and no frame drawn for ${videoStall.timing.stallMs} ms " +
                        "(${r.videoCodec?.label ?: "no codec"}) — rebuilding the decoder",
                    tag = Logger.Tags.VIDEO,
                )
                blameBuiltAhead(r)
                val surface = videoSurface ?: return@launch
                retireVideoEpoch("stall watchdog")
                openVideoEpoch(surface)
                return@launch
            }
        }
    }

    /**
     * [r]'s decoder, built ahead, proven by its stream and fed, drew nothing: whatever the cause, this head unit's decoders
     * are built as they always were, at the stream's parameter sets, for the rest of the process. One failure, not one a
     * wake. A decoder never fed (its stream's parameter sets never came) is not blamed.
     */
    private fun blameBuiltAhead(r: VideoRenderer) {
        if (r.builtAheadDrewNothing && streamSetups.buildAhead.turnOff()) {
            logWarn("[LIFECYCLE] the decoder built ahead was fed and drew nothing: not building ahead again in this process", tag = Logger.Tags.VIDEO)
        }
    }

    /**
     * [EpochKeeper]'s act on [epoch]: retired only while it is still the current one (the read thread may just have swapped
     * it, for a codec change, and that epoch is left alone), and the next opened for [why]. Under this manager's lock, as
     * every retire and open is. False when [epoch] was no longer current, or no next epoch opened.
     */
    private fun reopenVideoEpoch(
        epoch: EpochKeeper.Epoch,
        why: EpochKeeper.Reopen,
        forWait: Long,
    ): Boolean {
        val surface = videoSurface ?: return false
        synchronized(this) {
            if (videoEpoch !== epoch) return false
            when (why) {
                EpochKeeper.Reopen.PICTURE -> {
                    logWarn(
                        "[LIFECYCLE] Video epoch #${epoch.seq}: no frame of the phone's with the loading screen up — rebuilding its " +
                            "decoder at the stream's parameter sets",
                        tag = Logger.Tags.VIDEO,
                    )
                    retireVideoEpoch("picture watchdog")
                    openVideoEpoch(surface, buildAhead = false, rebuiltFor = forWait)
                }
                EpochKeeper.Reopen.IDLE -> {
                    logInfo(
                        "[LIFECYCLE] Video epoch #${epoch.seq}: its decoder built ahead had no video for ${epochKeeper.idle.idleMs / 1000} s " +
                            "— released until a phone shows up",
                        tag = Logger.Tags.VIDEO,
                    )
                    retireVideoEpoch("idle decoder built ahead")
                    openVideoEpoch(surface, buildAhead = false, idleDropped = true)
                }
                EpochKeeper.Reopen.AHEAD -> {
                    logInfo("[LIFECYCLE] a phone is coming: building the decoder ahead again", tag = Logger.Tags.VIDEO)
                    retireVideoEpoch("a phone is coming")
                    openVideoEpoch(surface)
                }
            }
            return videoEpoch != null
        }
    }

    /**
     * The picture watchdog, once per manager ([EpochKeeper.look]): asleep while the picture is up and once it fell back for
     * a wait, it looks at each wait until its picture comes or a new wait begins. The look reads the gate's wait itself,
     * after the delay, so a picture drawn meanwhile is answered with nothing. It acts on whatever epoch is current, so its
     * second look carries over the epoch its rebuild opened.
     */
    private fun watchPicture() {
        if (pictureDogJob?.isActive == true) return
        pictureDogJob =
            scope.launch {
                while (true) {
                    pictureGate.waits.first { it != PictureGate.NONE && it != epochKeeper.settled }
                    delay(epochKeeper.lookEveryMs())
                    epochKeeper.look(SystemClock.elapsedRealtime())
                }
            }
    }

    /**
     * The seam's codec config ([com.carlink.ocbm.seam.VideoSeam.onCodec]), on the read thread before it hands over the
     * parameter sets. iOS picks the codec per session, so a new phone in this A/V generation (an iOS 15 iPhone's H.264,
     * then an iOS 27 one's HEVC on the 9 Nov bench) must not reach a decoder that latched the other: a fresh epoch takes
     * these parameter sets instead.
     */
    private fun onSeamCodec(codec: VideoCodec) {
        val e = videoEpoch ?: return
        val latched = e.renderer.videoCodec ?: return
        if (latched == codec) return
        logWarn("[LIFECYCLE] Video epoch #${e.seq} decodes ${latched.label}; the stream is now ${codec.label}: a fresh epoch", tag = Logger.Tags.VIDEO)
        val surface = videoSurface
        // Not built ahead as the codec it is leaving: these parameter sets come next, and they build it.
        if (streamSetups.last?.codec != codec) streamSetups.last = null
        retireVideoEpoch("codec ${latched.label} -> ${codec.label}")
        if (surface != null) openVideoEpoch(surface)
    }

    /**
     * Retire the current video epoch.
     *
     * The join is NOT optional: without it a second decoder is configured while the first is
     * still draining, and this Intel VPU's codec pool is small enough that exhausting it leaves a
     * permanently black screen.
     */
    @Synchronized
    private fun retireVideoEpoch(why: String) {
        val e = videoEpoch ?: return
        videoEpoch = null
        codecDeferred = true
        logInfo("[LIFECYCLE] Retiring video epoch #${e.seq} — $why", tag = Logger.Tags.VIDEO)

        // Detach first so no further frames enter a pipe we are closing, then close to give the
        // consumer EOF, then flag the renderer, then wait for the codec to actually be released.
        client?.lanes?.videoSeam?.attach(null)
        e.pipe.close()
        e.renderer.stop()
        runCatching { e.thread.join(1500) }
        if (e.thread.isAlive) {
            logWarn("[LIFECYCLE] Video consumer #${e.seq} did not exit within 1500 ms", tag = Logger.Tags.VIDEO)
        }
    }

    /**
     * Rebuild the decoder without dropping the session.
     */
    fun resetVideoDecoder() {
        logInfo("[DEVICE_OPS] Resetting the video decoder", tag = Logger.Tags.VIDEO)
        val surface = videoSurface ?: return
        retireVideoEpoch("decoder reset requested")
        openVideoEpoch(surface)
    }

    /**
     * Handle Surface destruction — retire the epoch IMMEDIATELY.
     *
     * Called when SurfaceView's Surface is destroyed, which happens BEFORE onStop(). Waiting
     * would leave the codec rendering into a dead surface.
     *
     * Idempotent, and it must stay that way: `VideoSurface` can fire this twice per teardown
     * (DisposableEffect onDispose plus the SurfaceHolder callback) and designates this method as
     * the sole de-dup point.
     */
    fun onSurfaceDestroyed() {
        logInfo("[LIFECYCLE] Surface destroyed — retiring video epoch", tag = Logger.Tags.VIDEO)
        surfaceUpdateJob?.cancel()
        surfaceUpdateJob = null
        pendingSurface = null
        videoSurface = null
        retireVideoEpoch("surface destroyed")
    }

    /**
     * Start video if it was deferred — i.e. a session exists and a valid Surface has arrived.
     * Both orders happen, so both sides call this.
     */
    fun startCodecIfDeferred() {
        if (!codecDeferred) return
        val surface = videoSurface
        if (surface == null || !surface.isValid) {
            logWarn("[LIFECYCLE] Deferred video start skipped — no valid surface", tag = Logger.Tags.VIDEO)
            return // stays deferred; the debounce or resumeVideo() will retry
        }
        if (client?.lanes == null) {
            logDebug("[LIFECYCLE] Deferred video start skipped — no session yet", tag = Logger.Tags.VIDEO)
            return
        }
        openVideoEpoch(surface)
    }

    /**
     * Pause video when the app goes to background.
     *
     * Retiring the epoch is also the DROP POLICY, and that is the point: `SeamPipe.write` blocks
     * by design, so a paused-but-open pipe would backpressure the OCBM read thread and stall
     * audio and control traffic too. A closed pipe returns false immediately and counts.
     */
    fun pauseVideo() {
        cancelOverlayWatch()
        logInfo("[LIFECYCLE] Pausing video for background", tag = Logger.Tags.VIDEO)
        cancelDelayedKeyframe()
        retireVideoEpoch("app backgrounded")
    }

    /**
     * Resume video when the app returns to foreground.
     */
    fun resumeVideo() {
        logInfo("[LIFECYCLE] Resuming video for foreground", tag = Logger.Tags.VIDEO)
        val surface = videoSurface
        if (surface == null || !surface.isValid) {
            logInfo("[LIFECYCLE] Surface not ready — resume will happen via initialize()", tag = Logger.Tags.VIDEO)
            return
        }
        openVideoEpoch(surface)
        if (state == State.STREAMING || state == State.DEVICE_CONNECTED) {
            scheduleDelayedKeyframe()
        }
    }

    /**
     * Frames the current video epoch has handed to the Surface (0 with no epoch), for the Settings overlay's open and close
     * lines, so a frozen feed is told from a stale frame. The loading screen goes by [picture], not by this count.
     */
    fun videoFramesRendered(): Long = videoEpoch?.renderer?.framesRendered?.get() ?: 0L

    /** Sampled only while About is open. A gap cannot by itself diagnose the source of a dropout. */
    internal fun panelVisible(visible: Boolean) {
        logInfo("[PERF] diagnostics visible=$visible route=${client?.routeLabel}")
    }

    fun performance(): com.carlink.av.PerformanceSample {
        val epoch = videoEpoch
        val renderer = epoch?.renderer
        val lanes = client?.lanes
        val display = displayProfile?.panelDiagnostics() ?: "Display unavailable"
        val codec = renderer?.videoCodec?.label?.uppercase() ?: "Waiting for codec"
        val output = renderer?.output
        return com.carlink.av.PerformanceSample(
            display + (projection?.let { "\n${it.description}" } ?: ""),
            "${config.width} × ${config.height} requested · $projectionFps fps max · $codec" +
                (output?.description(config.width, config.height)?.let { "\n$it" } ?: ""),
            renderer?.framesRendered?.get() ?: 0,
            renderer?.ausDropped?.get() ?: 0,
            renderer?.decoderName ?: "No active decoder",
            output?.colors ?: "Waiting for decoder output",
            performanceAudio(),
            performanceGaps(lanes),
            epoch?.seq?.toLong() ?: -1L,
            lanes?.performance?.description() ?: "Waiting for stream",
        )
    }

    private fun performanceAudio(): String =
        mediaPlayer?.let {
            "${it.framesDecoded.get()} frames decoded · ${it.underrunTotal.get()} Android underruns" +
                "\n" + it.recovery.description
        } ?: "No audio session"

    private fun performanceGaps(lanes: OcbmAvLanes?): String {
        fun line(
            name: String,
            gaps: com.carlink.av.ArrivalGaps,
        ) = "$name · ${gaps.count}" + if (gaps.count > 0) " (last ${gaps.lastMs} ms)" else ""
        return lanes?.let {
            line("All traffic ≥750 ms", it.arrivals) + "\n" + line("Music ≥250 ms", it.mediaArrivals) +
                "\n${it.mediaPipe.shed.get()} media queue drops" +
                "\nSlowest processing · video ${it.longestVideoProcessingMs} ms · music ${it.longestMusicProcessingMs} ms" +
                "\nVideo sequence gaps ${it.videoSeam.gaps.get()}\n${it.videoSeam.waitingForKeyframeDrops.get()} frames skipped awaiting keyframe"
        } ?: "No adapter stream"
    }

    /**
     * The renderer's thread: epoch [seq] drew a frame while the gate waited for [wait]. The current epoch's first one is the
     * picture; a retired epoch's is not (its surface may already be another's).
     */
    private fun onPictureDrawn(
        seq: Int,
        wait: Long,
        frame: PictureWatch.FirstFrame,
    ) {
        if (videoEpoch?.seq != seq || !pictureGate.drawn(wait, frame)) return
        // As the gate keeps it: its video in is the wait's first, whichever epoch that reached.
        val shown = pictureGate.picture.value ?: frame

        fun before(t: Long) = if (t == 0L) "-" else "${shown.drawnAtMs - t} ms"
        logInfo(
            "[VIDEO] The phone's first frame drawn (epoch #$seq): its video came ${before(shown.videoInAtMs)} before it, " +
                "the decoder was ready ${before(shown.decoderReadyAtMs)} before it",
            tag = Logger.Tags.VIDEO,
        )
    }

    /**
     * The loading screen started to lift at [atMs] (MainScreen), over [frame], the phone's first one: the connect ledger's
     * picture, with that frame's video in and decoder ready. It only watches.
     */
    fun pictureShown(
        atMs: Long,
        frame: PictureWatch.FirstFrame,
    ) = connectTimer.picture(atMs, SystemClock.elapsedRealtime(), frame.videoInAtMs, frame.decoderReadyAtMs)

    private var overlayWatch: Job? = null

    internal fun onSettingsOpened() {
        logInfo("[UI_NAV] Opening SettingsScreen overlay (state=$state, frames=${videoFramesRendered()})", tag = "UI")
        cancelOverlayWatch()
    }

    private fun cancelOverlayWatch() {
        overlayWatch?.cancel()
        overlayWatch = null
    }

    /**
     * Recover video after the settings overlay closes.
     *
     * A keyframe request FIRST, not an epoch bump. The problem this solves is a stale frame while
     * the next natural IDR is up to a minute away — a keyframe fixes that for the price of one
     * frame, whereas an epoch bump costs a codec teardown, a configure and an IDR wait anyway.
     * The watchdog bumps the epoch only if the frame counter proves the keyframe did not help.
     *
     * Gated on a live video epoch, NOT on `state == STREAMING`: OCBM stamps STREAMING on the first
     * media metadata, so a session can sit in DEVICE_CONNECTED with video on screen indefinitely
     * (live-verified 2026-09-25: Back from Settings skipped the recovery there and left a stale
     * frame). A retired epoch (no session, or stopped) is "nothing to recover", and so is an epoch that has drawn no frame
     * yet: the watchdog rebuilds only video that was flowing before the overlay and doesn't resume after it ([OverlayRecovery];
     * 29 Nov, 19:11:41: a rebuild at CONNECTING with no frame drawn).
     */
    fun recoverVideoFromOverlay() {
        cancelOverlayWatch()
        val e = videoEpoch ?: return
        logInfo("[LIFECYCLE] Recovering video after overlay close (state=$state)", tag = Logger.Tags.VIDEO)
        val before = e.renderer.framesRendered.get()
        val inputs = e.renderer.pictureInputs.get()
        client?.requestKeyframe()
        if (!OverlayRecovery.watches(before)) {
            logInfo("[LIFECYCLE] No video yet in this epoch (state=$state): nothing stale for the overlay watchdog to rebuild", tag = Logger.Tags.VIDEO)
            return
        }

        overlayWatch =
            scope.launch {
                delay(OVERLAY_RECOVERY_WATCHDOG_MS)
                if (videoEpoch !== e || e.renderer.framesRendered.get() != before) return@launch
                val pictures = e.renderer.pictureInputs.get() - inputs
                if (pictures == 0L) {
                    logInfo("[LIFECYCLE] Overlay closed without new picture input, keeping decoder", tag = Logger.Tags.VIDEO)
                    return@launch
                }
                // Even a picture received just before the deadline gets a full decode window.
                delay(OVERLAY_RECOVERY_WATCHDOG_MS)
                if (videoEpoch === e && OverlayRecovery.rebuild(before, e.renderer.framesRendered.get(), pictures)) {
                    logWarn(
                        "[LIFECYCLE] No output after overlay despite $pictures incoming pictures — rebuilding decoder",
                        tag = Logger.Tags.VIDEO,
                    )
                    val surface = videoSurface ?: return@launch
                    retireVideoEpoch("overlay recovery watchdog")
                    openVideoEpoch(surface)
                }
            }
    }

    // ==================== OCBM session callbacks ====================

    /**
     * Status text for a CT_BT_PHASE value, or null for phases with nothing to say.
     *
     * Advisory and only roughly monotonic: never gate on ordering, and treat an unknown value as
     * progress. This is the only visibility the host has into the entire Bluetooth handshake,
     * which was otherwise a silent multi-second gap.
     */
    private fun btPhaseText(phase: Byte): String? =
        when (phase) {
            Ocbm.BTP_LINK_UP -> "Phone found — linking..."
            Ocbm.BTP_AUTHENTICATING -> "Authenticating..."
            Ocbm.BTP_AUTHENTICATED -> "Authenticated"
            Ocbm.BTP_IDENTIFYING -> "Identifying..."
            Ocbm.BTP_IDENTIFIED -> "Phone identified"
            Ocbm.BTP_WIFI_HANDOFF -> "Handing off to Wi-Fi..."
            else -> null
        }

    /** CT_PROJ_MODE / CT_BOX_HEALTH — both re-emitted by the box on every fresh SUBSCRIBE, so nothing caches across reconnects. */
    private fun wireBoxStatus(c: OcbmClient) {
        c.onProjMode = { mode, replay -> scope.launch { if (client === c) onProjMode(mode, replay) } }
        c.onBoxHealth = { flags -> scope.launch { if (client === c) onBoxStatus(projectionMode, flags, true) } }
    }

    /** CT_PAIRING_CODE -> the Pair / Cancel prompt ([pairingCode], [answerPairing]). */
    private fun wirePairingCode(c: OcbmClient) {
        c.onPairingCode = { code ->
            if (client === c) resetRetry.cancel()
            // The one value that MUST reach a human: it is matched against a prompt on the
            // iPhone, and until it is on screen the only place it exists is a logcat line nobody
            // is watching from the driver's seat. SSP Numeric Comparison needs a real yes/no on
            // BOTH ends, so the code is a PROMPT (Pair / Cancel -> answerPairing), not just text.
            scope.launch {
                if (client !== c) return@launch
                phoneSetup.onPairingCode(code)
                if (code.isNotEmpty()) {
                    setStatusText("Pairing code: $code")
                    pairingCode = code
                    callback?.onPairingCodeChanged(code)
                } else if (pairingCode != null) {
                    // A clear with no prompt showing is the box's replay on SUBSCRIBE (it mirrors
                    // an EMPTY /tmp/pairing_code) — not a pairing in progress. Measured 2026-09-25:
                    // it painted "Pairing..." over every fresh wired session's CONNECTING overlay.
                    setStatusText("Pairing...")
                    pairingCode = null
                    callback?.onPairingCodeChanged(null)
                }
            }
        }
    }

    /**
     * Wire [c]'s callbacks. Every one of them fires on the OCBM read thread or a client-owned
     * thread, never main — so anything touching Android state hops through [scope].
     */
    private fun wireClientCallbacks(c: OcbmClient) {
        c.onLanesArmed = { lanes -> onLanesArmed(c, lanes) }
        c.onLanesRetired = { onLanesRetired() }
        c.onTunnel = { op, payload -> tunnels.onMessage(op, payload) }

        wireSessionKeyed(c)
        wirePhonePresence(c)

        // Advisory only — the client's own backoff re-subscribes and tearing down here would
        // fight that recovery. Surfacing it just keeps the UI honest during the gap.
        c.onHostPresence = { present ->
            scope.launch {
                if (!present && state != State.DISCONNECTED) setStatusText("Re-establishing session...")
            }
        }

        c.onBtPhase = { phase ->
            if (client === c) resetRetry.cancel()
            phoneSetup.onBtPhase(phase)
            val text = btPhaseText(phase)
            scope.launch {
                if (client === c) epochKeeper.phoneComing(SystemClock.elapsedRealtime())
                if (text != null && state != State.STREAMING) setStatusText(text)
            }
        }

        wirePairingCode(c)

        // Hops through `scope` like every other callback here. It previously ran inline on the
        // read thread, which let a CT_UPLINK(on) arriving mid-teardown start an AudioRecord that
        // stopImpl had already passed — a hot mic surviving into the next session, where
        // onMicGate would early-return on the stale flag and uplink at the WRONG rate. The
        // identity check closes the same window from the other side.
        c.onUplinkGate = { on, rate, ch, codec ->
            scope.launch { if (client === c) onMicGate(on, rate, ch, codec) }
        }

        c.onPhoneIdentity = { json, _ ->
            scope.launch {
                if (helloReplay.onIdentity(json)) {
                    onPhoneIdentity(json)
                } else {
                    logInfo("[PHONE] identity held: the box's state at SUBSCRIBE isn't known to be live yet", tag = Logger.Tags.PHONE)
                }
            }
        }

        wireBoxStatus(c)

        c.onMetadata = { marker, payload -> onMetadata(marker, payload) }

        // FATAL only. A box-side SEV_HOST_GONE is recoverable and the client's own backoff
        // re-subscribes; tearing down on it would fight that recovery.
        val road = if (transport is WifiBulkTransport) "wi-fi" else "usb"
        c.onLinkDead = { reason -> handleError("$road — link dead: $reason", erroredClient = c) }
    }

    /**
     * The first per-stream key is the earliest truthful "a paired, keyed session exists"
     * signal — earlier than the first decoded frame, and unlike phone presence it proves the
     * crypto handshake completed.
     */
    private fun wireSessionKeyed(c: OcbmClient) {
        c.onSessionKeyed = {
            if (client === c) resetRetry.cancel()
            // Here on the read thread, before any of this phone's video is decoded: only a frame drawn from now on lifts
            // the loading screen, never the last phone's or the last host's still on the surface (or drawn just now).
            if (client === c) pictureGate.expect()
            scope.launch {
                // The key event and a link death can coincide (a connector jiggle at handshake).
                // Without this the stale post lands DEVICE_CONNECTED after the error path already
                // set DISCONNECTED, and both the reconnect backoff and the USB-attach intent are
                // gated on DISCONNECTED — so the app wedges at "Phone connected" with no session.
                if (client !== c) return@launch
                if (helloReplay.onKeyed()) {
                    sessionKeyed()
                } else {
                    logInfo("[SESSION] first video key held: the box's state at SUBSCRIBE isn't known to be live yet", tag = Logger.Tags.ADAPTR)
                }
            }
        }
    }

    /** SEV_PHONE_PRESENT / SEV_PHONE_ABSENT: the phone came or went within the session. */
    private fun wirePhonePresence(c: OcbmClient) {
        c.onPhonePresence = { present ->
            scope.launch {
                if (client !== c) return@launch
                if (present) resetRetry.cancel()
                if (!present) {
                    // The loading screen is back, as the screen's onPhoneLeft always brought it, until a phone draws again.
                    if (client === c) pictureGate.expect()
                    markPhoneLeft()
                    adapterPhone.absent()
                    phoneSessionEnded()
                } else if (client === c) {
                    epochKeeper.phoneComing(SystemClock.elapsedRealtime())
                }
                _phoneNews.update { it + 1 }
                if (present || state == State.DISCONNECTED) return@launch
                // Drop out of STREAMING: the phone's media is gone with it (the media session, the car's Play). The loading
                // screen and touch go by the picture, which the wait above took down, so the last decoded frame is
                // covered and this very status text shows. The OCBM session itself stays up by design.
                if (state == State.STREAMING) setState(State.DEVICE_CONNECTED)
                // The screen drops the touches it holds (bench 2026-11-02, 11:17: a session that dropped before its first
                // media never reached STREAMING, so the line above changed nothing).
                callback?.onPhoneLeft()
                videoPlayback.reset()
                forgetPhoneProxy("the phone left")
                setStatusText("Waiting for phone...")
            }
        }
    }

    /** Main thread. The session's first video key, once [helloReplay] lets it through: a paired, keyed phone is here. */
    private fun sessionKeyed() {
        hadPriorSession = true
        // Never back from STREAMING, and STREAMING now when this phone's media came first ([StreamingStamp]).
        when (streamingStamp.onKeyed(state)) {
            State.STREAMING -> markStreaming()
            State.DEVICE_CONNECTED -> setState(State.DEVICE_CONNECTED)
            else -> Unit
        }
        setStatusText("Phone connected")
        phoneSetup.onPhoneConnected()
        currentPhoneType = PhoneType.CARPLAY
        callback?.onPhoneTypeChanged(PhoneType.CARPLAY)
        startCodecIfDeferred()
        scheduleDelayedKeyframe()
        // Initial sync. A session that comes up while already in Drive gets no edge from
        // the monitor, so push the current value once the box can actually receive it.
        driveMonitor?.let { if (it.connected) setLimitedUI(it.driving) }
        // Route A's video: the phone hears whether it may play from the session's start, not knowing being no.
        videoPlayback.onParked(isParked)
    }

    private fun onLanesArmed(
        link: OcbmClient,
        lanes: OcbmAvLanes,
    ) {
        logInfo("[SESSION] A/V lanes armed", tag = Logger.Tags.ADAPTR)
        lanes.videoSeam.onCodec = { hevc -> onSeamCodec(if (hevc) VideoCodec.HEVC else VideoCodec.H264) }

        // Where CarPlay draws. Logged only when the pane appears or goes: a resize is ~250 steps.
        lanes.videoSeam.onViewArea = { r ->
            val before = viewAreaState.value
            if (before != r) {
                if (before == null || before.isFull != r.isFull) logInfo("[VIEW_AREA] CarPlay draws $r", tag = Logger.Tags.VIDEO)
                viewAreaState.value = r
            }
        }

        // Audio consumers must start here or the pipes fill and eventually backpressure the read
        // thread. Both are flag-only on stop(); their consume threads are the sole releasers.
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
        // A permanent focus loss means another AAOS source took over: a native head unit tells the
        // phone to pause, and so do we. The player re-requests focus when audible media resumes.
        val player =
            MediaAudioPlayer(
                am,
                musicBuffer = (projection?.layout ?: LayoutStore.get(context).current).music,
                onFocusLost = { reclaim ->
                    // ...unless the loss is the aftermath of a skip we just sent: the car gave the
                    // press to the radio as well, which started and took the focus. Keep the music.
                    if (skipAftermath.covers(SystemClock.elapsedRealtime())) {
                        logWarn(
                            "[FOCUS] lost right after a skip this app sent — the car gave the press to another source too; keeping the music, asking for the audio back",
                            tag = Logger.Tags.ADAPTR,
                        )
                        MediaSessionManager.wheelPressReachedAnotherSource() // [SWC], observed only
                        reclaim("the skip's aftermath")
                    } else {
                        sendMediaButton(Ocbm.MEDIA_BTN_PAUSE)
                    }
                },
                // Audible media while our own Siri/call sink still holds transient focus: iOS has
                // ended the session, so release the quiet sink and let AAOS hand focus back.
                onAudibleWhileSuppressed = {
                    voiceRouter?.releaseQuietSinks("media audible again", TransientFocusPolicy.MEDIA_RESUME_MIN_QUIET_MS)
                },
                onFocusEvent = { logInfo("[FOCUS] $it", tag = Logger.Tags.ADAPTR) },
                // Music became audible: re-publish the phone's state, which audibility no longer
                // overrides (1.02) — this only replays a push the dedup may have swallowed.
                onAudible = { scope.launch { pushPlaybackState() } },
            ).also { it.start() }
        lanes.mediaPipe.onShed = { lanes.performance?.add(Metric.MUSIC_QUEUE) }
        if (client === link && state == State.STREAMING) startPerformance(link, lanes)
        player.earlyAudio = { lanes.earlyAudio }
        player.performance = { lanes.performance }
        player.underrunTiming = { link.musicUnderrunTiming(lanes) }
        mediaPlayer = player
        lastPlayStatus?.let(player.recovery::phoneStatus)
        val router =
            VoiceRouter(
                context,
                onDuck = { ducked -> player.setDucked(ducked) },
                onAssistant = { speaking -> player.setAssistantSpeaking(speaking) },
                // Settings → Call Buffer, read when the call track opens so a change takes the next call.
                callBufferMultiplier = { CallAudioStore.get(context).callBuffer.bufferMultiplier },
                onCallAudio = { scope.launch { onCallAudioStarted() } },
            ).also { it.start() }
        voiceRouter = router

        lanes.runConsumer("cp-audio", lanes.mediaPipe) { player.consume(it) }
        lanes.runConsumer("cp-voice", lanes.voicePipe) { router.consume(it) }

        // The Surface may already be waiting; if not, initialize()'s debounce opens the epoch.
        scope.launch { startCodecIfDeferred() }
    }

    private fun onLanesRetired() {
        endPerformance()
        // Contract with OcbmAvLanes: the video pipe is OURS, so we must close it here. Lanes
        // close only the two audio pipes; a video consumer left parked on an open pipe would
        // hold its codec and burn the join timeout.
        retireVideoEpoch("lanes retired")
        releaseAudio()
        // No stream, no view area: the pane must not outlive the picture it sat beside.
        viewAreaState.value = null
    }

    private fun releaseAudio() {
        // Flag-only on both: each consume thread releases its own codec and track in its finally,
        // and it is the only thread allowed to. MediaAudioPlayer.stop() additionally releases a
        // primed but never-consumed track, which matters on every path where the media seam never
        // delivered.
        mediaPlayer?.stop()
        mediaPlayer = null
        voiceRouter?.stop()
        voiceRouter = null
    }

    // ==================== Microphone ====================

    /**
     * The box's mic gate.
     *
     * This replaces the whole riddleBox `VoiceMode` state machine. There, mic-on had to be
     * inferred from downlink audio commands, and the inference had a genuine hazard —
     * `PHONECALL_START` arrives ~130 ms BEFORE `SIRI_STOP`, so a naive reading killed the call's
     * microphone. Here the box states it outright and carries the negotiated format with it.
     */
    private fun onMicGate(
        on: Boolean,
        rate: Int,
        channels: Int,
        codec: Int,
    ) {
        voiceRouter?.onUplinkGate(on)
        micGateOn = on
        if (on) {
            // A renegotiated format must restart capture: the early-return in startMicrophoneCapture
            // would otherwise keep uplinking at the old rate.
            if (isMicrophoneCapturing && microphoneManager?.matchesFormat(rate, channels, codec) == false) {
                logInfo("[MIC] uplink format changed (${rate}Hz ${channels}ch codec=$codec) — restarting capture", tag = Logger.Tags.MIC)
                stopMicrophoneCapture()
            }
            micRate = rate
            micChannels = channels
            micCodec = codec
            startMicrophoneCapture(rate, channels, codec)
        } else {
            stopMicrophoneCapture()
            systemChoiceThisCall = false
            micRestarts = 0
        }
    }

    private fun startMicrophoneCapture(
        rate: Int,
        channels: Int,
        codec: Int,
    ) {
        if (isMicrophoneCapturing) return
        val mgr = microphoneManager ?: return

        val input = callMicInput()
        if (!mgr.start(captureProfileFor(rate, channels), codec, input)) {
            logError("[MIC] Capture failed to start", tag = Logger.Tags.MIC)
            return
        }
        isMicrophoneCapturing = true
        micInput = input

        // 20 ms of PCM per tick, matching the box's own RTP packetization. The cadence and the drain
        // size must change together or the stream underruns.
        val chunkSize = MicProfile.chunkBytes(rate, channels)
        val generation = micSendGeneration.incrementAndGet()
        micSendFuture?.cancel(false)
        var failures = 0
        micSendFuture =
            micSendExecutor.scheduleAtFixedRate({
                if (generation != micSendGeneration.get()) return@scheduleAtFixedRate
                try {
                    sendMicrophoneData(chunkSize)
                    failures = 0
                } catch (e: Exception) {
                    // Rate-limited: at 20 ms a persistent failure would log 50x/sec.
                    if (failures++ % 250 == 0) {
                        logError("[MIC] send threw (cadence kept alive, failures=$failures)", tag = Logger.Tags.MIC, throwable = e)
                    }
                }
            }, 0, MicProfile.TICK_MS.toLong(), java.util.concurrent.TimeUnit.MILLISECONDS)

        logInfo("[MIC] Capture started at ${rate}Hz ${channels}ch (drain ${chunkSize}B/tick)", tag = Logger.Tags.MIC)
        startEchoMonitor(rate, channels)
    }

    /**
     * The first caller audio of a call has arrived ([VoiceRouter]'s call track opened).
     *
     * The box opens the mic at the call stream's SETUP, before the phone sends any audio, so the
     * capture normally started before the app could know it was a call: [callMicInput] saw no call
     * and took the OS's choice, which made "Car call path" a no-op, and the echo monitor never
     * started. A call placed from Siri is the same, its mic already open. Now that it is known,
     * move the capture to the car's call input when that is the setting (a short restart at the
     * start of the call), and start the echo monitor either way.
     */
    private fun onCallAudioStarted() {
        if (!isMicrophoneCapturing) return
        val wanted = callMicInput()
        if (wanted != null && wanted.id != micInput?.id) {
            logInfo(
                "[CALL_AUDIO] call audio started with the mic on ${micInput?.let { AudioRouteInfo.device(it) } ?: "the OS choice"} — " +
                    "moving it to ${AudioRouteInfo.device(wanted)}",
                tag = Logger.Tags.MIC,
            )
            stopMicrophoneCapture()
            startMicrophoneCapture(micRate, micChannels, micCodec)
            return
        }
        if (callEchoMonitor == null) startEchoMonitor(micRate, micChannels)
    }

    // ---- Call echo monitor (ported from Carlink2 [223]) ------------------------------------------

    @Volatile private var callEchoMonitor: CallEchoMonitor? = null

    /**
     * During a phone call, measure how much of the caller's voice comes back in the mic audio we
     * send, and how late ([CallEchoMonitor], [ECHO_MON] lines every 3 s, a summary at call end).
     * Taps the caller's PCM at the call track and the mic PCM before encoding. Needs both at the
     * same rate, mono; otherwise it says so once and stays quiet. When Automatic put the call on
     * the car call path, the same tap feeds its [SilenceGuard] ([onCarPathSilent]).
     */
    private fun startEchoMonitor(
        rate: Int,
        channels: Int,
    ) {
        stopEchoMonitor()
        val router = voiceRouter ?: return
        val mic = microphoneManager ?: return
        if (channels != 1 || !router.isCallActive()) return
        val callMic = CallAudioStore.get(context).callMic
        val monitor =
            CallEchoMonitor(
                sampleRate = rate,
                bufferStats = { router.callTrackStats() },
                routing = { "callMic=${callMic.label} mic=${mic.routedInput()} ${router.callTrackStats()} os=${android.os.Build.DISPLAY}" },
                log = { logInfo(it, tag = Logger.Tags.MIC) },
            )
        var mismatchLogged = false
        router.callPcmTap = { pcm, off, len, r, ch ->
            if (r == rate && ch == 1) {
                monitor.onDownlink(pcm, off, len)
            } else if (!mismatchLogged) {
                mismatchLogged = true
                logInfo("[ECHO_MON] caller audio is ${r}Hz ${ch}ch, mic ${rate}Hz: can't compare them this call", tag = Logger.Tags.MIC)
            }
        }
        // Automatic on the car call path is guarded; a path the driver picked by hand is trusted as is.
        val guard = if (callMic.isAutomatic && micInput != null) SilenceGuard(rate) else null
        mic.uplinkPcmTap = { pcm, off, len ->
            monitor.onUplink(pcm, off, len)
            if (guard?.feed(pcm, off, len) == true) scope.launch { onCarPathSilent() }
        }
        callEchoMonitor = monitor
        logInfo("[ECHO_MON] start: ${rate}Hz callMic=${callMic.label} guard=${if (guard != null) "on" else "off"}", tag = Logger.Tags.MIC)
    }

    private fun stopEchoMonitor() {
        voiceRouter?.callPcmTap = null
        microphoneManager?.uplinkPcmTap = null
        callEchoMonitor?.stop()
        callEchoMonitor = null
    }

    /** The adapter update's view of the client in use. */
    private fun updateBox(c: OcbmClient): UpdateBox =
        object : UpdateBox {
            override val takesUpdates: Boolean get() = c.supportsUpdate

            override fun info(): String? = c.mgmtGetInfo()

            override fun push(
                path: String,
                bytes: ByteArray,
                progress: (done: Long, total: Long) -> Unit,
            ): Result<Unit> = c.pushFile(path, bytes, progress = progress)

            override fun update(
                sha256: String,
                timeoutMs: Long,
            ): Int? = c.mgmtAction(Ocbm.MGMT_UPDATE, sha256.toByteArray(Charsets.US_ASCII), timeoutMs)

            override fun selfTest(): String? = selfTestOf(c)
        }

    /**
     * The last line of the adapter's start-up self-test of this start; null when it couldn't be read. The verdict the
     * session read at its start, else a read now (a pull during CarPlay can take a while: 2 Nov bench). Blocks.
     */
    private fun selfTestOf(c: OcbmClient): String? =
        oneFileInstall.install.value
            ?.selfTest
            ?.takeIf(OneFileInstall::isVerdict)
            ?: c
                .pullFile(OneFileInstall.SELFTEST_FILE, timeoutMs = SELFTEST_TIMEOUT_MS)
                .getOrNull()
                ?.toString(Charsets.UTF_8)
                ?.let(OneFileInstall::selfTestOf)

    /** Whether the adapter in use has carried a CarPlay session in its trial ([CarPlaySessionRecord]). */
    private fun carriedCarPlay(): Boolean {
        noteCarPlaySession()
        val key = oneFileInstall.install.value?.recordKey ?: return false
        return carPlaySessions.contains(key)
    }

    /** A CarPlay session streams on a trial adapter: remember the adapter ([CarPlaySessionRecord]). */
    private fun noteCarPlaySession() {
        val install = oneFileInstall.install.value ?: return
        val carPlay = projectionMode == Ocbm.PM_WIRED_CP || projectionMode == Ocbm.PM_WIRELESS_CP
        if (state == State.STREAMING && carPlay && install.mode == InstallMode.TRIAL) carPlaySessions.add(install.recordKey)
    }

    /** Why the adapter can't be updated right now, or null when it can: the car parked, and no call. */
    private fun updateBlockedReason(): String? =
        when {
            isDriving -> "The car is moving. Park, then update the adapter."
            !isParked -> "Carlink can't tell yet that the car is parked. Park, then update the adapter."
            voiceRouter?.isCallActive() == true -> "A phone call is active. Update the adapter after the call."
            else -> null
        }

    /** Why the parked call-audio tests can't run right now, or null when they can. */
    fun audioTestBlockedReason(): String? =
        when {
            voiceRouter?.isCallActive() == true -> "a phone call is active"
            isMicrophoneCapturing -> "Siri or a call is using the microphone"
            else -> null
        }

    /** Settings → Call buffer's track multiplier, so the echo test's track matches the call's. */
    val callBufferMultiplier: Int get() = CallAudioStore.get(context).callBuffer.bufferMultiplier

    /**
     * Settings → Call Mic (Carlink2 [225]/[235]): the input a phone call records from. GM's
     * Voice_Uplink bus (the car's processed call mic, what GM's own CarPlay records) when the car
     * lists it, a call's downlink is open and the driver chose "Car call path"; otherwise null, so
     * VOICE_COMMUNICATION and the OS/HAL pick the device and processing. Siri always takes null.
     * One [CALL_AUDIO] line per capture names the choice, so logs from different GM builds compare.
     */
    private fun callMicInput(): android.media.AudioDeviceInfo? {
        val store = CallAudioStore.get(context)
        val pref = store.callMic
        val callActive = voiceRouter?.isCallActive() == true
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
        val key = pref.deviceKey
        val (input, why) =
            when {
                !callActive -> null to "no call yet (Siri, or the call's audio hasn't started)"
                am == null -> null to "no AudioManager"
                systemChoiceThisCall -> null to "this call's input went silent or failed"
                pref.isAutomatic -> automaticInput(am, store)
                key != null -> CallPaths.find(am, key)?.let { it to "your choice" } ?: (null to "your choice isn't listed by the car now")
                else -> null to "system choice"
            }
        logInfo(
            "[CALL_AUDIO] callMic=${pref.label} callActive=$callActive " +
                "input=${input?.let { AudioRouteInfo.device(it) } ?: "OS choice"} ($why) os=${android.os.Build.DISPLAY}",
            tag = Logger.Tags.MIC,
        )
        return input
    }

    /**
     * Set for the rest of a call once its named input can't be used: Automatic's [SilenceGuard] found the car call path
     * silent, or the capture died on it ([onMicCaptureDied]). The call then records from the system's choice.
     */
    @Volatile private var systemChoiceThisCall = false

    /** The box's mic gate is open ([onMicGate]). */
    @Volatile private var micGateOn = false

    /** Restarts of a dead capture since the gate opened ([MicRecovery]). */
    @Volatile private var micRestarts = 0

    /**
     * Automatic: the input the first-launch check chose for this car software ([checkCallPathIfNeeded]).
     * Not checked yet (no mic permission at launch, or a failed check) means try the car call path
     * anyway: the guard catches a silent one within seconds.
     */
    private fun automaticInput(
        am: android.media.AudioManager,
        store: CallAudioStore,
    ): Pair<android.media.AudioDeviceInfo?, String> {
        val auto = store.autoPath?.takeIf { it.osBuild == android.os.Build.FINGERPRINT }
        val key =
            when {
                auto == null -> null
                auto.deviceKey == null -> return null to "Automatic: ${auto.reason}"
                else -> auto.deviceKey
            }
        if (key != null) return CallPaths.find(am, key)?.let { it to "Automatic: ${auto?.reason}" } ?: (null to "Automatic: its input isn't listed now")
        val bus = CallPaths.candidates(am).firstOrNull { it.type == android.media.AudioDeviceInfo.TYPE_BUS }
        return bus to if (bus != null) "Automatic: not checked yet, trying the car call path" else "Automatic: this car lists no call input"
    }

    /**
     * Automatic's guard tripped: the car call path has carried digital silence since the call's mic
     * opened. Move this call to the system's choice and remember it, so later calls start there too
     * (until the car's software changes and the first-launch check runs again).
     */
    private fun onCarPathSilent() {
        if (!isMicrophoneCapturing || systemChoiceThisCall) return
        logWarn("[CALL_AUDIO] Automatic: the car call path is silent — switching this call to the system choice", tag = Logger.Tags.MIC)
        systemChoiceThisCall = true
        CallAudioStore.get(context).setAutoPath(
            AutoCallPath(null, android.os.Build.FINGERPRINT, "the car call path went silent during a call"),
        )
        stopMicrophoneCapture()
        startMicrophoneCapture(micRate, micChannels, micCodec)
    }

    /**
     * The capture died ([MicrophoneCaptureManager.onCaptureError]). One GM build takes the car call path back about a
     * second into every call and won't open it again (AudioFlinger status -38, reported 11 Nov), which used to leave the
     * call's mic off. While the box still wants the mic, [MicRecovery] picks the way back: a named input moves this call
     * to the system's choice, and Automatic remembers it as it does a silent path; the system's choice opens again, once.
     * A report from a capture that was already stopped changes nothing.
     */
    private fun onMicCaptureDied(why: String) {
        logWarn("[MIC] capture died: $why — clearing state", tag = Logger.Tags.AUDIO)
        if (!isMicrophoneCapturing) return
        val diedOn = micInput
        stopMicrophoneCapture()
        when (MicRecovery.after(micGateOn, diedOn != null, micRestarts)) {
            MicRecovery.Action.NOTHING ->
                if (micGateOn) logWarn("[MIC] capture died again — the mic stays off until the box reopens it", tag = Logger.Tags.MIC)
            MicRecovery.Action.SYSTEM_CHOICE -> {
                logWarn(
                    "[CALL_AUDIO] capture died on ${diedOn?.let { AudioRouteInfo.device(it) }} — switching this call to the system choice",
                    tag = Logger.Tags.MIC,
                )
                systemChoiceThisCall = true
                val store = CallAudioStore.get(context)
                if (store.callMic.isAutomatic) {
                    store.setAutoPath(AutoCallPath(null, android.os.Build.FINGERPRINT, "the car call path failed during a call"))
                }
                startMicrophoneCapture(micRate, micChannels, micCodec)
            }
            MicRecovery.Action.RESTART -> {
                micRestarts++
                logWarn("[MIC] restarting the capture", tag = Logger.Tags.MIC)
                startMicrophoneCapture(micRate, micChannels, micCodec)
            }
        }
    }

    /**
     * Automatic's silent first-launch check, re-run when the car's software changes: record about a
     * second from the car call path with nothing playing and keep it if it carries sound
     * ([CallPaths.probeCarCallPath]). Runs off the main thread, never during Siri, a call or an
     * audio test. Called at startup and when microphone permission is granted.
     */
    fun checkCallPathIfNeeded() {
        val store = CallAudioStore.get(context)
        if (store.autoPath?.osBuild == android.os.Build.FINGERPRINT) return
        scope.launch(Dispatchers.IO) {
            if (audioTestBlockedReason() != null || !AudioTestLock.tryLock()) return@launch
            try {
                val probe = CallPaths.probeCarCallPath(context)
                logInfo("[CALL_AUDIO] Automatic checked this car: ${probe.reason} (conclusive=${probe.conclusive})", tag = Logger.Tags.MIC)
                if (probe.conclusive) {
                    store.setAutoPath(AutoCallPath(probe.device?.let { CallPaths.key(it) }, android.os.Build.FINGERPRINT, probe.reason))
                }
            } finally {
                AudioTestLock.unlock()
            }
        }
    }

    /**
     * Map the box-negotiated format onto [MicrophoneCaptureManager]'s capture profile.
     *
     * That manager still keys its format off riddleBox's `decodeType` table. An unmapped rate
     * would silently fall back to 16 kHz mono and reach Siri pitch-shifted with no error
     * anywhere, so an unknown format is called out rather than quietly accepted.
     */
    private fun captureProfileFor(
        rate: Int,
        channels: Int,
    ): Int =
        MicProfile.decodeTypeFor(rate, channels) ?: run {
            logWarn(
                "[MIC] Box negotiated ${rate}Hz ${channels}ch, which has no capture profile — " +
                    "falling back to 16 kHz mono; the uplink will be WRONG",
                tag = Logger.Tags.MIC,
            )
            MicProfile.FALLBACK_DECODE_TYPE
        }

    private fun stopMicrophoneCapture() {
        if (!isMicrophoneCapturing) return
        micSendGeneration.incrementAndGet() // invalidate any queued run before cancelling
        micSendFuture?.cancel(false)
        micSendFuture = null
        stopEchoMonitor()
        micInput = null
        microphoneManager?.stop()
        isMicrophoneCapturing = false
        logInfo("[MIC] Capture stopped", tag = Logger.Tags.MIC)
    }

    private fun sendMicrophoneData(chunkSize: Int) {
        if (!isMicrophoneCapturing) return
        // PCM: S16LE straight out to CH_MIC — the box converts to the big-endian the iPhone wants.
        // Do NOT "symmetry-fix" this against the big-endian DOWNLINK: a swapped uplink reaches
        // Siri as noise with no local symptom.
        microphoneManager?.drainUplink(chunkSize) { client?.sendMicPcm(it) }
    }

    // ==================== Metadata ====================

    /**
     * Per-driver settings ([DriverProfiles]): the iPhone that just identified itself becomes the
     * active driver, and Turn alert, Lane guidance, Directions on cluster and Limit CarPlay while
     * driving switch to its settings.
     * Nothing changes when it is the same iPhone as last time. "Ask iPhone for lanes" was already
     * sent with this connection's subscribe; a change of driver applies it from the next one.
     */
    private fun applyDriverProfile(
        mac: String,
        name: String,
    ) {
        if (!DriverProfiles.onPhone(context, mac, name)) return
        DriverProfiles.reloadActive(context)
        logInfo("[PROFILE] driver settings switched to $mac: directions=${ClusterNavigation.isEnabled(context)}", tag = Logger.Tags.PHONE)
    }

    /**
     * The phone the adapter had is gone (its identity cleared, or no phone on the adapter): its "Last seen" becomes now,
     * not its session's start (bench 11-03: "Last seen 9 minutes ago" a minute after the phone left).
     */
    private fun markPhoneLeft() {
        lastSeenJob?.cancel()
        val mac = adapterPhone.identified ?: return
        val now = System.currentTimeMillis()
        knownStore?.update { snap ->
            val prev = snap.devices[mac] ?: return@update snap
            snap.copy(devices = snap.devices + (mac to prev.copy(lastConnectedMs = now)))
        }
        rebuildDeviceList()
    }

    /**
     * `CT_PHONE_IDENT` — the connected phone's own description of itself.
     *
     * Both fields earn their place: `name` is what the user set in Settings > General > About > Name,
     * and `deviceID` is the BR/EDR MAC, which is what makes this joinable against the bonded MACs in
     * `MGMT_INFO`. Until this existed the device list could only show bare hex, and nothing said
     * which bonded phone was the live one.
     */
    private fun onPhoneIdentity(json: String) {
        if (json.isEmpty()) {
            markPhoneLeft()
            // The adapter cleared it: that phone's session is over, so no phone is Connected until the next one
            // names itself (11-03 bench: the old phone's row read "Connected" through a switch), and none of its
            // track carries over to the next one.
            adapterPhone.identity(null)
            clearCachedMediaMetadata()
            _phoneNews.update { it + 1 }
            return
        }
        val obj =
            runCatching { JSONObject(json) }.getOrNull() ?: run {
                logWarn("[PHONE] CT_PHONE_IDENT is not JSON: $json", tag = Logger.Tags.PHONE)
                return
            }
        val name = obj.optString("name")
        val mac = obj.optString("deviceID").lowercase()
        if (mac.isEmpty()) return
        // Another phone with no session end seen between: none of the last one's track carries over (9 Nov bench).
        if (adapterPhone.identified?.let { it != mac } == true) clearCachedMediaMetadata()
        adapterPhone.identity(mac)
        if (name.isNotEmpty()) phoneNames[mac] = name
        applyDriverProfile(mac, name)

        // Remember it. This is the ONLY source of a device name anywhere in the system — the box's
        // link-key record has no room for one — so without this the list reverts to bare hex after
        // every app restart. Also lifts any forget-suppression: a user who forgets and re-pairs
        // inside the window must not stare at an empty list.
        val now = System.currentTimeMillis()
        synchronized(deviceListLock) { recentlyForgotten.remove(mac) }
        knownStore?.update { snap ->
            val prev = snap.devices[mac]
            snap.copy(
                devices =
                    snap.devices +
                        (
                            mac to
                                KnownDevice(
                                    mac = mac,
                                    name = name.ifEmpty { prev?.name },
                                    model = obj.optString("model").ifEmpty { prev?.model },
                                    osName = obj.optString("osName").ifEmpty { prev?.osName },
                                    osVersion = obj.optString("osVersion").ifEmpty { prev?.osVersion },
                                    firstSeenMs = prev?.firstSeenMs ?: now,
                                    lastConnectedMs = now,
                                )
                        ),
            )
        }
        logInfo(
            "[PHONE] ${com.carlink.av.audioDevice(obj.optString("model"), obj.optString("osVersion"))}",
            tag = Logger.Tags.PHONE,
        )
        // The list may already be on screen with a MAC for a label; rebuild it with the real name.
        rebuildDeviceList()
        keepLastSeen(mac)
        _phoneNews.update { it + 1 }
        pushPhonePolicyIfChanged("phone connected")
    }

    /**
     * The connected phone's "Last seen" moves with the session, once a minute: switching the car off with Carlink
     * running ends the process with no word from the adapter that the phone left, which left it at the
     * session's start (bench 11-03).
     */
    private fun keepLastSeen(mac: String) {
        lastSeenJob?.cancel()
        lastSeenJob =
            scope.launch {
                while (isActive) {
                    delay(LAST_SEEN_TICK_MS)
                    if (adapterPhone.identified != mac) break
                    val now = System.currentTimeMillis()
                    knownStore?.update { snap ->
                        val prev = snap.devices[mac] ?: return@update snap
                        snap.copy(devices = snap.devices + (mac to prev.copy(lastConnectedMs = now)))
                    }
                }
            }
    }

    /**
     * Rebuild the merged view from history + the box's bond list, and publish it.
     *
     * The single place the list is produced, so every input change funnels through the same rules.
     * It goes through [mutateDeviceList] specifically so the recently-forgotten filter applies to
     * PERSISTED entries too — merging outside that lock would let the box's stale snapshot, which
     * still lists a device for ~4-5 s while it restarts wireless, resurrect a just-forgotten phone
     * into permanent storage. That is strictly worse than the transient resurrection the filter was
     * originally written for.
     */
    private fun rebuildDeviceList() {
        val snap = knownStore?.snapshot ?: KnownDeviceSnapshot()
        val merged =
            synchronized(deviceListLock) {
                mergeDeviceList(
                    known = snap.devices,
                    bondedMacs = bondedMacs,
                    suppressed = recentlyForgotten.keys.toSet(),
                    order = snap.order,
                    formatLastSeen = ::formatLastSeen,
                )
            }
        if (merged == _pairedDevices) return
        mutateDeviceList { merged }
        callback?.onDeviceListChanged(_pairedDevices)
        notifyDeviceListeners()
    }

    /** Human-readable "last seen" for a wall-clock timestamp, in the head unit's locale. */
    private fun formatLastSeen(ms: Long): String =
        android.text.format.DateUtils
            .getRelativeTimeSpanString(ms, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS)
            .toString()

    // ---- Drive logging ---------------------------------------------------------------------------

    /**
     * Settings → Record drive logs. Starts/stops the [DriveLog] file and, on a live link, arms or
     * disarms the box's CH_LOG stream so box lines land in the same file as the app's.
     */
    fun setDriveLogging(on: Boolean) {
        logWarn("[UI_ACTION] Drive logging -> ${if (on) "on" else "off"}", tag = Logger.Tags.ADAPTR)
        DriveLogging.setEnabled(context, on)
        val c = client ?: return
        if (on || LaneActivity.askedThisConnection.value) {
            armBoxLogStream(c)
        } else {
            c.setBoxLogStream(false)
            c.onBoxLog = null
        }
    }

    /**
     * After SUBSCRIBE (the box resets the stream to off per session): stream box lines into the drive
     * log, and watch them for a refused lane request while one is out.
     */
    private fun armBoxLogStream(c: OcbmClient) {
        if (!DriveLog.recording && !LaneActivity.askedThisConnection.value) return
        c.onBoxLog = { entries ->
            if (DriveLog.recording) DriveLog.boxEntries(entries)
            watchLaneRefusal(entries)
            // ledger: the adapter's [startup] and [timeline] lines, when the stream is on anyway (never armed for it)
            connectTimer.adapterLines(entries, SystemClock.elapsedRealtime())
        }
        c.setBoxLogStream(true)
    }

    /**
     * The iPhone rejects an identification it does not accept (`RX 0x1D03 IdentificationRejected`
     * in the box log), which costs the whole CarPlay session. When the rejected one asked for lanes,
     * stop asking and reset the connection so the box gets the proven set again; otherwise every
     * retry would carry the same request. Backfilled lines are an earlier session's and are skipped.
     */
    private fun watchLaneRefusal(entries: List<BoxLogEntry>) {
        if (!LaneActivity.askedThisConnection.value) return
        val refusal = entries.firstOrNull { it.flags and Ocbm.LOG_F_BACKFILL == 0 && "IdentificationRejected" in it.text } ?: return
        LaneActivity.noteAsked(false)
        LaneGuidanceStore.get(context).markRefused(System.currentTimeMillis())
        logWarn(
            "[LANES] the iPhone refused the identification that asked for lanes (${refusal.text.take(LANE_REFUSAL_LOG_CHARS)}); " +
                "turned 'Ask iPhone for lanes' off, resetting the connection",
            tag = Logger.Tags.NAVI,
        )
        scope.launch { cleanSlateReset(retryPhone = false) }
    }
    // ---- Pairing window (security plan 2026-10-21 §3: MGMT_PAIR_WINDOW, CAP_PAIR_WINDOW) ----------

    /** The box lets new phones pair only inside a window the app opens; without it, today's open pairing. */
    val pairWindowSupported: Boolean get() = client?.supportsPairWindow == true

    /** The box reports the window open (CT_BOX_HEALTH BH_PAIR_WINDOW). */
    val pairWindowOpen: Boolean get() = boxHealth and Ocbm.BH_PAIR_WINDOW != 0

    /**
     * Open the pairing window for [seconds] (the box clamps to 1..300), or close it with 0: Settings' "Add
     * phone". The connecting screen's "Pair iPhone" makes the same call ([PhoneSetup.window]).
     */
    fun setPairWindow(seconds: Int) {
        resetRetry.cancel()
        scope.launch(Dispatchers.IO) { phoneSetup.window(seconds) }
    }

    // ---- Phone priority (enigy/ocbm phone-priority: MGMT_SET_POLICY / MGMT_CONNECT_DEVICE) -------

    /** True when the box advertises CAP_PHONE_POLICY; without it the priority controls stay hidden. */
    val phonePolicySupported: Boolean get() = client?.supportsPhonePolicy == true

    /**
     * Move a phone one place up ([delta] = -1) or down (+1) in the reconnect order. The whole list on
     * screen becomes the explicit order, so what the user sees is exactly what the box is told.
     */
    fun movePhone(
        btMac: String,
        delta: Int,
    ) {
        val order = _pairedDevices.map { it.btMac.lowercase() }.toMutableList()
        val i = order.indexOf(btMac.lowercase())
        val j = i + delta
        if (i < 0 || j !in order.indices) return
        order[i] = order[j].also { order[j] = order[i] }
        setPhoneOrder(order)
    }

    /** The whole reconnect order, as the Phones page shows it and the box is told ([movePhone]; the bench's order hook). */
    fun setPhoneOrder(order: List<String>) {
        if (order.isEmpty()) return
        logInfo("[DEVICE_MGMT] Priority -> ${order.joinToString()}", tag = Logger.Tags.ADAPTR)
        knownStore?.update { it.copy(priority = order, preferredMac = order.first()) }
        rebuildDeviceList()
        pushPhonePolicy("reorder")
    }

    /** True when the box advertises CAP_PHONE_SWITCH: Connect may end another phone's wireless session. */
    val phoneSwitchSupported: Boolean get() = client?.supportsPhoneSwitch == true

    /**
     * Ask the box to call this bonded phone now. A plain connect never interrupts a phone that is projecting;
     * [switching] (another phone projects over Wi-Fi) asks a box with CAP_PHONE_SWITCH to end that session and hold
     * the adapter 45 s for this phone (owner, 11-01: a second iPhone connected and the owner's couldn't get in).
     */
    fun connectPhone(
        btMac: String,
        switching: Boolean = false,
    ) {
        resetRetry.cancel()
        if (!phonePolicySupported) return
        val verb = if (switching && phoneSwitchSupported) Ocbm.MGMT_SWITCH_DEVICE else Ocbm.MGMT_CONNECT_DEVICE
        val what = if (verb == Ocbm.MGMT_SWITCH_DEVICE) "SWITCH_DEVICE" else "CONNECT_DEVICE"
        if (!connectTracker.start(btMac)) {
            logInfo("[DEVICE_MGMT] $what($btMac) not sent: an earlier Connect is still working", tag = Logger.Tags.ADAPTR)
            return
        }
        if (phoneSetup.noPhonePaired) {
            logInfo("[DEVICE_MGMT] $what($btMac) not sent: the adapter has no phone paired", tag = Logger.Tags.ADAPTR)
            connectTracker.refused(btMac)
            return
        }
        val target = client
        scope.launch(Dispatchers.IO) {
            val status = target?.takeIf { it === client }?.mgmtAction(verb, btMac.uppercase().toByteArray(Charsets.US_ASCII))
            logInfo("[DEVICE_MGMT] $what($btMac) status=$status", tag = Logger.Tags.ADAPTR)
            if (status != 0) connectTracker.refused(btMac)
        }
    }

    /**
     * Send the order on screen to the box, with auto-connect on ([phonePolicyJson]). The app is the
     * durable copy, so this also runs at every session start; the box writes flash only when the policy changed.
     */
    private fun pushPhonePolicy(reason: String) {
        if (!phonePolicySupported) return
        val body = phonePolicyJson(_pairedDevices.map { it.btMac })
        scope.launch(Dispatchers.IO) {
            val status = client?.mgmtAction(Ocbm.MGMT_SET_POLICY, body.toByteArray(Charsets.UTF_8))
            if (status == 0) policySent = body
            logInfo("[DEVICE_MGMT] SET_POLICY ($reason) $body status=$status", tag = Logger.Tags.ADAPTR)
        }
    }

    /** The policy the box last took this session; null until the session's own sync landed. */
    @Volatile private var policySent: String? = null

    /**
     * Send the order again when it changed since the box took it. A phone that connects moves up the list
     * (most recent first, under any order the user set), and the box keeps the order it was given: on the
     * 2026-11-02 bench a link stall restarted Bluetooth after a switch, and the adapter called the phone
     * that came before the switch, whose place the box still had.
     */
    private fun pushPhonePolicyIfChanged(reason: String) {
        if (!phonePolicySupported) return
        // Before the session's sync lands, that sync sends the order as it is when it does.
        val sent = policySent ?: return
        if (phonePolicyJson(_pairedDevices.map { it.btMac }) != sent) pushPhonePolicy(reason)
    }

    /**
     * Re-assert the policy once the session is up. btd only listens once the box has brought its
     * radios up after SUBSCRIBE, so try every [POLICY_SYNC_RETRY_MS] until it answers: btd calls a phone
     * as soon as it is up, from the order it last took (bench 2026-11-02: the tries 5, 15 and 45 s in
     * found it not yet listening, and it called the wrong phone). Every try is idempotent on the box.
     */
    private fun syncPhonePolicyAfterSubscribe() {
        val c = client ?: return
        policySent = null
        scope.launch {
            delay(POLICY_SYNC_FIRST_MS)
            var status: Int? = null
            for (attempt in 1..POLICY_SYNC_TRIES) {
                if (client !== c || !phonePolicySupported) return@launch
                val body = phonePolicyJson(_pairedDevices.map { it.btMac })
                status = withContext(Dispatchers.IO) { c.mgmtAction(Ocbm.MGMT_SET_POLICY, body.toByteArray(Charsets.UTF_8)) }
                if (status == 0) {
                    policySent = body
                    logInfo("[DEVICE_MGMT] SET_POLICY (session, try $attempt) $body status=0", tag = Logger.Tags.ADAPTR)
                    return@launch
                }
                if (attempt == 1) {
                    logInfo("[DEVICE_MGMT] SET_POLICY (session) $body status=$status; trying again every ${POLICY_SYNC_RETRY_MS}ms", tag = Logger.Tags.ADAPTR)
                }
                delay(POLICY_SYNC_RETRY_MS)
            }
            // No try came back 0: btd never answered this session.
            logInfo("[DEVICE_MGMT] SET_POLICY (session) not taken after $POLICY_SYNC_TRIES tries, status=$status", tag = Logger.Tags.ADAPTR)
            phoneSetup.onPolicyFailed(status)
        }
    }

    /**
     * Carlink: route guidance (0x5201 summary, with the live maneuver index) and maneuver (0x5202,
     * one per route step) records. The summary also claims/releases NAVIGATION app focus (the 3P way
     * to tell AAOS the phone is now the navigator); both feed the cluster/HUD trip.
     */
    private fun onNavigationJson(obj: JSONObject) {
        when (obj.optString("kind")) {
            "routeGuidance" -> {
                if (obj.has("routeGuidanceState")) {
                    val active = obj.optInt("routeGuidanceState") != 0
                    scope.launch { appFocusClaimer?.setNavigating(active) }
                }
                OcbmNavigationFeed.onRouteGuidance(obj)
                if (obj.optInt("routeGuidanceState", -1) != 0) {
                    scope.launch(Dispatchers.IO) {
                        val enabled = VehicleStore.get(context).carGps.value
                        OcbmNavigationFeed.updateRegion(hudRegion.sample(enabled))
                    }
                }
            }
            "maneuver" -> OcbmNavigationFeed.onManeuver(obj)
            "laneGuidance" -> OcbmNavigationFeed.onLaneGuidance(obj)
        }
    }

    /** One META_JSON record, by its `kind`. On the OCBM read thread: hands off to the main thread. */
    private fun onMetadataJson(obj: JSONObject) {
        when (obj.optString("kind")) {
            "nowPlaying" -> scope.launch { processNowPlaying(obj) }
            "callState" -> CallState.fromJson(obj)?.let { cs -> scope.launch { onCallState(cs) } }
            // 0 = no route. Claiming NAVIGATION app focus is the 3P way to tell AAOS the
            // phone is now the navigator; a native maps app mid-route is told it lost it.
            // Carlink: both records also drive the cluster/HUD trip (OcbmNavigationFeed).
            "routeGuidance", "maneuver", "laneGuidance" -> onNavigationJson(obj)
            // Settings › Vehicle: the phone asks for the truck's GPS, or its status, and is done with them.
            "location" -> scope.launch { (carGps ?: CarGpsFeed(context) { s -> client?.sendLocation(s) ?: false }.also { carGps = it }).onRecord(obj) }
            "vehicleStatus" -> {
                logInfo("[VEHICLE] the iPhone asks for the truck's status: $obj", tag = Logger.Tags.ADAPTR)
                vehicleStatusFeed.onRecord(obj)
            }
            // Route A: a message on one of the phone's shared DataStreams (OCBM receiver::playback).
            "dataStream" -> videoPlayback.onRecord(obj)
            else -> Unit
        }
    }

    private fun onMetadata(
        marker: Int,
        payload: ByteArray,
    ) {
        when (marker) {
            Ocbm.META_JSON -> {
                val obj = runCatching { JSONObject(String(payload, Charsets.UTF_8)) }.getOrNull() ?: return
                onMetadataJson(obj)
            }
            Ocbm.META_ARTWORK -> {
                if (payload.size < 2) return
                val id = payload[0].toInt() and 0xFF
                val jpeg = payload.copyOfRange(1, payload.size)
                synchronized(artworkById) { artworkById[id] = jpeg }
                // Art can arrive before OR after the track that references it, so attach on
                // whichever side lands second.
                if (pendingArtworkId == id) scope.launch { attachArtwork(id) }
            }
            Ocbm.META_CMD -> onCommandPlist(payload)
            else -> Unit // META_CORNERMASK is not consumed by the media surface
        }
    }

    /**
     * An inbound iPhone `POST /command`, forwarded verbatim as a binary plist.
     *
     * The one we act on is `requestUI` — Apple's own words for it are "the function to call when the
     * controller requests accessory UI" (`AirPlayReceiverSession.h:189`). That is what the user taps
     * when they pick our OEM icon on the CarPlay home screen to get back to this app, so it is the
     * return path for the icon advertised in `oemIconConfig`.
     *
     * Runs on the OCBM read thread, so it parses and hands off — [BinaryPlist] returns null rather
     * than throwing on anything malformed, because an exception here would take the dispatch loop
     * down with it. Unrecognised verbs are logged once each: the box forwards every command iOS
     * sends, and a silent drop is how the previous one of these went unnoticed.
     */
    private fun onCommandPlist(payload: ByteArray) {
        val d = BinaryPlist.parseDict(payload)
        if (d == null) {
            logWarn("[META] META_CMD payload is not a readable plist (${payload.size} B)", tag = Logger.Tags.ADAPTR)
            return
        }
        when (val type = d["type"] as? String) {
            "requestUI" -> {
                val url = (d["params"] as? Map<*, *>)?.get("url") as? String
                // Route A: iOS asks for the car's video screen, not the app's own UI.
                if (url == VIDEO_PLAYBACK_URL) {
                    videoPlayback.showRequested()
                    return
                }
                logInfo("[META] requestUI${url?.let { " ($it)" } ?: ""} — bringing the app forward", tag = Logger.Tags.ADAPTR)
                scope.launch { callback?.onHostUIPressed() }
            }
            "setProxyParameters" -> onPhoneProxy(d["params"] as? Map<*, *>)
            // The phone's video DataStream rides POST /command as {params: {data}} with no type, about once a second
            // while a video is pending (the Mac, 10 Nov), so this is logged once, like an unhandled verb.
            null -> if (unhandledCommands.add("")) logInfo("[META] a command with no 'type' (not handled)", tag = Logger.Tags.ADAPTR)
            else -> if (unhandledCommands.add(type)) logInfo("[META] command '$type' (not handled)", tag = Logger.Tags.ADAPTR)
        }
    }

    private fun attachArtwork(id: Int) {
        if (pendingArtworkId != id || trackSequence.waiting) return
        val jpeg = synchronized(artworkById) { artworkById[id] } ?: return
        lastAlbumCover = jpeg
        publishMetadata()
    }

    /**
     * Each change in the phone's own play status, to the drive log (added in v35), so each
     * steering-wheel press can be matched to what the phone, and so the session, said at that moment.
     */
    private fun logPlayStatusChange(status: Int?) {
        if (status == null || status == lastPlayStatus) return
        val name =
            when (status) {
                0 -> "stop"
                1 -> "play"
                2 -> "pause"
                3 -> "seek forward"
                4 -> "seek back"
                else -> "unknown"
            }
        logInfo("[MEDIA] phone playbackStatus ${lastPlayStatus ?: "-"} -> $status ($name)", tag = Logger.Tags.MEDIA_SESSION)
        lastPlayStatus = status
        mediaPlayer?.recovery?.phoneStatus(status)
    }

    private fun acceptTrackDelta(record: JSONObject) {
        val now = SystemClock.elapsedRealtime()
        val wasWaiting = trackSequence.waiting
        val ready = trackSequence.accept(record, lastMediaSongName, lastDuration, now)
        // A Previous press can restart the same title. Follow confirmed position
        // immediately even when the HUD is holding back partial track metadata.
        if (ready == null && !record.isNull("elapsedMs")) {
            lastPosition = record.optLong("elapsedMs")
            lastPositionAtMs = now
        }
        if (ready != null) {
            titleDeadline?.cancel()
            applyTrack(ready)
        } else if (!wasWaiting) {
            logInfo("[HUD] holding partial track data for up to ${TrackChangeHold.TITLE_WAIT_MS} ms", tag = Logger.Tags.MEDIA_SESSION)
            titleDeadline =
                scope.launch {
                    delay(TrackChangeHold.TITLE_WAIT_MS)
                    val latest = trackSequence.flush()
                    if (latest == null) {
                        logInfo("[HUD] title deadline reached; previous title suppressed", tag = Logger.Tags.MEDIA_SESSION)
                        return@launch
                    }
                    logInfo("[HUD] title deadline reached", tag = Logger.Tags.MEDIA_SESSION)
                    skipAtMs = null
                    applyTrack(latest)
                    pushPlaybackState()
                }
        }
    }

    /**
     * The session's PLAYING bit, which AAOS uses to pick its primary media source — the session the
     * steering-wheel keys and the HUD title follow. It is the phone's own play status ([PlayStatus]:
     * play, pause and stop count; a seek leaves it), nothing else: every PAUSED↔PLAYING flip is a
     * transition the car acts on, and counting audible audio as playing (1.01) added flips of its own.
     */
    private fun pushPlaybackState() {
        mediaSessionManager?.updatePlaybackState(playing = lastIsPlaying, position = lastPosition)
        nowPlayingState.value = NowPlayingState(nowPlayingInfo(), lastIsPlaying, lastPosition, lastPositionAtMs, mediaPlayer?.recovery?.targetMs ?: 0)
    }

    /** The cached track to the media session and the pane's media card together. Main thread. */
    private fun publishMetadata() {
        val info = nowPlayingInfo()
        mediaSessionManager?.updateMetadata(info)
        nowPlayingState.value = nowPlayingState.value.copy(info = info)
    }

    /** The cached track as one value for the session. Main thread (all `lastMedia*` writers are). */
    private fun nowPlayingInfo(): NowPlayingInfo =
        NowPlayingInfo(
            title = lastMediaSongName,
            artist = lastMediaArtistName,
            album = lastMediaAlbumName,
            appName = lastMediaAppName,
            genre = lastMediaGenre,
            composer = lastMediaComposer,
            trackNumber = lastTrackNumber,
            trackCount = lastTrackCount,
            durationMs = lastDuration,
            albumArt = lastAlbumCover,
        )

    /**
     * Consume one `nowPlaying` record.
     *
     * iAP2 NowPlaying is a DELTA stream: an elapsed-only frame must not blank the title, and the
     * full attribute set is pushed on track change. That is the same shape the riddleBox path had
     * to handle, so the merge and change-detection logic below is carried over intact — only the
     * field names changed.
     */
    private fun processNowPlaying(obj: JSONObject) {
        logFrameWords(obj)
        // playbackStatus: 0 stop, 1 play, 2 pause, 3/4 seek. 0 is the clear-snapshot signal. A seek is
        // not a pause ([PlayStatus]): treating it as one had the session reporting PAUSED for 17-24 s of
        // audible music after each track change (10-23), and AAOS routes the steering-wheel keys to
        // whichever session is PLAYING, so presses in those windows went to the radio.
        val playStatus = if (obj.has("playbackStatus")) obj.optInt("playbackStatus") else null
        val isPlaying = PlayStatus.playing(playStatus, lastIsPlaying)
        logPlayStatusChange(playStatus)
        val pressedPlay = connectPlayFor(playStatus)

        lastIsPlaying = isPlaying || pressedPlay
        acceptTrackDelta(obj)
        pushPlaybackState()
        markStreamingIfFirstMedia()
    }

    private fun applyTrack(obj: JSONObject) {
        val now = SystemClock.elapsedRealtime()
        val newSongName = obj.optString("title").takeIf { it.isNotEmpty() }
        val previousDuration = lastDuration
        val titleChanged = newSongName != null && newSongName != lastMediaSongName
        if (titleChanged) {
            clearTrackForNewTitle()
            if (TrackChangeHold.lengthLedTitle(lastLengthAtMs, now)) lastDuration = previousDuration
            skipAtMs?.let { logInfo("[HUD] new title after skip elapsedMs=${now - it}", tag = Logger.Tags.MEDIA_SESSION) }
            skipAtMs = null
        }
        newSongName?.let { lastMediaSongName = it }
        val textChanged = mergeTextFields(obj) or mergeTrackFields(obj)
        val albumCover = mergeArtwork(obj)
        if (obj.has("durationMs")) {
            lastDuration = obj.optLong("durationMs")
            if (lastDuration > 0) lastLengthAtMs = now
        }
        if (obj.has("elapsedMs")) {
            lastPosition = obj.optLong("elapsedMs")
            lastPositionAtMs = now
        }
        publishIfChanged(titleChanged || textChanged || albumCover != null, lastDuration, previousDuration)
    }

    /**
     * Publish the track when something in it changed. Broad on purpose, so incremental artist / album /
     * app-name / duration-only updates are not suppressed; position-only ticks still short-circuit
     * because none of these change.
     */
    private fun publishIfChanged(
        wordsOrArtChanged: Boolean,
        duration: Long,
        previousDuration: Long,
    ) {
        if (!wordsOrArtChanged && (duration <= 0 || duration == previousDuration)) return
        publishMetadata()
        CarlinkMediaBrowserService.updateNowPlaying(lastMediaSongName, lastMediaArtistName)
    }

    /**
     * A new title: the previous song's art, length and position go. Its words stay ([TrackWords]): the phone
     * sends only the ones that changed, the new album just before the title.
     */
    private fun clearTrackForNewTitle() {
        pendingArtworkId = null
        lastAlbumCover = null
        lastDuration = 0L
        lastPosition = 0L
        lastPositionAtMs = 0L
    }

    /**
     * The words of a now-playing frame as the iPhone sent them, so a wrong or missing artist on the pane can be
     * traced to the frames (owner, 10-29). Position ticks carry none of these and log nothing.
     */
    private fun logFrameWords(obj: JSONObject) {
        if (!obj.has("title") && !obj.has("artist") && !obj.has("album")) return
        logInfo(
            "[MEDIA] frame: title=${obj.optString("title", "-")} artist=${obj.optString("artist", "-")} album=${obj.optString("album", "-")}",
            tag = Logger.Tags.MEDIA_SESSION,
        )
    }

    /**
     * First real media is the STREAMING edge.
     *
     * riddleBox used the first video DATA frame; the seam's first decoded frame would be
     * equivalent, but metadata is the signal that actually means "there is something to show".
     * Stamping [lastStreamingStartMs] here is also what makes Pattern C measurable — it is the
     * start of the window a short-lived session is measured against.
     */
    private fun markStreamingIfFirstMedia() {
        if (streamingStamp.onMedia(state) == State.STREAMING) markStreaming()
    }

    /** STREAMING: at this phone's first media once keyed, or at its key when the media came first ([StreamingStamp]). */
    private fun markStreaming() {
        lastStreamingStartMs = SystemClock.elapsedRealtime()
        reconnectReport.finish(lastStreamingStartMs, "streaming")?.let { logInfo(it) }
        connectTimer.streaming(lastStreamingStartMs) // ledger
        // At STREAMING, about 1 s after the picture; not for a wake with no phone for minutes, which times nothing.
        starts.streaming(lastStreamingStartMs)?.let { logInfo(it, tag = Logger.Tags.USB) }
        setState(State.STREAMING)
        noteCarPlaySession()
    }

    /**
     * Merge artist / album / appName from a delta record into the cache ([TrackWords]).
     *
     * Returns whether any of them actually CHANGED: iAP2 sends these incrementally, so an artist-only
     * frame must still trigger a publish even though the title did not move.
     */
    private fun mergeTextFields(obj: JSONObject): Boolean {
        val artist = TrackWords.after(obj, "artist", lastMediaArtistName)
        val album = TrackWords.after(obj, "album", lastMediaAlbumName)
        var changed = artist != lastMediaArtistName || album != lastMediaAlbumName
        lastMediaArtistName = artist
        lastMediaAlbumName = album
        obj.optString("appName").takeIf { it.isNotEmpty() }?.let {
            if (it != lastMediaAppName) changed = true
            lastMediaAppName = it
        }
        return changed
    }

    /** Genre / composer / track position — the rest of what the macOS host renders. Delta-merged like the text. */
    private fun mergeTrackFields(obj: JSONObject): Boolean {
        val genre = TrackWords.after(obj, "genre", lastMediaGenre)
        val composer = TrackWords.after(obj, "composer", lastMediaComposer)
        var changed = genre != lastMediaGenre || composer != lastMediaComposer
        lastMediaGenre = genre
        lastMediaComposer = composer
        if (obj.has("trackNumber")) {
            val n = obj.optInt("trackNumber")
            if (n != lastTrackNumber) changed = true
            lastTrackNumber = n
        }
        if (obj.has("trackCount")) {
            val n = obj.optInt("trackCount")
            if (n != lastTrackCount) changed = true
            lastTrackCount = n
        }
        return changed
    }

    /**
     * Note the track's artwork id and return the bytes if they have already arrived.
     *
     * Match on the LOW BYTE: the wire id in `META_ARTWORK` is one byte while `nowPlaying`'s
     * `artworkId` is the full iAP2 integer, so a full-int comparison silently drops every artwork
     * with an id >= 256.
     */
    private fun mergeArtwork(obj: JSONObject): ByteArray? {
        if (!obj.has("artworkId")) return null
        val id = obj.optInt("artworkId") and 0xFF
        pendingArtworkId = id
        val bytes = synchronized(artworkById) { artworkById[id] } ?: return null
        lastAlbumCover = bytes
        return bytes
    }

    // ==================== Private Methods ====================

    private val performanceLock = Any()
    private var measuredLanes: OcbmAvLanes? = null

    private fun startCurrentPerformance() {
        val link = client ?: return
        startPerformance(link, link.lanes ?: return)
    }

    private fun startPerformance(
        link: OcbmClient,
        lanes: OcbmAvLanes,
    ): Unit =
        synchronized(performanceLock) {
            if (released || link !== client || state != State.STREAMING) return
            if (measuredLanes === lanes || link.lanes !== lanes) return
            endPerformance()
            val requested = "requested=${config.width}x${config.height} requestedFps=$projectionFps"
            var codec = "unknown"
            var output = DecoderOutput()
            var decoder = "unknown"
            // The audio track can retire before the final report. Keep only this stream's last counters.
            var buffer = "musicBuffer=unknown targetMs=unknown appliedMs=unknown refills=unknown"
            val session =
                StreamPerformance(link.routeLabel, format = {
                    videoEpoch?.renderer?.let { renderer ->
                        renderer.videoCodec?.let { codec = it.label }
                        output = renderer.output ?: DecoderOutput()
                        decoder = renderer.decoderName ?: "unknown"
                    }
                    val details = output.report(config.width, config.height, decoder)
                    mediaPlayer?.recovery?.let { buffer = it.report }
                    val phone = adapterPhone.identified?.let { knownStore?.snapshot?.devices?.get(it) }
                    val device = com.carlink.av.audioDevice(phone?.model, phone?.osVersion)
                    "$requested ${projection?.report.orEmpty()} codec=$codec $details $buffer $device"
                })
            session.playbackContext = ::playbackContext
            measuredLanes = lanes
            lanes.performance = session
            session.trace.inherit(lanes.earlyAudio)
        }

    private fun playbackContext(): String =
        when {
            phoneCallActive -> "call"
            !appVisible -> "background"
            !lastIsPlaying -> "paused"
            else -> "playing"
        }

    private fun endPerformance(): Unit =
        synchronized(performanceLock) {
            val lanes = measuredLanes ?: return
            measuredLanes = null
            val session = lanes.performance
            lanes.earlyAudio = com.carlink.av.AudioStart()
            lanes.performance = null
            session?.finish()
        }

    private fun setState(newState: State) {
        // HAZARD: the callback dispatch and updateMediaSessionState fire OUTSIDE the CAS, so two
        // concurrent setState calls could dispatch in unspecified order even though each
        // getAndSet is atomic. Safe today because callers are the OCBM read thread and main at
        // non-overlapping phases — but that is a property of the callers, not of the
        // AtomicReference. A third caller on another thread needs a lock around the whole body.
        val oldState = currentState.getAndSet(newState)
        if (oldState != newState) {
            if (newState == State.STREAMING) {
                startCurrentPerformance()
            } else if (oldState == State.STREAMING) {
                endPerformance()
            }
            callback?.onStateChanged(newState)
            if (Looper.myLooper() == Looper.getMainLooper()) {
                updateMediaSessionState(newState)
            } else {
                // Binder work (FGS start/stop, wake-lock acquire) must not run on the OCBM read
                // thread. Main executes posts in order, so transitions keep their sequence.
                scope.launch { updateMediaSessionState(newState) }
            }
        }
    }

    @Volatile private var lastStatusText = ""

    /** Bring a newly attached [Callback] up to date: the state, the status line, a pairing code awaiting an answer. */
    private fun replayTo(cb: Callback) {
        cb.onStateChanged(state)
        lastStatusText.takeIf { it.isNotEmpty() }?.let(cb::onStatusTextChanged)
        pairingCode?.let(cb::onPairingCodeChanged)
    }

    private fun setStatusText(text: String) {
        // Timestamped in the trail so a drive log shows how long each connecting step really lasts.
        if (text != lastStatusText) logInfo("[STATUS] $text", tag = Logger.Tags.ADAPTR)
        lastStatusText = text
        callback?.onStatusTextChanged(text)
        // Mirror status to the MediaSession placeholder so cluster, cardview and CarMediaApp all
        // show the same state the app UI shows. Gated on != STREAMING: once real track metadata
        // is flowing, status text would clobber the live title/artist.
        if (state != State.STREAMING) {
            mediaSessionManager?.updatePlaceholderArtist(text)
        }
    }

    /**
     * Wire the projection state machine to the MediaSession active-flag.
     *
     * The session is INACTIVE by default and ACTIVE only once a phone is actually keyed. This
     * keeps Carlink out of AAOS's playback-primary slot when nothing is projecting.
     *
     * KNOWN OS DEFICIENCY — a stale homescreen Media card after force-stop is an AAOS platform
     * bug reproduced identically on first-party apps: CarLauncher caches the pre-force-stop
     * MediaController and never rebinds to the new session token. This wiring is kept because it
     * is semantically correct, not because it resolves that.
     */
    private fun updateMediaSessionState(state: State) {
        when (state) {
            State.CONNECTING -> {
                // Activate NOW with a "preparing to play" arbitration signal, at USB-attach time.
                // Without it the session stays idle through CONNECTING and only goes BUFFERING
                // later — by which time an already-PLAYING source (e.g. FM) is undisplaceable,
                // because CarMediaService only lets a newly-PLAYING source displace a
                // non-PLAYING one.
                mediaSessionManager?.setProjectionActive(connectingPhase = true)
                CarlinkMediaBrowserService.startConnectionForeground(context)
                acquireWakeLock()
            }

            State.DISCONNECTED -> {
                connectPlay.disarm()
                connectPlayJob?.cancel()
                MediaSessionManager.wheelDriveEnded() // [SWC] the wheel-press counts since the adapter connected
                mediaSessionManager?.setInactive()
                CarlinkMediaBrowserService.clearNowPlaying()
                // Keep the FGS through an active reconnect backoff. This branch runs POSTED to
                // main, and scheduleReconnect has usually already issued its own start by the
                // time it executes — stopping here would land AFTER that start and poison the
                // queued intent, leaving no LMK protection for the whole backoff window.
                if (reconnectJob?.isActive != true) {
                    CarlinkMediaBrowserService.stopConnectionForeground(context)
                }
                releaseWakeLock()
            }

            State.DEVICE_CONNECTED -> {
                // A session: the phone's first play status decides whether Play is pressed for it.
                connectPlay.arm()
                // Re-publish with phase-specific text now that the handshake is behind us and we
                // are only waiting for the first media.
                mediaSessionManager?.setProjectionActive(connectingPhase = false)
                CarlinkMediaBrowserService.startConnectionForeground(context)
            }

            State.STREAMING -> {
                CarlinkMediaBrowserService.startConnectionForeground(context)
                acquireWakeLock()
                // Session is already ACTIVE from DEVICE_CONNECTED; metadata drives the rest.
                // [SWC] The start-of-run line, at each STREAMING so each drive log has it: by now a drive log, when on,
                // records. Binder calls, so on IO.
                scope.launch(Dispatchers.IO) { CarMediaServices.log(context) }
            }
        }
    }

    /**
     * Acquire (or refresh) a partial wake lock so USB transfers and heartbeats continue when the
     * app is backgrounded.
     *
     * The lock is non-reference-counted, so a repeat acquire simply restarts the safety timeout
     * and one release fully releases it. The periodic refresh exists because a session longer
     * than the timeout silently lost the lock mid-drive with no re-acquisition path.
     */
    @Synchronized
    private fun acquireWakeLock() {
        val wasHeld = wakeLock.isHeld
        wakeLock.acquire(WAKE_LOCK_TIMEOUT_MS)
        if (!wasHeld) {
            logInfo("[WAKE_LOCK] Acquired partial wake lock", tag = Logger.Tags.USB)
        } else {
            logDebug("[WAKE_LOCK] Refreshed wake lock timeout", tag = Logger.Tags.USB)
        }
        wakeLockRefreshJob?.cancel()
        wakeLockRefreshJob =
            scope.launch {
                while (isActive) {
                    delay(WAKE_LOCK_REFRESH_INTERVAL_MS)
                    if (wakeLock.isHeld) {
                        wakeLock.acquire(WAKE_LOCK_TIMEOUT_MS)
                        logDebug("[WAKE_LOCK] Periodic refresh", tag = Logger.Tags.USB)
                    }
                }
            }
    }

    /**
     * Release the wake lock and stop the periodic refresh. Synchronized with [acquireWakeLock]:
     * both run from setState on either the read thread or main, and an interleaved cancel/launch
     * pair could orphan a refresh job.
     */
    @Synchronized
    private fun releaseWakeLock() {
        wakeLockRefreshJob?.cancel()
        wakeLockRefreshJob = null
        if (wakeLock.isHeld) {
            wakeLock.release()
            logInfo("[WAKE_LOCK] Released wake lock", tag = Logger.Tags.USB)
        }
    }

    /**
     * Error handler for session failures.
     *
     * Callable from the OCBM read thread, the detach broadcast (main), and client-owned threads —
     * a physical unplug fires it from two at once. The public entry posts under [lifecycleMutex]
     * so executions serialize and the blocking teardown runs on IO.
     */
    private fun handleError(
        error: String,
        // Capture session identity AT POST TIME: the queued impl may run after a new session has
        // come up (fast unplug/replug where a new start() wins the mutex first). Without this, a
        // stale error would tear down a healthy session. A client's own callbacks pass it.
        erroredClient: OcbmClient? = client,
    ) {
        // With no client to name, the session that exists now: an error from before a start's client must not end the
        // session that start makes (a detach during a Wi-Fi search, the reviewer's 24 Nov finding).
        val generation = clientGeneration
        scope.launch {
            lifecycleMutex.withLock {
                withContext(Dispatchers.IO) {
                    if (erroredClient == null && generation != clientGeneration) {
                        logDebug("[ERROR] An error from before this session's client, ignoring: $error", tag = Logger.Tags.ADAPTR)
                    } else {
                        handleErrorImpl(error, erroredClient)
                    }
                }
            }
        }
    }

    /** Bumped at each client opened ([openClient]): which session an error with no client of its own belongs to. */
    @Volatile private var clientGeneration = 0

    private fun handleErrorImpl(
        error: String,
        erroredClient: OcbmClient?,
    ) {
        if (erroredClient != null && erroredClient !== client) {
            logDebug("[ERROR] Stale error from a replaced session, ignoring: $error", tag = Logger.Tags.ADAPTR)
            return
        }
        // Dedup: a second report of the same physical failure arrives with everything already
        // torn down. Skip — but only when there is genuinely nothing to do.
        if (client == null && transport == null && state == State.DISCONNECTED) {
            logDebug("[ERROR] Duplicate error report after teardown, ignoring: $error", tag = Logger.Tags.ADAPTR)
            return
        }
        // hadPriorSession is intentionally NOT reset here (only in stop()), so escalation can
        // distinguish "broken after a prior session" from "never connected".

        logError("Adapter error: $error", tag = Logger.Tags.ADAPTR)
        connectTimer.sessionDown(SystemClock.elapsedRealtime()) // ledger
        // A session that had come up (not a start's HELLO that went unanswered): its end gives Wi-Fi a fair chance again.
        val sessionEnded = client?.helloAcked == true

        cancelDelayedKeyframe()
        currentPhoneType = null
        currentWifi = null
        codecDeferred = true
        callback?.onPhoneTypeChanged(PhoneType.UNKNOWN)
        clearCachedMediaMetadata()
        clearSessionUiState()
        stopMicrophoneCapture()

        retireVideoEpoch("session error")
        releaseAudio()

        // Skip the graceful CT_STOP: every path into here is a dead pipe (no HELLO_ACK, a failed
        // SUBSCRIBE write, USB detach, link dead), so the write could only block for the bulk
        // timeout. The box's heartbeat watchdog declares us gone on its own.
        client?.stop(sendStop = false)
        client = null
        transport?.stop()
        transport = null
        linkEnded()
        if (sessionEnded) beginWifiChance(WifiChance.Trigger.SESSION_ENDED)

        val isNoResponse = error.contains("no initial response")
        if (isNoResponse) consecutiveNoResponse++ else consecutiveNoResponse = 0

        if (lastStreamingStartMs > 0) {
            val sessionDuration = SystemClock.elapsedRealtime() - lastStreamingStartMs
            if (sessionDuration < SHORT_SESSION_THRESHOLD_MS) {
                shortLivedStreamingCount++
            } else {
                // A session survived past the threshold — the link is fundamentally stable, so
                // clear the instability history. This, not connect, is the correct reset point.
                shortLivedStreamingCount = 0
            }
            lastStreamingStartMs = 0L
        }

        setState(State.DISCONNECTED)

        // Escalation status is set AFTER scheduleReconnect: it unconditionally writes
        // "Reconnecting (n/5)...", which would otherwise instantly clobber the advice.
        if (isUsbDisconnectError(error)) {
            scheduleReconnect()
            if (consecutiveNoResponse >= 2) {
                setStatusText("Adapter not responding — reboot adapter")
                logWarn("[ESCALATION] Pattern A: $consecutiveNoResponse consecutive no-response errors", tag = Logger.Tags.USB)
            } else if (shortLivedStreamingCount >= SHORT_SESSION_ESCALATION_COUNT) {
                setStatusText("Connection unstable — reboot adapter")
                logWarn("[ESCALATION] Pattern C: $shortLivedStreamingCount short-lived sessions", tag = Logger.Tags.USB)
            } else if (isNoResponse) {
                setStatusText("Adapter not responding — reconnecting...")
            }
        }
    }

    /**
     * Failure exit for [startImpl] before a client exists. These paths used to just return, which
     * silently killed an in-progress reconnect chain: after an adapter reboot (~50 s to
     * re-enumerate) attempt 1 fired at +2 s, the adapter search timed out, and the remaining attempts
     * never ran despite MAX_RECONNECT_ATTEMPTS.
     */
    private fun handleFailedStart(statusMsg: String) {
        connectTimer.sessionDown(SystemClock.elapsedRealtime()) // ledger
        transport?.stop()
        transport = null
        linkEnded()
        setState(State.DISCONNECTED)
        setStatusText(statusMsg)
        if (reconnects.used > 0) {
            logInfo("[RECONNECT] start() failed pre-session ($statusMsg) — continuing chain", tag = Logger.Tags.USB)
            scheduleReconnect()
        }
    }

    private fun isUsbDisconnectError(error: String): Boolean {
        val lowerError = error.lowercase()
        return lowerError.contains("disconnect") ||
            lowerError.contains("detach") ||
            lowerError.contains("transfer") ||
            lowerError.contains("usb") ||
            lowerError.contains("wi-fi") ||
            lowerError.contains("no initial response")
    }

    /**
     * Schedule an auto-reconnect with exponential backoff: 2s, 4s, 8s, 16s, 30s (capped), then
     * give up so a dead adapter cannot spin forever.
     *
     * The delays also matter to the BOX: it escalates on five presence edges in twenty seconds,
     * climbing to a reboot that spends from a persistent budget. Backing off keeps us clear of it.
     */
    private fun scheduleReconnect() {
        reconnectJob?.cancel()

        // A USB prompt is open and watched: its OK connects, and a retry would only ask again under it.
        if (usbPermission.watching) {
            logInfo("[RECONNECT] not scheduled: the USB permission prompt is open and watched", tag = Logger.Tags.USB)
            return
        }

        // The display is off ([DisplayOff]): reconnecting there only churns while the car is off. Checked against the
        // system too, in case a display-off signal was missed; the display coming on connects again.
        if (dormantForDisplayOff || !isInteractive()) {
            logInfo("[POWER] no reconnect: the display is off (dormant=$dormantForDisplayOff)", tag = Logger.Tags.USB)
            CarlinkMediaBrowserService.stopConnectionForeground(context)
            return
        }

        val backoff = reconnects.next(SystemClock.elapsedRealtime())
        if (backoff == null) {
            logWarn(
                "[RECONNECT] Max attempts ($MAX_RECONNECT_ATTEMPTS) reached, giving up. " +
                    "noResponse=$consecutiveNoResponse shortSessions=$shortLivedStreamingCount hadPrior=$hadPriorSession",
                tag = Logger.Tags.USB,
            )
            val giveUpMessage =
                when {
                    consecutiveNoResponse >= 2 -> "Adapter not responding — reboot adapter"
                    shortLivedStreamingCount >= SHORT_SESSION_ESCALATION_COUNT -> "Connection unstable — reboot adapter"
                    hadPriorSession -> "Phone not reconnecting — reboot adapter"
                    else -> "Adapter not responding — unplug and replug adapter"
                }
            // The budget starts over (next() did that) but the escalation counters do NOT: a user who taps
            // reconnect after give-up should still see the right advice on the first failure.
            setStatusText(giveUpMessage)
            CarlinkMediaBrowserService.stopConnectionForeground(context)
            // The give-up and its advice stand until a trigger starts Carlink: the connect watch starts no fresh chain over USB.
            connectWatch.chainGaveUp()
            return
        }

        CarlinkMediaBrowserService.startConnectionForeground(context)

        logInfo("[RECONNECT] Scheduling attempt ${reconnects.used}/$MAX_RECONNECT_ATTEMPTS in ${backoff}ms", tag = Logger.Tags.USB)
        setStatusText("Reconnecting (${reconnects.used}/$MAX_RECONNECT_ATTEMPTS)...")

        reconnectJob =
            scope.launch {
                delay(backoff)
                if (state == State.DISCONNECTED) {
                    logInfo("[RECONNECT] Attempting reconnection...", tag = Logger.Tags.USB)
                    try {
                        withContext(Dispatchers.IO) { start() }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        // Expected: a pre-session failure continues the chain via
                        // handleFailedStart→scheduleReconnect, which cancels THIS job.
                        throw e
                    } catch (e: Exception) {
                        logError("[RECONNECT] Reconnection failed: ${e.message}", tag = Logger.Tags.USB)
                    }
                } else {
                    logInfo("[RECONNECT] Already connected, cancelling reconnect", tag = Logger.Tags.USB)
                    reconnects.reset()
                }
            }
    }

    private fun cancelReconnect() {
        reconnectJob?.cancel()
        reconnectJob = null
        reconnects.reset()
    }

    /**
     * Schedule keyframe requests.
     *
     * 1. Initial (2.5 s): a cold-start safety net. The session's natural IDR normally decodes
     *    fine, but on this Intel VPU a first-session decoder can come up poisoned, and a fresh
     *    IDR on a now-warm codec clears it.
     * 2. Periodic (30 s): passive self-healing against silent mid-session decoder corruption.
     *    The gap watchdog only catches complete decode failure, not progressive degradation from
     *    corrupted reference frames, and a periodic IDR is the only fix for that.
     *
     * Both are platform mitigations, independent of protocol — they survived the migration
     * unchanged apart from the verb they send. The request is throttled client-side, so this
     * cannot collide with the seam's own gap-driven requests.
     */
    @Synchronized
    private fun scheduleDelayedKeyframe() {
        frameIntervalJob?.cancel()
        frameIntervalJob =
            scope.launch(Dispatchers.IO) {
                logInfo("[FRAME_INTERVAL] Keyframe schedule armed (2.5s initial, 30s periodic)", tag = Logger.Tags.VIDEO)
                delay(2500)
                client?.requestKeyframe()
                var requestCount = 0
                while (isActive) {
                    delay(30000)
                    requestCount++
                    val sent = client?.requestKeyframe() ?: false
                    logDebug("[FRAME_INTERVAL] Periodic keyframe #$requestCount sent=$sent", tag = Logger.Tags.VIDEO)
                }
            }
    }

    @Synchronized
    private fun cancelDelayedKeyframe() {
        if (frameIntervalJob?.isActive == true) {
            logDebug("[FRAME_INTERVAL] Cancelling pending keyframe schedule", tag = Logger.Tags.VIDEO)
            frameIntervalJob?.cancel()
        }
        frameIntervalJob = null
    }

    private fun log(message: String) {
        logDebug(message, tag = Logger.Tags.ADAPTR)
    }
}

/** How long the phone gets to start after the connect-time Play before the session reports it paused after all. */
private const val CONNECT_PLAY_GRACE_MS = 3_000L
