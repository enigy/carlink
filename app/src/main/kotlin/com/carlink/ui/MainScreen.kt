// Modifications by jrs04d (Carlink 4.05 contribution)
package com.carlink.ui

import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.carlink.BuildConfig
import com.carlink.CarlinkManager
import com.carlink.R
import com.carlink.av.PictureWatch
import com.carlink.link.BridgePanel
import com.carlink.logging.logDebug
import com.carlink.logging.logInfo
import com.carlink.protocol.MessageSerializer
import com.carlink.protocol.MultiTouchAction
import com.carlink.protocol.PhoneType
import com.carlink.ui.adaptive.asWindowInsets
import com.carlink.ui.components.BoxStatusLine
import com.carlink.ui.components.BridgeNotStartingPanel
import com.carlink.ui.components.BridgeSetupPanel
import com.carlink.ui.components.CarlinkDialog
import com.carlink.ui.components.ConversionPanelOr
import com.carlink.ui.components.EtherealLogo
import com.carlink.ui.components.ForestFogEffect
import com.carlink.ui.components.HandedOverPanel
import com.carlink.ui.components.InstallPanelOr
import com.carlink.ui.components.LoadingStatusView
import com.carlink.ui.components.LoadingSteps
import com.carlink.ui.components.NO_BACKGROUND_BRUSH
import com.carlink.ui.components.PhoneSetupPanelOr
import com.carlink.ui.components.UpdatePanelOr
import com.carlink.ui.components.VideoSurface
import com.carlink.ui.components.VideoSurfaceState
import com.carlink.ui.components.rememberScene
import com.carlink.ui.components.rememberVideoSurfaceState
import com.carlink.ui.pane.SplitPane
import com.carlink.ui.settings.BackgroundLogoConfig
import com.carlink.ui.settings.BackgroundLogoStore
import com.carlink.ui.settings.LoadingAppearanceStore
import com.carlink.ui.settings.Mark
import com.carlink.ui.settings.ResetConnectionDialog
import com.carlink.ui.settings.importedImage
import com.carlink.ui.theme.AutomotiveDimens
import com.carlink.usb.BridgeAccessHub
import com.carlink.usb.CarlinkBridge
import com.carlink.util.EdgeInsets
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Session-scoped UI state, one instance per [CarlinkManager] (a Reset Device rebuild replaces the
 * manager and therefore this too, so stale callbacks / touch state from the old manager can never
 * leak into the new session).
 */
@Stable
private class SessionUiState {
    var connectionState by mutableStateOf(CarlinkManager.State.DISCONNECTED)
    var statusText by mutableStateOf("Connect Adapter")

    /** Container (content-area) dimensions, used for the adapter OPEN / declared-panel resolution. */
    var containerSize by mutableStateOf(IntSize.Zero)

    /** Set once initialize() has run with a real surface + size; gates the one-shot start effect. */
    var initializedForStart by mutableStateOf(false)

    /** The phone's first frame drawn ([CarlinkManager.picture], collected in [SessionEffects]), or null while there is none. */
    var picture by mutableStateOf<PictureWatch.FirstFrame?>(null)

    /** The picture watchdog fell back for this wait ([CarlinkManager.pictureFallback]): 3.20's rule lifts the screen. */
    var fellBack by mutableStateOf(false)

    /** The wireless pairing code awaiting Pair / Cancel (CT_PAIRING_CODE), or null. */
    var pairingCode by mutableStateOf<String?>(null)

    /** Start from where [manager] stands: its state, status line, picture and any pairing code awaiting an answer. */
    fun seededFrom(manager: CarlinkManager): SessionUiState =
        apply {
            connectionState = manager.state
            manager.statusText.takeIf { it.isNotEmpty() }?.let { statusText = it }
            picture = manager.picture.value
            fellBack = manager.pictureFallback.value
            pairingCode = manager.pairingCode
        }

