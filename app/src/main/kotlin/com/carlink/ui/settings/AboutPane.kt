package com.carlink.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.carlink.logging.logInfo
import com.carlink.logging.logWarn

/**
 * About (owner, 24 Nov: split out of Adapter and about): the app's version and the privacy policy ([PrivacyRow]); under
 * them the adapter's status card, its name, mode and health with the raw line kept for bug reports (owner, 28 Nov: moved
 * here from Adapter Config, [AdapterStatusCard]); and where lyrics come from and what of them the head unit keeps
 * ([LyricsGroup]). Two columns: the app's and the adapter's on the left, lyrics on the right. [adapterName] and [box] are
 * the Settings screen's live ones, so the card follows the adapter as it did under Adapter Config. [routeLine]: the road the
 * live session uses, for the card ([RouteText.cardLine]); null with no session. How Carlink reaches the adapter is chosen,
 * and its firmware updated, under Adapter Config ([AdapterPane]).
 */
@Composable
internal fun AboutPane(
    adapterName: String,
    box: BoxSnapshot,
    modifier: Modifier = Modifier,
    routeLine: String? = null,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(28.dp)) {
        PaneHeader(title = "About")
        Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(28.dp)) {
                SettingsGroup {
                    SettingRow(title = "App version", icon = Icons.Default.Info) {
                        Text(rememberAppVersion() ?: "- - -", style = SettingsStyle.RowTitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    GroupDivider()
                    PrivacyRow()
                }
                // The version first: what a bug report asks for, in sight as the pane opens; the adapter's below it.
                AdapterStatusCard(adapterName, box, routeLine)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(28.dp)) {
                LyricsGroup()
            }
        }
    }
}

/**
 * The adapter's status card: its name, what it runs ([SettingsModel.adapterMode]) and the road the session uses to it
 * ([routeLine], since 29 Nov: shown only while the adapter is connected), a chip for each of Bluetooth, Wi-Fi, CarPlay and
 * Firmware ([SettingsModel.healthItems]), and the raw CT_PROJ_MODE / CT_BOX_HEALTH line for bug reports once the adapter
 * has sent one. Under Adapter Config until 28 Nov.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdapterStatusCard(
    adapterName: String,
    box: BoxSnapshot,
    routeLine: String?,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    SettingsGroup(modifier = modifier) {
        Column(modifier = Modifier.padding(horizontal = 32.dp, vertical = 28.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                Surface(modifier = Modifier.size(72.dp), shape = RoundedCornerShape(22.dp), color = colors.primaryContainer) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Memory, contentDescription = null, tint = colors.onPrimaryContainer, modifier = Modifier.size(36.dp))
                    }
                }
                Column {
                    Text(adapterName, style = SettingsStyle.PaneTitle)
                    Text(SettingsModel.adapterMode(box), style = SettingsStyle.RowSubtitle, color = colors.onSurfaceVariant)
                    if (box.adapterConnected && routeLine != null) {
                        Text(routeLine, style = SettingsStyle.RowSubtitle, color = colors.onSurfaceVariant)
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsModel.healthItems(box).forEach { HealthChip(it) }
            }
            if (box.raw.isNotEmpty()) {
                Column {
                    Text("Technical status", style = SettingsStyle.RowSubtitle, color = colors.onSurfaceVariant)
                    Text(box.raw, fontFamily = FontFamily.Monospace, fontSize = 18.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}

/** The pane's words: plain functions, for its test. */
internal object AboutText {
    /** The list's line for About: the app's version ([version] null when the package manager can't say), then what else it holds. */
    fun summary(version: String?): String = version?.let { "Version $it · " }.orEmpty() + "Privacy and lyrics"
}

/** The published privacy policy (PRIVACY.md on main), the address Google Play lists too. */
private const val PRIVACY_POLICY_URL = "https://github.com/enigy/carlink/blob/main/PRIVACY.md"

/** The address as the row shows it, short enough to type on a phone. */
private const val PRIVACY_POLICY_SHOWN = "github.com/enigy/carlink/blob/main/PRIVACY.md"

/**
 * The privacy policy (owner, 10-30): its address, and Open, which hands it to a web browser. Many head
 * units have none; then the row says to open the address on a phone rather than doing nothing.
 */
@Composable
private fun PrivacyRow() {
    val context = LocalContext.current
    var noBrowser by remember { mutableStateOf(false) }
    val subtitle = if (noBrowser) "This head unit has no web browser. Open $PRIVACY_POLICY_SHOWN on your phone." else PRIVACY_POLICY_SHOWN
    SettingRow(title = "Privacy policy", subtitle = subtitle, icon = Icons.Default.PrivacyTip) {
        RowAction("Open", onClick = {
            noBrowser = !openWebPage(context, PRIVACY_POLICY_URL)
            logInfo("[UI_ACTION] Privacy policy: ${if (noBrowser) "no web browser" else "opened"}", tag = "UI")
        })
    }
}

/** Open [url] in a web browser; false when the head unit has none. */
private fun openWebPage(
    context: Context,
    url: String,
): Boolean =
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

/** The app's version as About and its summary show it, or null when the package manager can't say. */
@Composable
internal fun rememberAppVersion(): String? {
    val context = LocalContext.current
    return remember {
        try {
            val pi = context.packageManager.getPackageInfo(context.packageName, 0)
            pi.versionName // "2.00": the build number stays out of About (logs keep it)
        } catch (e: PackageManager.NameNotFoundException) {
            logWarn("[Settings] Failed to get package info: ${e.message}", tag = "UI")
            null
        }
    }
}
