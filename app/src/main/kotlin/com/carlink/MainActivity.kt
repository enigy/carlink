package com.carlink

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.carlink.car.CarGpsFeed
import com.carlink.car.VehicleData
import com.carlink.cluster.ClusterBindingState
import com.carlink.cluster.ClusterNavigation
import com.carlink.cluster.ClusterRebind
import com.carlink.convert.SharedStick
import com.carlink.link.WifiLinkStore
import com.carlink.logging.DriveLogging
import com.carlink.logging.Logger
import com.carlink.logging.VerboseLogging
import com.carlink.logging.logInfo
import com.carlink.logging.logWarn
import com.carlink.media.MediaSessionManager
import com.carlink.ocbm.Ocbm
import com.carlink.protocol.AdapterConfig
import com.carlink.protocol.KnownDevices
import com.carlink.ui.BridgeSetup
import com.carlink.ui.BridgeSetupNotification
import com.carlink.ui.DisplayModeOutcome
import com.carlink.ui.MainScreen
import com.carlink.ui.SettingsActions
import com.carlink.ui.SettingsExitPrompt
import com.carlink.ui.SettingsScreen
import com.carlink.ui.components.LocalSettingsArrival
import com.carlink.ui.components.SettingsSlideIn
import com.carlink.ui.rememberSettingsExit
import com.carlink.ui.settings.DisplayMode
import com.carlink.ui.settings.DisplayModeStore
import com.carlink.ui.settings.LayoutConfig
import com.carlink.ui.settings.LayoutStore
import com.carlink.ui.settings.ProjectionResolver
import com.carlink.ui.settings.SessionSettings
import com.carlink.ui.settings.VehicleStore
import com.carlink.ui.settings.defaults
import com.carlink.ui.theme.CarlinkTheme
import com.carlink.usb.CarlinkBridge
import com.carlink.usb.UsbPermissionPrompt
import com.carlink.util.DisplayProfile
import com.carlink.util.FilesLauncher
import com.carlink.util.LogCallback
import com.carlink.util.SigningCerts
import com.carlink.util.panelDiagnostics
import com.carlink.video.VideoOverlay
import com.carlink.voice.VoiceKeys
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.nio.ByteOrder

// Carlink cluster binding (from Carlink2 [214]): the Car App Library activity that triggers the
// Templates Host binding, and the pacing of launch / bring-back / retry / relaunch.
private const val CAR_APP_ACTIVITY = "androidx.car.app.activity.CarAppActivity"
private const val CLUSTER_LAUNCH_DELAY_MS = 1_500L
private const val CLUSTER_BRING_BACK_MS = 1_000L
private const val CLUSTER_RETRY_MS = 4_000L
private const val CLUSTER_RELAUNCH_MS = 2_000L

/**
 * Main Activity — Entry Point for Carlink Native.
 *
 * The sole Activity in the app; owns every long-lived session object.
 *
 * Responsibilities:
 *  - Boot sequencing (logging → immersive → deferred CarlinkManager init) on the main thread.
 *  - Ownership of [CarlinkManager] (nullable to survive being destroyed before init completes).
 *  - Microphone runtime permission (denial is survivable).
 *  - The persisted [DisplayMode] applied to the window ([applyDisplayMode]); the content area it leaves is what the session declares.
 *  - In-place session rebuild via [reinitialize] (display-mode / content-area changes; the user-facing
 *    Reset Connection / Reset Device are `CarlinkManager.cleanSlateReset`, not a rebuild).
 *  - USB attach + detach broadcasts (BroadcastReceiver): reconnect when the adapter returns, and
 *    notice an unplug faster than the session's error paths would. The app never opens USB itself;
 *    only the bridge does.
 *  - Compose UI host: the top-level [CarlinkApp] composable keeps [MainScreen]
 *    continuously composed (to preserve the VideoSurface / HWC plane) and slides
 *    [SettingsScreen] on top (SettingsOverlay) rather than replacing it.
 */
class MainActivity : ComponentActivity() {
    // Nullable to prevent UninitializedPropertyAccessException if Activity
    // is destroyed before initialization completes (e.g., low memory kill)
    private var carlinkManager: CarlinkManager? = null

    /** Holds [carlinkManager] through a rebuild for a configuration change, so the session goes on ([SessionKeeper]). */
    private val keeper: SessionKeeper by viewModels()

    private val displayPower =
        DisplayPowerWatcher(this, onOff = { carlinkManager?.onDisplayOff(it) }, onOn = { carlinkManager?.onDisplayOn(it) })

    /** The display the live manager was built for; a configuration change that moves its content area rebuilds. */
    private var activeProfile: DisplayProfile? = null

    /**
     * Which system bars the projection keeps — the user's persisted choice ([DisplayModeStore]),
     * read once here. It decides the content area, so it is applied to the window BEFORE the
     * display is detected and a change of it rebuilds the session like a panel change does.
     */
    private lateinit var displayModeStore: DisplayModeStore
    private var displayMode: DisplayMode = DisplayMode.DEFAULT

    /**
     * Settings › Display › Layout ([LayoutStore]): the split's view areas travel in the pushed config,
     * so a change rebuilds the session under the same mid-session rule as a display mode.
     * [appliedLayout] is the one the current manager was built with.
     */
    private lateinit var layoutStore: LayoutStore
    private var appliedLayout: LayoutConfig = LayoutConfig()

    /** Carlink2 [210]: is the USB bridge installed? Drives the connecting screen's setup panel. */
    private val bridgeInstalledState = mutableStateOf(true)
    private var lastBridgeInstalled: Boolean? = null

    /**
     * App-scope MediaSession reference. Owned and lifecycle-managed by
     * [CarlinkMediaBrowserService] — this Activity only reads the live singleton via
     * [MediaSessionManager.instance] / [MediaSessionManager.getOrCreate] to pass into
     * [CarlinkManager]. Never released from here; the MBS releases on its own
     * `onDestroy`. Survival across tier-2 CarlinkManager rebuilds is now a property of
     * the Service lifecycle (Service stays alive across Activity destruction), not a
     * property of this field.
     *
     * Boot-race fix (2026-05-03): previously this Activity created the manager, which
     * meant the session didn't exist until the user tapped the launcher icon — AAOS
     * auto-launches the MBS at boot and probes onGetSession within ~50ms, so the
     * Activity-scoped initialize never won the race. Ownership moved to MBS.onCreate.
     */
    private var mediaSessionManager: MediaSessionManager? = null

    /**
     * LogCallback routed to the app's [com.carlink.logging.Logger] + any active file log.
     * Passed to [MediaSessionManager] so its lifecycle events surface through the same
     * infrastructure that [CarlinkManager] uses. Stable singleton — one instance per
     * Activity lifetime, safe to share across rebuilds.
     */
    private val mediaSessionLogCallback =
        object : LogCallback {
            override fun log(message: String) {
                logInfo(message, tag = "MEDIA_SESSION")
            }

            override fun log(
                tag: String,
                message: String,
            ) {
                logInfo(message, tag = tag)
            }
        }

    // Observable state for Compose — replacement triggers recomposition of CarlinkApp
    private val carlinkManagerState = mutableStateOf<CarlinkManager?>(null)