    /**
     * carlink_native hid its loading overlay (and forwarded touch) from the FIRST VIDEO FRAME, which
     * was its STREAMING edge. OCBM stamps STREAMING on the first media metadata instead, so the same
     * behaviour goes by the frame itself: the phone's first frame drawn, in a session that is up
     * ([LoadingLift]). The manager hands it over as it is drawn, not polled. Its picture watchdog's
     * last resort brings back 3.20's rule ([fellBack]).
     */
    val projecting: Boolean
        get() = LoadingLift.lifted(connectionState, picture != null, fellBack)

    // Plain fields, not snapshot state: only the touch handler reads/mutates them on the UI thread.
    var lastTouchTime = 0L
    val activeTouches = mutableMapOf<Int, TouchPoint>()
}

/**
 * Main projection screen: the CarPlay video (SurfaceView / HWC overlay) with touch forwarding,
 * and — while no session is streaming — the loading overlay (logo, spinner, status line) with the
 * Settings / Reset Device buttons, exactly the carlink_native main page. During a live session the
 * OEM "Exit" icon in CarPlay (`requestUI`) opens Settings via [onNavigateToSettings].
 *
 * The video surface is laid out to the DECLARED PANEL the session was built for
 * ([CarlinkManager.displayProfile]`.surfaceInsets` off the edge-to-edge window: the visible bars
 * plus the parity pixel): the same rectangle that went out in CT_SUBSCRIBE and that the decoder is
 * sized to, so touch — normalised over the surface — lands where iOS drew.
 */
@Composable
fun MainScreen(
    carlinkManager: CarlinkManager,
    onNavigateToSettings: () -> Unit,
    onStateChanged: (CarlinkManager.State) -> Unit = {},
    bridge: BridgeSetup = BridgeSetup(),
) {
    // Seeded from the manager: after a rebuild the activity adopts a live session (com.carlink.SessionKeeper), and its
    // new screen must not show it as disconnected until the manager's next change.
    val ui = remember(carlinkManager) { SessionUiState().seededFrom(carlinkManager) }
    val surfaceState = rememberVideoSurfaceState()
    val scope = rememberCoroutineScope()
    var showResetConfirm by remember(carlinkManager) { mutableStateOf(false) }
    SessionEffects(carlinkManager, ui, surfaceState, onNavigateToSettings, onStateChanged)
    PictureForLedger(carlinkManager, ui)

    // The surface rect comes from the SAME profile the config was built from — the bars the
    // session's display mode keeps visible plus the parity pixel — not from the live Compose
    // insets, which flip with transient bar reveals and would move the surface out from under
    // the pushed geometry. The safe area (cutout / waterfall / corners) only pads the buttons.
    val profile = carlinkManager.displayProfile
    val surfaceInsets = profile?.surfaceInsets ?: EdgeInsets.NONE
    val safeAreaInsets = profile?.safeAreaInsets ?: EdgeInsets.NONE

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        ProjectionSurface(
            carlinkManager,
            ui,
            surfaceState,
            Modifier.fillMaxSize().windowInsetsPadding(surfaceInsets.asWindowInsets()).clipToBounds(),
        )
        // The split layout's pane, over the part of the frame CarPlay leaves free; same rectangle as
        // the surface so its fraction of the frame is the pane's fraction of the screen.
        if (ui.projecting) {
            SplitPane(carlinkManager, Modifier.fillMaxSize().windowInsetsPadding(surfaceInsets.asWindowInsets()))
        }
        // The loading screen fades out over about a second as CarPlay starts streaming, not a hard cut (Scott, 15 Nov),
        // and is back at once when the session ends. Its buttons go at once: no tap lands on one as it fades.
        val animate = LoadingAppearanceStore.get(LocalContext.current).state.animate
        AnimatedVisibility(visible = !ui.projecting, enter = EnterTransition.None, exit = if (animate) fadeOut(tween(LOADING_FADE_MS)) else ExitTransition.None) {
            LoadingOverlay(carlinkManager, ui.statusText, bridge)
        }
        if (!ui.projecting) {
            TopActions(
                onNavigateToSettings = onNavigateToSettings,
                onResetConnection = { showResetConfirm = true },
                modifier =
                    Modifier
                        .align(Alignment.TopStart)
                        .windowInsetsPadding(WindowInsets.safeDrawing.union(safeAreaInsets.asWindowInsets()))
                        .padding(24.dp),
            )
        }
    }

    // Reset Device = the SAME clean-slate reset as Settings ▸ Reset Connection, same confirmation.
    if (showResetConfirm) {
        ResetConnectionDialog(
            onConfirm = {
                logInfo("[UI_ACTION] Reset Device confirmed", tag = "UI")
                showResetConfirm = false
                scope.launch { carlinkManager.cleanSlateReset() }
            },
            onDismiss = { showResetConfirm = false },
        )
    }

    // The box published an SSP Numeric-Comparison code: the user must confirm on BOTH ends.
    ui.pairingCode?.let { code ->
        PairingCodeDialog(
            code = code,
            onAnswer = { accept ->
                logInfo("[UI_ACTION] Pairing ${if (accept) "PAIR" else "CANCEL"} for code $code", tag = "UI")
                carlinkManager.answerPairing(accept)
            },
        )
    }
}

