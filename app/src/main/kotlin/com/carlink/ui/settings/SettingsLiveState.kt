package com.carlink.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.PhoneIphone
import androidx.compose.material.icons.filled.Usb
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import com.carlink.CarlinkManager
import com.carlink.cluster.ClusterNavigation
import com.carlink.logging.DriveLog
import com.carlink.logging.VerboseLogging
import com.carlink.usb.CarlinkBridge
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The merged settings screen's categories, in list order (owner, 24 Nov): Adapter and Bridge Config side by side,
 * then About, and Troubleshoot last.
 */
enum class SettingsCategory(
    val title: String,
    val icon: ImageVector,
) {
    PHONES("Phones", Icons.Default.PhoneIphone),
    DISPLAY("Display", Icons.Default.DesktopWindows),
    CLUSTER("Cluster & HUD", Icons.Default.Navigation),
    CALLS("Media and Calls", Icons.Default.Mic),
    VEHICLE("Vehicle", Icons.Default.DirectionsCar),
    ADAPTER("Adapter Config", Icons.Default.Memory),

    /**
     * Listed only while other apps' access is on (bridge API 6; Adapter Config › USB bridge). Under Adapter Config, not above it: the
     * switch that lists it is in Adapter Config, so turning it on adds a row below the one open, and the rows above stay put.
     */
    BRIDGE("Bridge Config", Icons.Default.Usb),
    ABOUT("About", Icons.Default.Info),
    TROUBLESHOOT("Troubleshoot", Icons.Default.Build),
    ;

    companion object {
        /** The list as Settings shows it: Bridge Config only while other apps' access is on ([bridgeOn]). */
        fun listed(bridgeOn: Boolean): List<SettingsCategory> = entries.filter { it != BRIDGE || bridgeOn }

        /** The pane to keep open: [selected], or Adapter once Bridge Config is no longer listed. */
        fun fallback(
            selected: SettingsCategory,
            bridgeOn: Boolean,
        ): SettingsCategory = if (selected == BRIDGE && !bridgeOn) ADAPTER else selected
    }
}

/**
 * What the category list and the panes read live while Settings is open. One holder so a change in
 * a pane (the cluster switch, a forgotten phone) shows in the list's summary at once.
 */
@Stable
internal class SettingsLiveState(
    clusterOn: Boolean,
    verboseLogs: Boolean,
) {
    var phone by mutableStateOf(PhoneSnapshot())
    var devices by mutableStateOf(emptyList<CarlinkManager.DeviceInfo>())
    var box by mutableStateOf(BoxSnapshot())
    var clusterOn by mutableStateOf(clusterOn)
    var verboseLogs by mutableStateOf(verboseLogs)

    /** Drive logging: on, the file it is writing, and why it writes nothing when it doesn't (from [com.carlink.logging.DriveLog]). */
    var driveLog by mutableStateOf(false)
    var driveLogFile by mutableStateOf<String?>(null)
    var driveLogTrouble by mutableStateOf<String?>(null)

    /** The box takes phone priority (CAP_PHONE_POLICY), and the auto-connect flag the app holds. */
    var policySupported by mutableStateOf(false)

    /** The name the driver picks on the iPhone: an OCBM adapter's own, from its latest MGMT_INFO ([CarlinkManager.adapterName]). */
    var adapterName by mutableStateOf("")

    /** The box switches phones (CAP_PHONE_SWITCH): Connect works while another phone projects over Wi-Fi. */
    var switchSupported by mutableStateOf(false)

    /** The box gates pairing behind a window (CAP_PAIR_WINDOW), and whether it says the window is open. */
    var pairWindowSupported by mutableStateOf(false)
    var pairWindowOpen by mutableStateOf(false)

    /** The adapter holds no paired phone, so it stays pairable without a window ([CarlinkManager.noPhoneBonded]). */
    var noPhoneBonded by mutableStateOf(false)

    /** Forget reaches the adapter: it is connected and its pairings are known ([CarlinkManager.canForget]). */
    var canForget by mutableStateOf(false)

    /** AAOS says the truck is moving: another iPhone's profile, copy and reset wait until parked. */
    var driving by mutableStateOf(false)

    /**
     * The truck is known to be parked ([CarlinkManager.isParked]): the adapter and bridge updates and Copy logs wait
     * for it, so a car whose state isn't known counts as moving.
     */
    var parked by mutableStateOf(false)

    /** The live session's adapter takes the Wi-Fi link (CAP_WIFI_LINK); null with no session to ask. */
    var wifiLinkSupported by mutableStateOf<Boolean?>(null)

    /** The live session's adapter lists the Wi-Fi networks it hears, for the hotspot picker; null with no session to ask. */
    var hotspotScanSupported by mutableStateOf<Boolean?>(null)

    /** A phone call is on ([CarlinkManager.phoneCallActive]): the hotspot picker's scan anyway, which restarts a phone's CarPlay, waits. */
    var callActive by mutableStateOf(false)

    /**
     * A phone is in CarPlay on the adapter ([CarlinkManager.phoneInCarPlay]): the hotspot picker's Refresh says scanning
     * anyway restarts CarPlay, and with none that nothing is interrupted. True until the first poll: saying CarPlay restarts
     * is the safe side.
     */
    var phoneInCarPlay by mutableStateOf(true)

    /** The USB bridge is installed: with Wi-Fi it is optional, and without it the cluster gets no turn icons. */
    var bridgeInstalled by mutableStateOf(true)

    /**
     * Wi-Fi chosen and set up, and the head unit off the link's network ([CarlinkManager.headUnitOffLink]): what gets Wi-Fi
     * back for a session on USB starts with joining it.
     */
    var headUnitOffLink by mutableStateOf(false)

    val connectedPhone: ConnectedPhone? get() = SettingsModel.connectedPhone(phone, devices)
}