    // Pending reinit handler — tracked for cancellation on rapid Reset Connection taps
    private var pendingReinitRunnable: Runnable? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    // Microphone permission launcher. Denial is survivable — CarlinkManager still constructs;
    // mic features (Siri, phone-call capture) just fail silently.
    private val micPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) { isGranted ->
            logInfo("Microphone permission ${if (isGranted) "granted" else "denied"}", tag = "MAIN")
            PermissionPrompt.answered()
            if (isGranted) carlinkManager?.checkCallPathIfNeeded()
            requestSpeedPermission()
        }

    // The truck's speed prompt ([VehicleData]). Asked after the microphone's answer, because Android
    // shows one permission request at a time and drops a second made while one is up.
    private val speedPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) { isGranted ->
            logInfo("Vehicle speed permission ${if (isGranted) "granted" else "denied"}", tag = "MAIN")
            PermissionPrompt.answered()
            VehicleData.start(applicationContext)
            requestLocationPermission()
        }

    // Settings › Vehicle › Car GPS for the iPhone, on by default: asked after the speed, and only while the setting is on.
    private val locationPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions(),
        ) { granted ->
            logInfo("Location permission for Car GPS: $granted", tag = "MAIN")
            PermissionPrompt.answered()
        }

    /**
     * BroadcastReceiver for USB device attach and detach events.
     *
     * Provides immediate detection when the Carlinkit adapter is physically
     * disconnected, enabling faster recovery than waiting for USB transfer errors
     * to surface. Filters to known Carlinkit VID/PID pairs before signaling
     * [CarlinkManager.onUsbDeviceDetached] — other USB device events are ignored.
     */
    private val usbDetachReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) {
                val device =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                    }
                if (UsbManager.ACTION_USB_DEVICE_ATTACHED == intent.action) {
                    if (device != null && KnownDevices.isKnownDevice(device.vendorId, device.productId)) {
                        logInfo("[USB_ATTACH] Carlinkit device attached: path=${device.deviceName}", tag = "MAIN")
                        carlinkManager?.onUsbDeviceAttached()
                    } else if (device != null && carlinkManager?.stockConversion?.wantsStick(device.vendorId, device.productId, device.deviceName) == true) {
                        // The stick a conversion asked for, shared by the adapter: the conversion takes it, never
                        // the adapter's connect path, which would open and close the bridge's one session under it.
                        logInfo("[USB_ATTACH] the stick the conversion waits for: path=${device.deviceName}", tag = "MAIN")
                        carlinkManager?.stockConversion?.stickAttached(device.vendorId, device.productId, device.deviceName)
                    } else if (device != null && SharedStick.isAdapterStick(device.vendorId, device.productId)) {
                        // A shared stick nobody asked for: at most guidance, when it looks like an adapter started with its stick in.
                        carlinkManager?.stockConversion?.strayStick(device.vendorId, device.productId, device.version, device.deviceName)
                    }
                } else if (UsbManager.ACTION_USB_DEVICE_DETACHED == intent.action) {
                    device?.let {
                        // Only handle if it's a known Carlinkit device
                        if (KnownDevices.isKnownDevice(it.vendorId, it.productId)) {
                            logWarn(
                                "[USB_DETACH] Carlinkit device detached: VID=0x${it.vendorId.toString(16)} " +
                                    "PID=0x${it.productId.toString(16)} path=${it.deviceName}",
                                tag = "MAIN",
                            )
                            // Notify CarlinkManager of the detachment (null-safe)
                            carlinkManager?.onUsbDeviceDetached()
                        }
                    }
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Enable edge-to-edge display
        enableEdgeToEdge()

        // Keep screen on during projection
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // Initialize logging
        initializeLogging()

        // Carlink cluster/HUD navigation (from Carlink2): mirror the switch onto the CarAppService
        // component before the Templates Host can discover it, then start the binding chain.
        ClusterNavigation.applyComponentState(this)
        checkBridgeInstalled()
        application.registerActivityLifecycleCallbacks(carAppActivityWindow)
        ClusterBindingState.onLost = clusterLost
        // Cluster steps held during a USB or runtime permission prompt run once both have closed.
        lifecycleScope.launch {
            combine(UsbPermissionPrompt.open, PermissionPrompt.open) { usb, asked -> usb || asked }
                .collect { open -> if (!open) releaseHeldClusterSteps() }
        }
        if (ClusterNavigation.isEnabled(this)) {
            Handler(Looper.getMainLooper()).postDelayed({
                if (!isDestroyed && !isFinishing) launchCarAppActivity()
            }, CLUSTER_LAUNCH_DELAY_MS)
        }

        // The persisted display mode is applied to the window before the display is detected, so
        // the content area DisplayProfile.detect() derives matches the bars actually on screen.
        displayModeStore = DisplayModeStore(this)
        displayMode = displayModeStore.get()
        layoutStore = LayoutStore.get(this)
        // A rebuild for a configuration change keeps the session ([SessionKeeper]) and the mode its manager was
        // built with; a mode chosen meanwhile still waits for that session's end.
        appliedDisplayMode = keeper.manager?.let { keeper.displayMode } ?: displayMode
        applyDisplayMode()
        adoptKeptSession()

        // Defer CarlinkManager creation to the next main-looper tick so the decorView is
        // attached before DisplayProfile.detect() reads insets; before attachment
        // currentWindowMetrics.windowInsets comes back CONSUMED (all-zero) and the content
        // area silently equals the whole window.
        // NOTE: currentWindowMetrics.bounds is the FULL window (2400x960 on the emulator)
        // regardless of decorFitsSystemWindows — verified via dumpsys (mBounds/mAppBounds =
        // 2400x960 in SYSTEM_UI_VISIBLE). The content area comes from subtracting the stable
        // insets of the bars the mode leaves visible exactly ONCE, inside detect().
        // Compose renders `if (manager != null)` while we wait, so the UI boots with
        // the loading overlay and swaps in as soon as the manager is ready.
        window.decorView.post {
            if (!isDestroyed && !isFinishing) {
                // A kept session is checked against the new window rather than rebuilt.
                if (carlinkManager == null) initializeCarlinkManager() else rebuildIfContentAreaMoved()
            }
        }

        // Request microphone permission (for Siri / phone-call capture)
        requestMicrophonePermission()

        // Register USB detachment receiver for immediate disconnect detection
        registerUsbDetachReceiver()
        // The head unit's display: off and parked for 30 s ends the session ([DisplayOff], Scott, 5 Nov).
        displayPower.register()

        // Set up Compose UI
        // CarlinkManager is observed via mutableStateOf — replacement during display mode
        // reinit triggers full recomposition without Activity restart.
        setContent {
            val manager = carlinkManagerState.value
            CarlinkTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    if (manager != null) {
                        ProjectionRecovery(manager) { restoreNative(manager) }
                        CarlinkApp(
                            carlinkManager = manager,
                            session =
                                SessionHooks(
                                    onDisplayModeSelected = { onDisplayModeSelected(it) },
                                    onLayoutSelected = { onLayoutSelected(it) },
                                    built = { manager.builtSettings },
                                    onResetToApply = ::resetToApplySettings,
                                ),
                            cluster = ClusterHooks(onPhoneConnected = ::onPhoneConnectedRefreshCluster, onResetCluster = ::restartClusterBinding),
                            bridge = BridgeSetup(installed = bridgeInstalledState.value, onOpenFiles = ::openFilesForBridge),
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Re-assert the display mode — the system may have shown bars while backgrounded.
        applyDisplayMode()
        checkBridgeInstalled()
        BridgeSetupNotification.cancel(this) // back from Files: the way-back note is done
        // Resumed: no permission dialog is over this activity, so a held cluster step can run unless the USB prompt is up.
        if (!UsbPermissionPrompt.isOpen) releaseHeldClusterSteps()
    }

    /**
     * Carlink2 [210]: is the USB bridge installed? Checked at start and on every resume, so coming
     * back from installing it in Files hides the setup panel. The bridge is Carlink's only way to the
     * adapter, so a fresh install also starts the connection.
     */
    private fun checkBridgeInstalled() {
        val installed = CarlinkBridge.isInstalled(this)
        bridgeInstalledState.value = installed
        val previous = lastBridgeInstalled
        lastBridgeInstalled = installed
        if (previous == installed) return
        if (!installed) {
            logWarn("[BRIDGE_SETUP] USB bridge not installed — ${if (WifiLinkStore.get(this).current.bridgeNeeded) "showing the setup panel" else "not needed"}", tag = "MAIN")
        } else if (previous == false) {
            // The bridge is Carlink's only way to the adapter, so a start that stopped at "Install
            // the Carlink USB bridge" is waiting for exactly this: connect now.
            logInfo("[BRIDGE_SETUP] USB bridge installed — connecting", tag = "MAIN")
            carlinkManager?.let { manager ->
                lifecycleScope.launch(Dispatchers.IO) { manager.startIfDisconnected("USB bridge installed") }
            }
        }
    }

    /**
     * Carlink2 [212]: open Files from the bridge setup panel, and post the notification that leads
     * back here (Files has no way back to Carlink of its own).
     */
    private fun openFilesForBridge(): Boolean {
        val opened = FilesLauncher.open(this)
        if (opened) BridgeSetupNotification.showWaiting(this)
        return opened
    }

    override fun onStart() {
        super.onStart()
        // Resume video decoding when app returns to foreground
        // On AAOS, Surface may remain valid while app is in background, but
        // BufferQueue can stall. Resume codec and request keyframe for immediate video.
        logInfo("[LIFECYCLE] onStart - resuming video", tag = "MAIN")
        carlinkManager?.resumeVideo()
        carlinkManager?.setAppVisible(true)
    }

    override fun onStop() {
        super.onStop()
        // Pause video decoding when app goes to background
        // On AAOS, when another app covers this app (Maps, Phone, etc.), the Surface
        // may remain valid but SurfaceFlinger stops consuming frames. This causes
        // BufferQueue to fill up, stalling the decoder. Flushing prevents this.
        // USB connection and audio continue unaffected.
        logInfo("[LIFECYCLE] onStop - pausing video", tag = "MAIN")
        carlinkManager?.pauseVideo()
        carlinkManager?.setAppVisible(false)
    }

    /**
     * Voice keys that reach the foreground activity go to Siri ([VoiceKeys]). Measured on the AAOS 14
     * emulator: `KEYCODE_SEARCH` reaches this handler and activates Siri; `KEYCODE_VOICE_ASSIST` is
     * intercepted by `CarInputService` and `KEYCODE_ASSIST` by the window manager, so on a head unit
     * those arrive only through [com.carlink.voice.CarlinkVoiceInteractionService] once the user has
     * selected this app as the digital assistant. Cheap and harmless where it never fires.
     *
     * Media keys are only logged here and passed on; the platform hands an untaken one to the media
     * session. Seeing one here means the key reached the screen rather than GM's key service.
     */
    override fun onKeyDown(
        keyCode: Int,
        event: KeyEvent,
    ): Boolean {
        if (VoiceKeys.triggers(keyCode, event.repeatCount)) {
            val sent = carlinkManager?.requestSiri() ?: false
            logInfo("[KEY] voice key $keyCode -> Siri ${if (sent) "sent" else "dropped"}", tag = "MAIN")
            return true
        }
        if (KeyEvent.isMediaSessionKey(keyCode) && event.repeatCount == 0) {
            logInfo("[KEY] media key $keyCode reached the screen, passing it on", tag = "MAIN")
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        super.onDestroy()
        // Why it ends: on the 11-03 drive Android rebuilt this activity 0.1 s after a phone connect and
        // the session dropped with it, and nothing in the log said why.
        logInfo("MainActivity ending: finishing=$isFinishing, config change=$isChangingConfigurations", tag = "MAIN")
        application.unregisterActivityLifecycleCallbacks(carAppActivityWindow)
        if (ClusterBindingState.onLost === clusterLost) ClusterBindingState.onLost = null
        // Any way out (Back, the system finishing us), not only Close app: the hidden cluster task
        // must not outlive this one in front of the launcher ([closeApp]).
        if (isFinishing) finishClusterTask()

        // Unregister USB detachment receiver
        unregisterUsbDetachReceiver()
        displayPower.unregister()

        // A rebuild for a configuration change keeps the session for the new activity ([SessionKeeper]); any other
        // end releases the CarlinkManager (it detaches its transport callback from the MediaSession but does NOT
        // release it — see CarlinkManager.release KDoc; the MediaSession is CarlinkMediaBrowserService's).
        keepOrReleaseSession()
        mediaSessionManager = null
        // VehicleData touches android.car, which only a head unit has.
        if (packageManager.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE)) VehicleData.stop()

        logInfo("MainActivity destroyed", tag = "MAIN")
    }

    private fun initializeLogging() {
        val packageInfo = packageManager.getPackageInfo(packageName, 0)
        val appVersion = "${packageInfo.versionName}+${packageInfo.longVersionCode}"

        // DEBUG builds: full logcat output. RELEASE builds: WARN/ERROR only (enforced in
        // Logger.log) and verbose pipeline tags disabled. The log-to-file feature was removed
        // in this build — `adb logcat` is the only sink.
        val isDebugBuild = BuildConfig.DEBUG
        Logger.setDebugLoggingEnabled(isDebugBuild)
        // Settings → App Control → Verbose Logs: lets INFO through in a release build (Save Logs then has the trail).
        VerboseLogging.apply(this)
        DriveLogging.apply(this)

        logInfo("Carlink Native starting - version $appVersion", tag = "MAIN")
        // The USB bridge pins this fingerprint (security review M3); logged so a Play build's real
        // app-signing certificate can be checked against the pin in a drive log.
        logWarn("[APP] signing certificate SHA-256 ${SigningCerts.sha256(packageManager, packageName)}", tag = "MAIN")
        logInfo(
            "[LOGGING] Debug logging: ${if (isDebugBuild) "ENABLED" else "DISABLED (release build)"}; " +
                "verbose-in-release: ${Logger.isReleaseVerbose()}",
            tag = "MAIN",
        )
    }

    private fun restoreNative(manager: CarlinkManager) {
        if (carlinkManager !== manager || layoutStore.current != appliedLayout || manager.resetInFlight) return
        logWarn("[PERF] fallback=decoder_startup restoring Native and Automatic", tag = "MAIN")
        android.widget.Toast
            .makeText(this, "CarPlay video failed to start. Restoring Native and Automatic.", android.widget.Toast.LENGTH_LONG)
            .show()
        layoutStore.set(appliedLayout.defaults())
        resetToApplySettings()
    }

    private fun initializeCarlinkManager(previousPhone: SettingsRestart? = null) {
        // The surface stays native. Freeze the negotiated panel and layout for this manager.
        val profile = DisplayProfile.detect(this, appliedDisplayMode.visibleBarTypes)
        activeProfile = profile
        appliedLayout = layoutStore.current
        val projection = ProjectionResolver.resolve(profile.geometry, appliedLayout)
        projection.reason?.let {
            android.widget.Toast
                .makeText(this, "CarPlay is using Native because ${it.replace('_', ' ')}.", android.widget.Toast.LENGTH_LONG)
                .show()
        }
        val g = projection.panel
        logInfo("[DISPLAY] ${projection.report} ${projection.description}", tag = "MAIN")
        val cutout = profile.cutout

        // ViewArea/SafeArea binary blobs for the adapter (safeArea ⊆ viewArea ⊆ content area).
        val viewAreaData = buildViewAreaData(g.width, g.height)
        val safeAreaData = buildSafeAreaData(g)

        // Hardcoded adapter config (cp-stripped): adapter audio, 48kHz, app mic, 5GHz,
        // 1000ms media delay, LHD. AdapterConfig defaults bake the rest. width/height are the
        // declared panel (= the content area, even, inside PanelRule's envelope) so the decoder
        // and the pushed config are one number.
        val config =
            AdapterConfig(
                width = g.width,
                height = g.height,
                fps = g.maxFps,
                dpi = g.dpi,
                // Show the CarPlay OEM "Exit" host-UI icon (airplay.conf oemIconVisible=1).
                oemIconVisible = true,
                viewAreaData = viewAreaData,
                safeAreaData = safeAreaData,
            )

        logInfo(
            "[WINDOW] mode=${appliedDisplayMode.name} physical ${profile.physicalWidthPx}x${profile.physicalHeightPx}, " +
                "window ${profile.windowWidthPx}x${profile.windowHeightPx}, bars ${profile.barInsets}, " +
                "content ${profile.widthPx}x${profile.heightPx} -> video ${g.width}x${g.height}, " +
                "cutout T:${cutout.top} B:${cutout.bottom} L:${cutout.left} R:${cutout.right}",
            tag = "MAIN",
        )
        logInfo("[PANEL] ${profile.panelDiagnostics().replace('\n', ' ')}", tag = "MAIN")
        logInfo("Display config: ${config.width}x${config.height}@${config.fps}fps, ${config.dpi}dpi", tag = "MAIN")

        // Adapter audio mode (hardcoded false) — acquire the app-scope MediaSession singleton.
        applyAudioTransferModeToMediaSession(false)

        // On the application context: the manager can outlive this activity ([SessionKeeper]), so nothing it binds
        // or registers (the car service, the call notification's receiver) may hang on the activity.
        val manager =
            CarlinkManager(applicationContext, config, mediaSessionManager, profile, appliedDisplayMode, projection).also {
                previousPhone?.let(it::resumeAfterSettings)
                it.addBoxStatusListener(displayModeApplier)
            }
        carlinkManager = manager
        keeper.manager = manager
        // A manager built while the display is off (a rebuild with new settings) starts out believing it is on, and the
        // watcher never says OFF again: tell it, so its display-off wait and the wake run as usual (the 13 Nov review).
        if (!displayPower.isOn) manager.onDisplayOff("display off at build")
        keeper.profile = profile
        keeper.layout = appliedLayout
        keeper.displayMode = appliedDisplayMode
        carlinkManagerState.value = manager
    }

    /**
     * After a rebuild for a configuration change: log what changed ([ConfigChanges]), and take over the session the
     * outgoing activity kept ([SessionKeeper]) instead of building a new one, which would end it. The content area
     * is checked against the new window once it is attached ([rebuildIfContentAreaMoved]).
     */
    private fun adoptKeptSession() {
        keeper.lastConfig?.let { before ->
            keeper.lastConfig = null
            val declared = runCatching { packageManager.getActivityInfo(componentName, 0).configChanges }.getOrDefault(0)
            val what = ConfigChanges.describe(before.diff(resources.configuration), declared)
            logInfo("[REBUILD] Android rebuilt this activity: $what", tag = "MAIN")
        }
        val kept = keeper.manager ?: return
        carlinkManager = kept
        activeProfile = keeper.profile
        appliedLayout = keeper.layout ?: layoutStore.current
        kept.addBoxStatusListener(displayModeApplier)
        carlinkManagerState.value = kept
        logInfo("[REBUILD] the session goes on in the new activity (${Ocbm.pmName(kept.projectionMode)})", tag = "MAIN")
    }

    /** [onDestroy]'s half of [SessionKeeper]: keep the session through a configuration-change rebuild, else release it. */
    private fun keepOrReleaseSession() {
        if (!isChangingConfigurations) {
            // Unless ComponentActivity's ON_DESTROY has already cleared the keeper (SessionKeeper.onCleared).
            keeper.release()
            return
        }
        keeper.lastConfig = Configuration(resources.configuration)
        val m = carlinkManager ?: return
        m.removeBoxStatusListener(displayModeApplier)
        logInfo("[REBUILD] keeping the session (${Ocbm.pmName(m.projectionMode)}) for the new activity", tag = "MAIN")
    }

    /**
     * Re-detect on a configuration change (the manifest keeps screenSize/density/orientation changes
     * in-process; Compose re-lays the dashboard on its own from the window size — see
     * `ui/adaptive/WindowLayout.kt`). A content area that actually moved — the panel, the window
     * (split-screen), the bars around it or the safe area — needs a new CT_SUBSCRIBE: the box only
     * knows the geometry it was pushed. The manager is then rebuilt exactly as Reset Connection does.
     * A live mid-session resize (`CMD_VIEW_AREA`) is a different thing: it moves CarPlay between the
     * view areas the session already declared (the split layout), never to a new geometry.
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        rebuildIfContentAreaMoved()
    }

    /**
     * Rebuild the session when the content area no longer matches the one the box was pushed: after a declared
     * configuration change ([onConfigurationChanged]), or in the new activity after a rebuild kept the session.
     */
    private fun rebuildIfContentAreaMoved() {
        val before = activeProfile ?: return
        if (carlinkManager == null || pendingReinitRunnable != null) return
        val now = DisplayProfile.detect(this, appliedDisplayMode.visibleBarTypes)
        if (now.geometry == before.geometry && now.barInsets == before.barInsets) return
        logInfo(
            "[DISPLAY] content area changed ${before.widthPx}x${before.heightPx} -> ${now.widthPx}x${now.heightPx} " +
                "(window ${now.windowWidthPx}x${now.windowHeightPx}, bars ${now.barInsets}) — rebuilding session",
            tag = "MAIN",
        )
        reinitialize()
    }

    /**
     * The user applied a display mode (Settings > Control): persist it, then rebuild the session — the
     * bars the mode leaves visible change the content area, which is a new CT_SUBSCRIBE, a new
     * decoder size and a new surface rect, exactly like a panel change. [reinitialize] applies the
     * mode to the window before it re-detects.
     *
     * MID-SESSION RULE (MacHost's, `OCBMClient.swift` `sessionConfigChanged`): while a phone session
     * owns the box (`CT_PROJ_MODE` wired/wireless CarPlay) the change is only PERSISTED and applied
     * at the next connection — rebuilding under a live session would tear the phone's session down
     * for a geometry change. With no phone session it applies immediately, as before. The deferred
     * apply fires from [displayModeApplier] when the box reports the session gone.
     */
    private fun onDisplayModeSelected(mode: DisplayMode): DisplayModeOutcome {
        if (mode == displayMode) return if (mode == appliedDisplayMode) DisplayModeOutcome.APPLIED else DisplayModeOutcome.DEFERRED
        logInfo("[DISPLAY] mode ${displayMode.name} -> ${mode.name}", tag = "MAIN")
        displayModeStore.set(mode)
        displayMode = mode
        if (phoneSessionActive()) {
            logInfo("[DISPLAY] phone session active (${Ocbm.pmName(carlinkManager?.projectionMode ?: Ocbm.PM_NONE)}) — mode saved, applies at next connection", tag = "MAIN")
            // The dialog previewed the new bars live; the session is still built for the APPLIED
            // mode, so put the window back to match it or the video sits under the wrong insets.
            applyDisplayMode()
            return DisplayModeOutcome.DEFERRED
        }
        reinitialize()
        return DisplayModeOutcome.APPLIED
    }

    /**
     * The user picked a layout (Settings › Display › Layout): persist it, then rebuild the session so
     * the pushed config declares the new view areas — under the same mid-session rule as
     * [onDisplayModeSelected]: with a phone session live it is only saved, and [displayModeApplier]
     * rebuilds when that session ends. The window's bars do not change, so nothing to re-assert.
     */
    private fun onLayoutSelected(config: LayoutConfig): DisplayModeOutcome {
        if (config == layoutStore.current) return if (config == appliedLayout) DisplayModeOutcome.APPLIED else DisplayModeOutcome.DEFERRED
        logInfo("[LAYOUT] ${layoutStore.current} -> $config", tag = "MAIN")
        layoutStore.set(config)
        if (phoneSessionActive()) {
            logInfo("[LAYOUT] phone session active (${Ocbm.pmName(carlinkManager?.projectionMode ?: Ocbm.PM_NONE)}) — layout saved, applies at next connection", tag = "MAIN")
            return DisplayModeOutcome.DEFERRED
        }
        reinitialize()
        return DisplayModeOutcome.APPLIED
    }

    /**
     * Settings' "Reset now" (owner, 10-28): a new connection built from every saved setting. The
     * session ends the clean-slate way ([CarlinkManager.endForRebuild]: CT_STOP, then the box's own
     * teardown settle) and a new manager is built, which re-detects the window for a display mode
     * and pushes the layout, driver's seat and lanes; its new instance nonce shows the box a
     * replacement host, as the clean-slate reset's rotation does.
     */
    private fun resetToApplySettings() {
        val m = carlinkManager ?: return
        logWarn("[SETTINGS] reset to apply ${m.builtSettings?.differences(SessionSettings.saved(this))}", tag = "MAIN")
        lifecycleScope.launch {
            val previousPhone = m.settingsRestart()
            m.endForRebuild()
            if (carlinkManager === m && !isDestroyed && !isFinishing) reinitialize(previousPhone)
        }
    }

    /** A phone session owns the box right now (the box's own word, not the app's state machine). */
    private fun phoneSessionActive(): Boolean {
        val m = carlinkManager?.projectionMode ?: return false
        return m == Ocbm.PM_WIRED_CP || m == Ocbm.PM_WIRELESS_CP
    }

    /**
     * The display mode the window and the current manager were BUILT with. Differs from
     * [displayMode] only while a mid-session choice is waiting for the session to end.
     */
    private var appliedDisplayMode: DisplayMode = DisplayMode.DEFAULT

    /**
     * Applies a deferred display mode once the box reports no phone session — `CT_PROJ_MODE`
     * leaving wired/wireless CarPlay, or the session-clear on teardown. Registered on every
     * manager the activity builds; `reinitialize` releases that manager, listener included.
     *
     * NOT while a clean-slate reset is in flight: that reset's own teardown posts the same
     * `PM_NONE`, and rebuilding the manager under a reset that holds the lifecycle mutex would
     * release it mid-sequence. The reset brings the phone back with the old geometry; the pending
     * mode then applies at the end of THAT session.
     */
    private val displayModeApplier =
        CarlinkManager.BoxStatusListener {
            val m = carlinkManager ?: return@BoxStatusListener
            val pending = displayMode != appliedDisplayMode || layoutStore.current != appliedLayout
            if (!pending || phoneSessionActive()) return@BoxStatusListener
            if (m.resetInFlight) {
                logInfo("[DISPLAY] deferred mode ${displayMode.name} not applied — clean-slate reset in flight", tag = "MAIN")
                return@BoxStatusListener
            }
            logInfo("[DISPLAY] phone session ended — applying the deferred display mode ${displayMode.name}, layout ${layoutStore.current}", tag = "MAIN")
            reinitialize()
        }

    /**
     * Map the new config's `audioTransferMode` onto the app-scope [MediaSessionManager]
     * singleton (owned by [CarlinkMediaBrowserService]).
     *
     * - ADAPTER mode: take a reference to the singleton so [CarlinkManager] can publish
     *   metadata. The MBS already initialized it at boot; we never call `initialize()`
     *   from the Activity anymore.
     * - BLUETOOTH mode: drop our local reference and flip the session to placeholder
     *   via [MediaSessionManager.setInactive]. Crucially we do NOT call `release()` —
     *   destroying the session token here would re-trigger the boot-race-equivalent
     *   stale-card bug if the user toggles back to ADAPTER.
     *
     * Defensive bootstrap: if the singleton somehow isn't present yet (MBS not started
     * for any reason), we call [MediaSessionManager.getOrCreate] + `initialize()` to
     * cover the gap. In normal flow this branch is never taken.
     *
     * @param audioTransferMode `false` = ADAPTER (audio routed via USB, media session
     *   actively published), `true` = BLUETOOTH (audio via phone BT, session stays
     *   registered but inactive).
     */
    private fun applyAudioTransferModeToMediaSession(audioTransferMode: Boolean) {
        if (!audioTransferMode) {
            if (mediaSessionManager == null) {
                mediaSessionManager = MediaSessionManager.instance()
                    ?: try {
                        // Defensive — should not be reached in normal flow because MBS.onCreate
                        // already bootstrapped the singleton. Pass applicationContext for the
                        // same StaticFieldLeak-free lifetime guarantees as the MBS path.
                        MediaSessionManager
                            .getOrCreate(applicationContext, mediaSessionLogCallback)
                            .apply {
                                initialize()
                            }.also {
                                logWarn(
                                    "[MEDIA_SESSION] singleton missing — bootstrapped from Activity (unexpected)",
                                    tag = "MAIN",
                                )
                            }
                    } catch (e: Exception) {
                        logWarn(
                            "[MEDIA_SESSION] bootstrap failed — running without AAOS media integration: ${e.message}",
                            tag = "MAIN",
                        )
                        null
                    }
                if (mediaSessionManager != null) {
                    logInfo("[MEDIA_SESSION] Singleton acquired (ADAPTER mode)", tag = "MAIN")
                }
            }
        } else {
            mediaSessionManager?.let {
                logInfo("[MEDIA_SESSION] Audio mode switched to BLUETOOTH — flipping session inactive", tag = "MAIN")
                it.setInactive()
            }
            mediaSessionManager = null
        }
    }

    /**
     * Rebuild the CarlinkManager in place (a display-mode change and a configuration change that
     * moved the content area; NOT the user's Reset Connection / Reset Device, which are the
     * manager's own clean-slate reset). Tears down the current adapter session,
     * re-asserts the display mode, and reconstructs the manager against fresh WindowMetrics once
     * the system-UI transition settles. End state equals kill+relaunch: new SurfaceView, fresh HWC
     * plane, renegotiated Open().
     */
    private fun reinitialize(previousPhone: SettingsRestart? = null) {
        // Cancel any pending reinit from a rapid double-tap.
        pendingReinitRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingReinitRunnable = null

        logInfo("[REINIT] Begin — rebuilding CarlinkManager", tag = "MAIN")

        // 1. Tear down current adapter session.
        val oldManager = carlinkManager
        if (oldManager != null) {
            // Clear Compose reference FIRST — stops surface callbacks into the old manager.
            carlinkManagerState.value = null
            if (keeper.manager === oldManager) keeper.manager = null
            oldManager.release()
            carlinkManager = null
            logInfo("[REINIT] Old CarlinkManager released", tag = "MAIN")
        }

        // 2. Re-assert the display mode (a mode change lands here with the new mode already set).
        appliedDisplayMode = displayMode
        applyDisplayMode()

        // 3. Rebuild after the system-bar/WindowMetrics transition settles (200ms).
        val reinitRunnable =
            Runnable {
                if (!isDestroyed && !isFinishing) {
                    logInfo("[REINIT] Rebuilding CarlinkManager with fresh metrics", tag = "MAIN")
                    initializeCarlinkManager(previousPhone)
                    logInfo("[REINIT] Complete", tag = "MAIN")
                }
                pendingReinitRunnable = null
            }
        pendingReinitRunnable = reinitRunnable
        mainHandler.postDelayed(reinitRunnable, 200)
    }

    private fun requestMicrophonePermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED
        ) {
            logInfo("Microphone permission already granted", tag = "MAIN")
            requestSpeedPermission()
        } else {
            logInfo("Requesting microphone permission", tag = "MAIN")
            PermissionPrompt.ask(micPermissionLauncher, Manifest.permission.RECORD_AUDIO)
        }
    }

    /**
     * [VehicleData]'s one runtime permission, then the readings either way: the outside temperature
     * needs no prompt. Off automotive there is no car to ask.
     */
    private fun requestSpeedPermission() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE)) {
            requestLocationPermission()
            return
        }
        if (ContextCompat.checkSelfPermission(this, VehicleData.SPEED_PERMISSION) == PackageManager.PERMISSION_GRANTED) {
            VehicleData.start(applicationContext)
            requestLocationPermission()
        } else {
            logInfo("Requesting vehicle speed permission", tag = "MAIN")
            PermissionPrompt.ask(speedPermissionLauncher, VehicleData.SPEED_PERMISSION)
        }
    }

    /** Car GPS's permission ([locationPermissionLauncher]), when the setting is on and it isn't granted. */
    private fun requestLocationPermission() {
        if (!VehicleStore.get(this).carGps.value || CarGpsFeed.permitted(this)) return
        logInfo("Requesting the location permission for Car GPS", tag = "MAIN")
        PermissionPrompt.ask(locationPermissionLauncher, arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    /**
     * Applies the active [DisplayMode] to the window: hide the bars it hides, show the ones it
     * keeps, draw edge-to-edge into the cutout, and reveal hidden bars transiently on swipe. The
     * window stays edge-to-edge in every mode; a visible bar is kept OUT of the video by the
     * content area the profile derives (`barInsets`), not by letting the decor fit it — that keeps
     * the surface, the pushed config and the touch basis one rectangle.
     */
    private fun applyDisplayMode() = applyDisplayModeTo(window)

    /** [214] The same bar/cutout setup for another window — CarAppActivity's while it holds the front. */
    private fun applyDisplayModeTo(window: Window) {
        val windowInsetsController = WindowCompat.getInsetsController(window, window.decorView)
        val lp = window.attributes
        // Draw edge-to-edge into the cutout (gminfo3.7 has none, so this is a no-op there).
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        window.attributes = lp
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val hidden = appliedDisplayMode.hiddenBarTypes
        val shown = appliedDisplayMode.visibleBarTypes
        if (shown != 0) windowInsetsController.show(shown)
        if (hidden != 0) windowInsetsController.hide(hidden)
        windowInsetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        logInfo("[DISPLAY] Applied display mode ${appliedDisplayMode.name}", tag = "MAIN")
    }

    /**
     * Registers the USB attach/detach BroadcastReceiver.
     *
     * This enables immediate detection of physical adapter removal,
     * providing faster recovery than waiting for USB transfer errors.
     */
    private fun registerUsbDetachReceiver() {
        // ATTACHED too: with the bridge installed the platform gives the attach INTENT to the bridge,
        // so this broadcast is the only way Carlink learns the adapter is back after a reboot or replug.
        val filter =
            IntentFilter(UsbManager.ACTION_USB_DEVICE_DETACHED).apply {
                addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(usbDetachReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(usbDetachReceiver, filter)
        }
        logInfo("[USB_DETACH] Registered USB detachment receiver", tag = "MAIN")
    }

    /**
     * Unregisters the USB detachment BroadcastReceiver.
     */
    private fun unregisterUsbDetachReceiver() {
        try {
            unregisterReceiver(usbDetachReceiver)
            logInfo("[USB_DETACH] Unregistered USB detachment receiver", tag = "MAIN")
        } catch (e: IllegalArgumentException) {
            // Receiver was not registered or already unregistered
            logWarn("[USB_DETACH] Receiver already unregistered: ${e.message}", tag = "MAIN")
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Carlink cluster/HUD navigation — the Templates Host binding chain, ported from Carlink2.
    // CarAppActivity (hidden, own task) is what makes the host bind our navigation CarAppService; the
    // service then publishes the Trip the cluster and HUD render. The host rebinds per session, so
    // the chain is restarted on every phone connect.
    // ---------------------------------------------------------------------------------------------

    private var clusterConnectCount = 0

    // When Carlink last finished the cluster task, and its rebinds after the car ended the session.
    private var clusterTeardownAtMs = 0L
    private val clusterRebind = ClusterRebind()
    private val clusterLost: () -> Unit = { Handler(Looper.getMainLooper()).post(::onClusterLost) }

    // A launch or bring-back held while a system prompt was over this activity ([promptShowing]).
    private var heldClusterLaunch = false
    private var heldBringBack = false

    /**
     * Run what [promptShowing] held, once the prompt has closed: the launch first (it schedules
     * its own bring-back), otherwise just the bring-back. Main thread.
     */
    private fun releaseHeldClusterSteps() {
        if (isDestroyed || isFinishing) return
        when {
            heldClusterLaunch -> {
                heldClusterLaunch = false
                heldBringBack = false
                logInfo("[CLUSTER] prompt closed — launching the held CarAppActivity", tag = "MAIN")
                launchCarAppActivity()
            }
            heldBringBack -> {
                heldBringBack = false
                logInfo("[CLUSTER] prompt closed — bringing MainActivity back", tag = "MAIN")
                bringMainActivityBack()
            }
        }
    }

    private fun bringMainActivityBack() {
        val bringBack =
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_NO_ANIMATION
            }
        startActivity(bringBack)
        logInfo("[CLUSTER] Brought MainActivity back to foreground", tag = "MAIN")
    }

    /**
     * The system prompt a cluster step would cover, or null: the USB permission prompt ([UsbPermissionPrompt]), or a
     * runtime permission dialog ([PermissionPrompt]) while it is over this activity. A dialog still waiting while this
     * activity is resumed is already behind it, so it holds nothing.
     */
    private fun promptShowing(): String? =
        when {
            UsbPermissionPrompt.isOpen -> "USB permission prompt"
            PermissionPrompt.isOpen && !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) -> "permission dialog"
            else -> null
        }

    /**
     * Launch the hidden CarAppActivity; retried after 4 s if a previous session is still alive.
     *
     * Held while a system prompt is up ([promptShowing]), and so is the bring-back after it: either one put over the
     * USB dialog paused it and left the whole screen ignoring touches (emulator, 2026-10-20), and the bring-back buried
     * a permission dialog under MainActivity, unanswerable (Mac bench, 11 Nov). Both run once the prompt closes
     * ([releaseHeldClusterSteps]).
     */
    private fun launchCarAppActivity() {
        val prompt = promptShowing()
        if (prompt != null) {
            if (!heldClusterLaunch) logInfo("[CLUSTER] $prompt open — holding the CarAppActivity launch", tag = "MAIN")
            heldClusterLaunch = true
            return
        }
        if (ClusterBindingState.sessionAlive) {
            logInfo("[CLUSTER] Cluster session still alive — will retry after teardown", tag = "MAIN")
            Handler(Looper.getMainLooper()).postDelayed({
                if (!isDestroyed && !isFinishing && !ClusterBindingState.sessionAlive) {
                    logInfo("[CLUSTER] Old session torn down — retrying launch", tag = "MAIN")
                    launchCarAppActivity()
                }
            }, CLUSTER_RETRY_MS)
            return
        }
        try {
            val intent =
                Intent().apply {
                    setClassName(this@MainActivity, CAR_APP_ACTIVITY)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION
                }
            startActivity(intent)
            logInfo("[CLUSTER] Launched CarAppActivity for Templates Host binding", tag = "MAIN")
            // It only needs the front for the handshake; bring this activity back after ~1 s.
            Handler(Looper.getMainLooper()).postDelayed({
                when {
                    isDestroyed || isFinishing -> Unit
                    promptShowing() != null -> {
                        logInfo("[CLUSTER] ${promptShowing()} open — holding the bring-back", tag = "MAIN")
                        heldBringBack = true
                    }
                    else -> bringMainActivityBack()
                }
            }, CLUSTER_BRING_BACK_MS)
        } catch (e: Exception) {
            logWarn("[CLUSTER] Failed to launch CarAppActivity: ${e.message}", tag = "MAIN")
        }
    }

    /**
     * [214] CarAppActivity is translucent and holds the front for about a second on every launch.
     * Give its window our bar setup, make it fully transparent and let touches pass through, so the
     * head unit shows no flash of bars or a dead frame.
     */
    private val carAppActivityWindow =
        object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                if (activity.javaClass.name != CAR_APP_ACTIVITY) return
                val w = activity.window
                applyDisplayModeTo(w)
                w.attributes = w.attributes.apply { alpha = 0f }
                w.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
                logInfo("[CLUSTER] CarAppActivity window: bars ${appliedDisplayMode.name}, invisible, touches pass through", tag = "MAIN")
            }

            override fun onActivityCreated(
                activity: Activity,
                savedInstanceState: Bundle?,
            ) = Unit

            override fun onActivityResumed(activity: Activity) = Unit

            override fun onActivityPaused(activity: Activity) = Unit

            override fun onActivityStopped(activity: Activity) = Unit

            override fun onActivitySaveInstanceState(
                activity: Activity,
                outState: Bundle,
            ) = Unit

            override fun onActivityDestroyed(activity: Activity) = Unit
        }

    /**
     * Settings › Close app: finish the hidden CarAppActivity's task as well as this one. finishAffinity()
     * alone ends only this task; the CarAppActivity task has its own affinity and a translucent theme,
     * so it was left in front of the launcher: the home screen showed through it, frozen, and every tap
     * landed on it until Home raised the launcher (reported 2026-10-22).
     */
    fun closeApp() {
        finishClusterTask()
        finishAffinity()
    }

    /** Finish CarAppActivity's task, if there is one. */
    private fun finishClusterTask() {
        clusterTeardownAtMs = SystemClock.elapsedRealtime()
        val am = getSystemService(ActivityManager::class.java)
        for (appTask in am.appTasks) {
            if (appTask.taskInfo?.baseActivity?.className == CAR_APP_ACTIVITY) {
                logInfo("[CLUSTER] Finishing CarAppActivity task (taskId=${appTask.taskInfo?.taskId})", tag = "MAIN")
                runCatching { appTask.finishAndRemoveTask() }
                break
            }
        }
    }

    /** Tear the binding chain down (finish CarAppActivity's task) and relaunch it after 2 s. */
    fun restartClusterBinding() {
        logWarn("[CLUSTER] restartClusterBinding() — tearing down and re-establishing binding chain", tag = "MAIN")
        finishClusterTask()
        // The task is gone, so any prior session is dead; clear the flag even if the host never
        // fired the session's destroy callback, or launchCarAppActivity() would keep deferring.
        ClusterBindingState.sessionAlive = false
        Handler(Looper.getMainLooper()).postDelayed({
            if (!isDestroyed && !isFinishing) {
                logInfo("[CLUSTER] Re-launching CarAppActivity after teardown", tag = "MAIN")
                launchCarAppActivity()
            }
        }, CLUSTER_RELAUNCH_MS)
    }

    /** The cluster session ended ([ClusterRebind]): rebind when the car ended it during a phone session. Main thread. */
    private fun onClusterLost() {
        if (isDestroyed || isFinishing) return
        val state = carlinkManager?.state
        val wanted =
            ClusterNavigation.isEnabled(this) &&
                (state == CarlinkManager.State.DEVICE_CONNECTED || state == CarlinkManager.State.STREAMING)
        when (clusterRebind.lost(SystemClock.elapsedRealtime(), clusterTeardownAtMs, wanted)) {
            ClusterRebind.Answer.OURS, ClusterRebind.Answer.NOT_NEEDED -> Unit
            ClusterRebind.Answer.REBIND -> {
                logWarn("[CLUSTER] the car ended the cluster session; rebinding (${clusterRebind.rebinds} in 5 min)", tag = "MAIN")
                restartClusterBinding()
            }
            ClusterRebind.Answer.GIVE_UP ->
                logWarn("[CLUSTER] the car ended the cluster session again; 3 rebinds in 5 min, left for Reconnect cluster", tag = "MAIN")
        }
    }

    /** Each phone connect gets a fresh host binding; a no-op while Cluster Navigation is off. */
    private fun onPhoneConnectedRefreshCluster() {
        if (!ClusterNavigation.isEnabled(this)) return
        clusterConnectCount++
        logInfo("[CLUSTER] Phone connect #$clusterConnectCount — refreshing cluster binding for a fresh session", tag = "MAIN")
        restartClusterBinding()
    }
}