/**
 * Wireless pairing prompt. The code is matched against the one on the iPhone; Pair sends
 * `CT_PAIR_CONFIRM 1`, Cancel `CT_PAIR_CONFIRM 0`. Not dismissable by scrim/back: an unanswered
 * prompt is cancelled by the box itself after ~55 s, and a stray tap must not be read as either.
 */
@Composable
private fun PairingCodeDialog(
    code: String,
    onAnswer: (Boolean) -> Unit,
) {
    CarlinkDialog(
        title = "Pair with iPhone?",
        text = "Confirm that this code matches the one shown on the iPhone.",
        confirmLabel = "Pair",
        onConfirm = { onAnswer(true) },
        onDismiss = { onAnswer(false) },
        icon = Icons.Default.Link,
        dismissible = false,
    ) {
        Text(
            text = code.chunked((code.length + 1) / 2).joinToString(" "),
            style = MaterialTheme.typography.displayMedium,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
        )
    }
}

/** The effects that bind the manager to the surface: init, one-shot start, night mode, state fan-out. */
@Composable
private fun SessionEffects(
    carlinkManager: CarlinkManager,
    ui: SessionUiState,
    surfaceState: VideoSurfaceState,
    onNavigateToSettings: () -> Unit,
    onStateChanged: (CarlinkManager.State) -> Unit,
) {
    // The callback object below is registered once per surface/size; read the latest lambdas
    // through rememberUpdatedState so a recomposed caller never leaves a stale capture inside it.
    val navigate by rememberUpdatedState(onNavigateToSettings)
    val stateSink by rememberUpdatedState(onStateChanged)

    LaunchedEffect(ui.connectionState) {
        logInfo("[UI_STATE] MainScreen connection state: ${ui.connectionState}", tag = "UI")
        stateSink(ui.connectionState)
    }

    // The phone's first frame, as the manager hands it over from the renderer's thread: the loading screen lifts on it in
    // DEVICE_CONNECTED or STREAMING alike, and never on STREAMING without one. It goes null at the next session, the next
    // phone's key and the phone leaving, so the last frozen frame never lifts it (2026-10-22).
    LaunchedEffect(carlinkManager) { carlinkManager.picture.collect { ui.picture = it } }
    LaunchedEffect(carlinkManager) { carlinkManager.pictureFallback.collect { ui.fellBack = it } }

    // Touch reaches CarPlay only while projecting: pointers held as it stops would come back as phantom MOVEs.
    LaunchedEffect(ui.projecting) {
        if (ui.projecting && ui.picture != null) {
            logInfo("[UI_STATE] The phone's first frame is on screen — lifting the loading screen (${ui.connectionState})", tag = "UI")
        } else if (ui.projecting) {
            logInfo("[UI_STATE] No frame, the watchdog's fallback — lifting the loading screen at STREAMING, as 3.20 did", tag = "UI")
        } else {
            ui.activeTouches.clear()
        }
    }

    // Forward the AAOS day/night state to CarPlay, whose own UI takes its look from it: as the phone's picture comes (as
    // carlink_native did at its STREAMING, which was the first frame; OCBM's STREAMING, the phone's first media, comes a
    // second or more later, and a session can sit without it, live-verified 2026-09-25), again at STREAMING as before, and
    // on every theme flip (MainActivity handles the uiMode config change without recreating).
    val darkTheme = isSystemInDarkTheme()
    val streaming = ui.connectionState == CarlinkManager.State.STREAMING
    val appearance by carlinkManager.appearance.flow.collectAsState()
    LaunchedEffect(carlinkManager, darkTheme, appearance, ui.projecting, streaming) {
        if (ui.projecting || streaming) carlinkManager.applyAppearance(darkTheme, appearance)
    }

    // Surface init for the adapter — uses container (content-area) dimensions. Idempotent across
    // Surface recreations; start() runs once per manager (the decoupled effect below).
    LaunchedEffect(surfaceState.surface, ui.containerSize) {
        val surface = surfaceState.surface ?: return@LaunchedEffect
        val size = ui.containerSize
        if (size.width <= 0 || size.height <= 0) return@LaunchedEffect
        val adapterWidth = size.width and 1.inv()
        val adapterHeight = size.height and 1.inv()
        logInfo(
            "[CARLINK_RESOLUTION] Container size: ${adapterWidth}x$adapterHeight (surface: ${surfaceState.width}x${surfaceState.height})",
            tag = "UI",
        )
        carlinkManager.initialize(
            surface = surface,
            surfaceWidth = adapterWidth,
            surfaceHeight = adapterHeight,
            callback =
                object : CarlinkManager.Callback {
                    override fun onStateChanged(state: CarlinkManager.State) {
                        ui.connectionState = state
                    }

                    override fun onStatusTextChanged(text: String) {
                        ui.statusText = text
                    }

                    override fun onHostUIPressed() {
                        // OEM "Exit" icon pressed in CarPlay → open Settings over the live video.
                        logInfo("[UI_NAV] Host UI requested — opening Settings", tag = "UI")
                        navigate()
                    }

                    override fun onPhoneTypeChanged(phoneType: PhoneType) {
                        logInfo("[UI_SURFACE] Phone type changed: $phoneType", tag = "UI")
                    }

                    override fun onPairingCodeChanged(code: String?) {
                        ui.pairingCode = code
                    }

                    override fun onPhoneLeft() {
                        logInfo("[UI_STATE] Phone left — the last frame is covered until the next session draws one", tag = "UI")
                        // Touch stops with the picture; pointers it never saw lift must not resurface.
                        ui.activeTouches.clear()
                    }
                },
        )
        ui.initializedForStart = true
    }

    // One-shot start per manager, DECOUPLED from the surface/size effect above: a surface swap or
    // late layout pass mid-connect must not cancel start(), and surface/size churn can't cancel
    // this effect because it is keyed only on the manager. Only from DISCONNECTED: a manager the
    // activity adopted after a rebuild is already live, and start() restarts a live client, which
    // ended the very session the rebuild kept (the Mac's 10 Nov bench, 2/2).
    LaunchedEffect(carlinkManager) {
        snapshotFlow { ui.initializedForStart }.first { it }
        carlinkManager.startIfDisconnected("the screen is up")
    }
}