/** Poll interval for the manager's phone and box fields while Settings is open. */
private const val POLL_MS = 1000L

/**
 * Polls the manager once a second while Settings is open, and at once when the adapter says which phone is on it
 * ([CarlinkManager.phoneNews]; 11-03 bench: a second's lag put "Connected" on the wrong phone during a switch). The
 * manager's single callback slot is MainScreen's, and its listeners do not cover phone-type or wifi changes, so
 * polling is the one path that sees every field (the old Phones tab did the same).
 */
@Composable
internal fun rememberSettingsLiveState(
    carlinkManager: CarlinkManager,
    connectionState: CarlinkManager.State,
    active: Boolean = true,
): SettingsLiveState {
    val context = LocalContext.current
    val live =
        remember(carlinkManager) {
            SettingsLiveState(ClusterNavigation.isEnabled(context), VerboseLogging.isEnabled(context))
        }
    // The page stays composed while closed; it only asks the box and polls while open.
    LaunchedEffect(carlinkManager, active) { if (active) carlinkManager.refreshDeviceList() }
    LaunchedEffect(carlinkManager, connectionState, active) {
        while (active) {
            val news = carlinkManager.phoneNews.value
            live.phone =
                PhoneSnapshot(
                    carlinkManager.currentPhoneType,
                    carlinkManager.phoneOnWifi ?: -1,
                    carlinkManager.connectedBtMac,
                    present = carlinkManager.phoneOnAdapter,
                )
            live.devices = carlinkManager.pairedDevices
            live.policySupported = carlinkManager.phonePolicySupported
            live.adapterName = carlinkManager.adapterName
            live.switchSupported = carlinkManager.phoneSwitchSupported
            live.pairWindowSupported = carlinkManager.pairWindowSupported
            live.pairWindowOpen = carlinkManager.pairWindowOpen
            live.noPhoneBonded = carlinkManager.noPhoneBonded
            live.canForget = carlinkManager.canForget
            live.driving = carlinkManager.isDriving
            live.parked = carlinkManager.isParked
            live.wifiLinkSupported = carlinkManager.wifiLinkSupported
            live.hotspotScanSupported = carlinkManager.hotspotScanSupported
            live.callActive = carlinkManager.phoneCallActive
            live.phoneInCarPlay = carlinkManager.phoneInCarPlay
            live.bridgeInstalled = CarlinkBridge.isInstalled(context)
            live.headUnitOffLink = carlinkManager.headUnitOffLink
            val install = carlinkManager.oneFileInstall.install.value
            live.box =
                BoxSnapshot(
                    adapterConnected = connectionState != CarlinkManager.State.DISCONNECTED,
                    projectionMode = carlinkManager.projectionMode,
                    health = carlinkManager.boxHealth,
                    healthKnown = carlinkManager.boxHealthKnown,
                    raw = carlinkManager.boxStatusText(),
                    stockKept = install?.mode?.stockKept == true,
                )
            live.driveLog = DriveLog.recording
            live.driveLogFile = DriveLog.currentFile
            live.driveLogTrouble = DriveLog.trouble()
            // Directions are per driver: an iPhone connecting while Settings is open can change them.
            live.clusterOn = ClusterNavigation.isEnabled(context)
            withTimeoutOrNull(POLL_MS) { carlinkManager.phoneNews.first { it != news } }
        }
    }
    return live
}