/**
 * Root composable. [MainScreen] stays composed the whole time (its SurfaceView / HWC plane must
 * survive), and [SettingsScreen] slides in ON TOP of it — opened from the loading overlay's
 * Settings button or, mid-session, from CarPlay's OEM "Exit" icon (`requestUI`). Back closes the
 * overlay, first asking whether to reset the connection when a setting only a new connection
 * applies changed ([com.carlink.ui.SettingsExit]); closing over a live session also asks the
 * manager to recover the video (a keyframe, then a decoder rebuild only if frames still do not flow).
 */
@Composable
fun CarlinkApp(
    carlinkManager: CarlinkManager,
    session: SessionHooks = SessionHooks(),
    cluster: ClusterHooks = ClusterHooks(),
    /** Carlink2 [210]: whether the USB bridge is installed, and the connecting screen's Open Files button. */
    bridge: BridgeSetup = BridgeSetup(),
) {
    var showSettings by remember(carlinkManager) { mutableStateOf(false) }
    var connectionState by remember(carlinkManager) { mutableStateOf(CarlinkManager.State.DISCONNECTED) }
    var connectNotified by remember(carlinkManager) { mutableStateOf(false) }
    val exit = rememberSettingsExit(session.built)

    val closeSettings = {
        logInfo(
            "[UI_NAV] Closing SettingsScreen overlay (state=${carlinkManager.state}, frames=${carlinkManager.videoFramesRendered()})",
            tag = "UI",
        )
        showSettings = false
        // Same return path as carlink_native (flush + one keyframe request); see recoverVideoFromOverlay.
        carlinkManager.recoverVideoFromOverlay()
    }
    // A setting only a new connection applies, changed on this visit, asks before Settings closes.
    val requestClose = { if (!exit.holdForAnswer()) closeSettings() }
    val resetAndClose = {
        showSettings = false
        session.onResetToApply()
    }
    BackHandler(enabled = showSettings) { requestClose() }

    Box(modifier = Modifier.fillMaxSize()) {
        MainScreen(
            carlinkManager = carlinkManager,
            onNavigateToSettings = {
                carlinkManager.onSettingsOpened()
                exit.opened()
                showSettings = true
            },
            onStateChanged = {
                connectionState = it
                val connected = it == CarlinkManager.State.DEVICE_CONNECTED || it == CarlinkManager.State.STREAMING
                if (connected && !connectNotified) {
                    connectNotified = true
                    cluster.onPhoneConnected()
                } else if (it == CarlinkManager.State.DISCONNECTED) {
                    connectNotified = false
                }
            },
            bridge = bridge,
        )
        // Route A: the phone's video over CarPlay while parked; Settings still opens over it.
        VideoOverlay(carlinkManager.videoPlayback, carlinkManager.videoEngine)
        SettingsOverlay(
            visible = showSettings,
            carlinkManager = carlinkManager,
            connectionState = connectionState,
            actions =
                SettingsActions(
                    onNavigateBack = requestClose,
                    onDisplayModeSelected = session.onDisplayModeSelected,
                    onLayoutSelected = session.onLayoutSelected,
                    onApplyProjection = { exit.projectionSaved(session.onLayoutSelected(it)) },
                    onResetCluster = cluster.onResetCluster,
                ),
        )
        SettingsExitPrompt(exit, onReset = resetAndClose, onLater = closeSettings)
    }
}