/**
 * The connect ledger's "first video frame on screen" ([CarlinkManager.pictureShown]): the moment the loading screen starts
 * to lift ([SessionUiState.projecting]) over the phone's first frame, so never before the decoder handed it to the surface
 * (the later of the two is kept all the same). It hands the ledger that frame's video in and decoder ready too. After the
 * watchdog's fallback lifted it with no frame, the picture is the frame when it comes. It only watches; the lift is
 * [LoadingLift]'s.
 */
@Composable
private fun PictureForLedger(
    carlinkManager: CarlinkManager,
    ui: SessionUiState,
) {
    val projecting = ui.projecting
    val frame = ui.picture
    LaunchedEffect(carlinkManager, projecting, frame) {
        if (!projecting || frame == null) return@LaunchedEffect
        carlinkManager.pictureShown(maxOf(SystemClock.elapsedRealtime(), frame.drawnAtMs), frame)
    }
}

/** The SurfaceView, keyed on the manager so a rebuild inflates a fresh one (and a fresh HWC plane). */
@Composable
private fun ProjectionSurface(
    carlinkManager: CarlinkManager,
    ui: SessionUiState,
    surfaceState: VideoSurfaceState,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    BoxWithConstraints(modifier = modifier) {
        // Track the content area for the adapter OPEN resolution.
        val containerPx = with(density) { IntSize(maxWidth.roundToPx(), maxHeight.roundToPx()) }
        LaunchedEffect(containerPx) {
            if (containerPx.width > 0 && containerPx.height > 0) ui.containerSize = containerPx
        }
        key(carlinkManager) {
            VideoSurface(
                modifier = Modifier.fillMaxSize(),
                onSurfaceAvailable = { surface, width, height ->
                    logInfo("[UI_SURFACE] Surface available: ${width}x$height", tag = "UI")
                    surfaceState.onSurfaceAvailable(surface, width, height)
                },
                onSurfaceDestroyed = {
                    logInfo("[UI_SURFACE] Surface destroyed", tag = "UI")
                    surfaceState.onSurfaceDestroyed()
                    carlinkManager.onSurfaceDestroyed()
                },
                onSurfaceSizeChanged = { width, height ->
                    logInfo("[UI_SURFACE] Surface size changed: ${width}x$height", tag = "UI")
                    surfaceState.onSurfaceSizeChanged(width, height)
                },
                onTouchEvent = { event ->
                    // Read state through the holder — this lambda is captured once in the
                    // AndroidView factory; a pre-computed val would snapshot DISCONNECTED forever.
                    if (ui.projecting) {
                        if (BuildConfig.DEBUG) {
                            val now = System.currentTimeMillis()
                            if (now - ui.lastTouchTime > 1000) {
                                logDebug(
                                    "[UI_TOUCH] touch: action=${event.actionMasked}, pointers=${event.pointerCount}" +
                                        ", surface=${surfaceState.width}x${surfaceState.height}" +
                                        ", container=${ui.containerSize.width}x${ui.containerSize.height}",
                                    tag = "UI",
                                )
                                ui.lastTouchTime = now
                            }
                        }
                        handleTouchEvent(
                            event,
                            ui.activeTouches,
                            carlinkManager,
                            surfaceState.width,
                            surfaceState.height,
                            ui.containerSize.width,
                            ui.containerSize.height,
                        )
                        // A lift on CarPlay's Dock tells the pane the driver left the app in front.
                        if (event.actionMasked == MotionEvent.ACTION_UP && surfaceState.width > 0 && surfaceState.height > 0) {
                            carlinkManager.onCarPlayTap(event.x / surfaceState.width, event.y / surfaceState.height)
                        }
                    }
                    true
                },
            )
        }
    }
}

/**
 * The connecting screen, from Carlink2: the chosen scene (Settings → Display → Loading screen),
 * drifting fog over the forest of the GMC and Chevrolet scenes only, the logo, and the status folded
 * into three ethereal steps with a plain action line when the driver has to do something. The box's own status line sits at the
 * bottom edge, dimmed, for the bench. Shown while no session streams.
 */
@Composable
private fun LoadingOverlay(
    carlinkManager: CarlinkManager,
    statusText: String,
    bridge: BridgeSetup,
) {
    val context = LocalContext.current
    val backgroundLogo by BackgroundLogoStore.get(context).flow.collectAsState()
    var projectionMode by remember(carlinkManager) { mutableStateOf(carlinkManager.projectionMode) }
    DisposableEffect(carlinkManager) {
        // Fires on every CT_PROJ_MODE / CT_BOX_HEALTH change, on the main thread.
        val l = CarlinkManager.BoxStatusListener { projectionMode = carlinkManager.projectionMode }
        carlinkManager.addBoxStatusListener(l)
        onDispose { carlinkManager.removeBoxStatusListener(l) }
    }
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        // ContentScale.Crop fills the panel and centre-crops the overflow (the scene is ~2.49:1,
        // so almost nothing is cropped) — no stretching. Same scene for both logos.
        // Decoded at panel width off the main thread (the photo scenes ship as large originals). The
        // gradient underneath is "No background", and covers a photo's first frames while it decodes.
        val panelWidth = LocalWindowInfo.current.containerSize.width
        val options = LoadingAppearanceStore.get(context).state
        val scene =
            if (backgroundLogo == BackgroundLogoConfig.IMPORTED) {
                importedImage(false, panelWidth)
            } else {
                rememberScene(backgroundLogo.drawableRes, panelWidth.coerceAtLeast(1))
            }
        Box(modifier = Modifier.fillMaxSize().background(NO_BACKGROUND_BRUSH))
        if (scene != null) {
            Image(
                bitmap = scene,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (options.light.alpha < 1f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 1f - options.light.alpha)))
        if (backgroundLogo.showsFog && options.animate) ForestFogEffect()
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            // Half an inch below dead-centre, so the icon and words sit lower over the scene.
            modifier = Modifier.offset(y = 80.dp),
        ) {
            LoadingLogo(options.mark, options.size.scale, options.animate)
            ConnectingWords(carlinkManager, statusText, bridge, projectionMode) { CarlinkBridge.openAppInfo(context) }
        }
        BoxStatusLine(
            carlinkManager,
            Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(bottom = 16.dp)
                .alpha(BOX_STATUS_ALPHA),
        )
    }
}