/**
 * The settings that shape a session, for [CarlinkApp]: a display mode or layout chosen in Settings
 * ([onDisplayModeSelected], [onLayoutSelected]), the settings the session in use was [built] with,
 * and [onResetToApply], a new connection built from everything saved (Settings' exit prompt).
 */
data class SessionHooks(
    val onDisplayModeSelected: (DisplayMode) -> DisplayModeOutcome = { DisplayModeOutcome.APPLIED },
    val onLayoutSelected: (LayoutConfig) -> DisplayModeOutcome = { DisplayModeOutcome.APPLIED },
    val built: () -> SessionSettings? = { null },
    val onResetToApply: () -> Unit = {},
)

/**
 * Carlink's cluster/HUD navigation hooks for [CarlinkApp]: [onPhoneConnected] fires once per phone
 * connection (re-armed on disconnect) and refreshes the cluster binding; [onResetCluster] restarts it.
 */
data class ClusterHooks(
    val onPhoneConnected: () -> Unit = {},
    val onResetCluster: () -> Unit = {},
)

/**
 * The settings page over the projection: it slides in from the left edge and back out to it, its
 * frosted glass moving with it. The motion is one progress value the page reads in its layer phase.
 *
 * The page is composed once and then kept, parked off the left edge while closed. Building it
 * (decoding and blurring the glass, laying out every row) is the expensive part, and a slide that
 * starts on that work drops its first frames; now opening only moves an image that is already
 * drawn. While closed the page stops polling, ignores Back, hides from accessibility and drops any
 * open dialog ([com.carlink.ui.components.LocalSettingsVisible]).
 *
 * Each slide logs its frame timing to the trail (`[SETTINGS_ANIM]`), so Save Logs shows whether a
 * slide on the head unit dropped frames and where.
 */