/**
 * Under the logo: what the driver can do about the bridge, or a panel (a stock adapter's conversion, the
 * adapter's one-file install, pairing an iPhone), or else the status words.
 */
@Composable
private fun ConnectingWords(
    carlinkManager: CarlinkManager,
    statusText: String,
    bridge: BridgeSetup,
    projectionMode: Byte,
    onOpenAppInfo: () -> Boolean,
) {
    val access by BridgeAccessHub.state.collectAsState()
    val handedTo = access.handedToLabel
    // Once Wi-Fi or USB direct is chosen, nothing asks for the bridge (the Wi-Fi link plan's addendum 1); for USB (bridge
    // app) the panel comes once Android has refused Carlink the adapter itself (addendum 3).
    val wifiLink by carlinkManager.wifiLink.flow.collectAsState()
    val directUsb by carlinkManager.directUsb.collectAsState()
    when {
        // Carlink2 [210]/[211]: what the driver can do about the bridge, in place of the words.
        BridgePanel.shows(bridge.installed, wifiLink.link, directUsb) -> BridgeSetupPanel(onOpenFiles = bridge.onOpenFiles)
        statusText.startsWith(BRIDGE_TROUBLE_PREFIX) -> BridgeNotStartingPanel(onOpenAppInfo = onOpenAppInfo)
        // Bridge API 6: another app has the adapter; Take back works while driving.
        handedTo != null ->
            HandedOverPanel(handedTo) {
                logInfo("[UI_ACTION] Take back the adapter (connecting screen)", tag = "UI")
                carlinkManager.takeBackAdapter()
            }
        // A stock adapter's conversion, then an adapter update in flight or just ended, then the adapter's
        // one-file install (its trial and way back), then pairing an iPhone, before the words; the adapter's own
        // projection mode starts the last step: it flips to WIRELESS_CP/WIRED_CP when CarPlay really begins,
        // ahead of "Phone connected".
        else ->
            ConversionPanelOr(carlinkManager) {
                UpdatePanelOr(carlinkManager) {
                    InstallPanelOr(carlinkManager) {
                        PhoneSetupPanelOr(carlinkManager) {
                            LoadingStatusView(
                                statusText = statusText,
                                phoneConnected = LoadingSteps.projectionStarting(projectionMode),
                            )
                        }
                    }
                }
            }
    }
}