@Composable
private fun SettingsOverlay(
    visible: Boolean,
    carlinkManager: CarlinkManager,
    connectionState: CarlinkManager.State,
    actions: SettingsActions,
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        val target = if (visible) 1f else 0f
        if (progress.value == target) return@LaunchedEffect
        val spec =
            if (visible) {
                tween<Float>(SettingsSlideIn.ENTER_MS, easing = SettingsSlideIn.ENTER_EASING)
            } else {
                tween(SettingsSlideIn.EXIT_MS, easing = SettingsSlideIn.EXIT_EASING)
            }
        val frames = SettingsSlideIn.measureFrames { progress.animateTo(target, spec) }
        logInfo("[SETTINGS_ANIM] ${if (visible) "open" else "close"}: $frames", tag = "UI")
    }
    val arrival = remember(progress) { { progress.value } }
    CompositionLocalProvider(LocalSettingsArrival provides arrival) {
        SettingsScreen(
            carlinkManager = carlinkManager,
            connectionState = connectionState,
            actions = actions,
            visible = visible,
        )
    }
}

/** Build HU_VIEWAREA_INFO (24 bytes): [screen_w, screen_h, view_w, view_h, originX, originY] */
private fun buildViewAreaData(
    width: Int,
    height: Int,
): ByteArray =
    ByteBuffer
        .allocate(24)
        .order(ByteOrder.LITTLE_ENDIAN)
        .putInt(width)
        .putInt(height) // screen dims
        .putInt(width)
        .putInt(height) // viewarea dims (same)
        .putInt(0)
        .putInt(0) // origin
        .array()

/** Build HU_SAFEAREA_INFO (20 bytes): [safe_w, safe_h, originX, originY, drawOutside] */
private fun buildSafeAreaData(panel: com.carlink.util.PanelGeometry): ByteArray =
    ByteBuffer
        .allocate(20)
        .order(ByteOrder.LITTLE_ENDIAN)
        .putInt(panel.safe.width)
        .putInt(panel.safe.height)
        .putInt(panel.safe.x)
        .putInt(panel.safe.y)
        .putInt(if (panel.drawUiOutsideSafeArea) 1 else 0)
        .array()

@Composable
private fun ProjectionRecovery(
    manager: CarlinkManager,
    restore: () -> Unit,
) {
    LaunchedEffect(manager) {
        manager.projectionFailed.collect { failed -> if (failed) restore() }
    }
}