/** How long the loading screen takes to fade out as CarPlay starts streaming. */
private const val LOADING_FADE_MS = 1_000

/** The box status line is for the bench, not the driver: present, but dimmed. */
private const val BOX_STATUS_ALPHA = 0.55f

/** Every bridge failure CarlinkManager reports starts this way ("USB bridge isn't responding", "… is out of date", "… could not open the adapter"). */
private const val BRIDGE_TROUBLE_PREFIX = "USB bridge"

/**
 * Carlink2 [210]: whether the USB bridge is installed, and the connecting screen's way to install it
 * (opens the head unit's Files app; returns false when none could be opened).
 */
data class BridgeSetup(
    val installed: Boolean = true,
    val onOpenFiles: () -> Boolean = { false },
)

/** Top-left "Settings" and "Reset Device" (full session rebuild) buttons of the loading overlay. */
@Composable
private fun TopActions(
    onNavigateToSettings: () -> Unit,
    onResetConnection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val contentPadding = PaddingValues(horizontal = AutomotiveDimens.ButtonPaddingHorizontal, vertical = AutomotiveDimens.ButtonPaddingVertical)
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        FilledTonalButton(
            onClick = onNavigateToSettings,
            modifier = Modifier.heightIn(min = AutomotiveDimens.ButtonMinHeight),
            contentPadding = contentPadding,
        ) {
            Icon(imageVector = Icons.Default.Settings, contentDescription = "Settings", modifier = Modifier.size(AutomotiveDimens.IconSize))
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = "Settings", style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        FilledTonalButton(
            onClick = onResetConnection,
            modifier = Modifier.heightIn(min = AutomotiveDimens.ButtonMinHeight),
            colors = ButtonDefaults.filledTonalButtonColors(containerColor = colorScheme.errorContainer, contentColor = colorScheme.onErrorContainer),
            contentPadding = contentPadding,
        ) {
            Icon(imageVector = Icons.Default.RestartAlt, contentDescription = "Reset Device", modifier = Modifier.size(AutomotiveDimens.IconSize))
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = "Reset Device", style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ==================== Touch forwarding ====================

/** In-memory per-pointer touch record (normalized 0..1 coords + last action) for deduping MOVE spam. */
private data class TouchPoint(
    val x: Float,
    val y: Float,
    val action: MultiTouchAction,
)

/**
 * Handle touch on the SurfaceView. CarPlay multitouch (type 0x17): normalize to 0..1 of the
 * SurfaceView. A deadband suppresses sub-pixel MOVE spam.
 */
private fun handleTouchEvent(
    event: MotionEvent,
    activeTouches: MutableMap<Int, TouchPoint>,
    carlinkManager: CarlinkManager,
    surfaceWidth: Int,
    surfaceHeight: Int,
    containerWidth: Int,
    containerHeight: Int,
) {
    if (surfaceWidth == 0 || surfaceHeight == 0 || containerWidth == 0 || containerHeight == 0) return

    // ACTION_CANCEL terminates ALL pointers of the gesture, not just actionIndex (which is
    // always 0 for CANCEL). Marking only one pointer UP left the rest in the map forever —
    // re-sent as phantom held fingers in every later frame until Reset Connection.
    if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
        if (activeTouches.isEmpty()) return
        val touchList =
            activeTouches.entries.map { entry ->
                MessageSerializer.TouchPoint(
                    x = entry.value.x,
                    y = entry.value.y,
                    action = MultiTouchAction.UP,
                    id = entry.key,
                )
            }
        activeTouches.clear()
        carlinkManager.sendMultiTouch(touchList)
        return
    }

    val pointerIndex = event.actionIndex
    val pointerId = event.getPointerId(pointerIndex)

    val action =
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> MultiTouchAction.DOWN
            MotionEvent.ACTION_MOVE -> MultiTouchAction.MOVE
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> MultiTouchAction.UP
            else -> return
        }

    // Clamp: MotionEvent coords legitimately go outside the view during drags that exit
    // the surface; out-of-range values (-0.01, 1.03) must not reach the wire.
    val x = (event.getX(pointerIndex) / surfaceWidth).coerceIn(0f, 1f)
    val y = (event.getY(pointerIndex) / surfaceHeight).coerceIn(0f, 1f)

    var changed = false
    when (action) {
        MultiTouchAction.DOWN -> {
            activeTouches[pointerId] = TouchPoint(x, y, action)
            changed = true
        }

        MultiTouchAction.MOVE -> {
            for (i in 0 until event.pointerCount) {
                val id = event.getPointerId(i)
                val px = (event.getX(i) / surfaceWidth).coerceIn(0f, 1f)
                val py = (event.getY(i) / surfaceHeight).coerceIn(0f, 1f)
                activeTouches[id]?.let { existing ->
                    // Deadband ≈ 0.3% of the normalized surface — suppresses sub-pixel MOVE spam.
                    val dx = kotlin.math.abs(existing.x - px) * 1000
                    val dy = kotlin.math.abs(existing.y - py) * 1000
                    if (dx > 3 || dy > 3) {
                        activeTouches[id] = TouchPoint(px, py, MultiTouchAction.MOVE)
                        changed = true
                    }
                }
            }
        }

        MultiTouchAction.UP -> {
            // Only announce UP for pointers we actually announced DOWN for — a pointer
            // whose DOWN was swallowed (zero-size guard, mid-gesture stream start) would
            // otherwise emit a spurious lone UP for an id the peer never saw.
            if (activeTouches.containsKey(pointerId)) {
                activeTouches[pointerId] = TouchPoint(x, y, action)
                changed = true
            }
        }

        else -> {}
    }

    // Send only when something actually changed. Before, a MOVE where no pointer beat the
    // deadband still re-sent identical coordinates at input rate (the deadband saved
    // nothing on the USB path), and a MOVE with an empty map (DOWN swallowed by the
    // zero-size guard) emitted an empty 0x17 frame.
    if (!changed || activeTouches.isEmpty()) return

    val touchList =
        activeTouches.entries.map { entry ->
            MessageSerializer.TouchPoint(
                x = entry.value.x,
                y = entry.value.y,
                action = entry.value.action,
                id = entry.key,
            )
        }

    carlinkManager.sendMultiTouch(touchList)
    activeTouches.entries.removeIf { it.value.action == MultiTouchAction.UP }
    // DOWN is an edge event: demote to MOVE after its first send so a stationary finger
    // in a multi-touch gesture is not re-announced as a fresh DOWN dozens of times/sec.
    for (entry in activeTouches.entries) {
        if (entry.value.action == MultiTouchAction.DOWN) {
            entry.setValue(entry.value.copy(action = MultiTouchAction.MOVE))
        }
    }
}

@Composable
private fun LoadingLogo(
    mark: Mark,
    scale: Float,
    animate: Boolean,
) {
    if (mark == Mark.NONE) return
    val custom = if (mark == Mark.CUSTOM) importedImage(true, 800) else null
    val bounds = Modifier.width(380.dp * scale).height(180.dp * scale)
    if (animate && mark == Mark.ORIGINAL) {
        EtherealLogo(bounds)
    } else if (custom == null) {
        Image(painterResource(R.mipmap.ic_launcher_foreground), "Carlink", bounds, contentScale = ContentScale.Fit)
    } else {
        Image(custom, "Custom logo", bounds, contentScale = ContentScale.Fit)
    }
    Spacer(modifier = Modifier.height(24.dp))
}
