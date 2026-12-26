@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package io.github.shoalapps.shoal.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import io.github.shoalapps.common.ui.LocalisedIcon as Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import io.github.shoalapps.common.ui.LocalisedText as Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.shoalapps.shoal.Graph
import io.github.shoalapps.shoal.data.Installer
import io.github.shoalapps.shoal.data.Releases
import io.github.shoalapps.shoal.data.UpdateWorker
import io.github.shoalapps.shoal.widget.ShoalWidgetReceiver
import io.github.shoalapps.shoal.widget.UpdateTile
import androidx.compose.material.icons.rounded.Favorite
import io.github.shoalapps.common.ui.SupportCard
import io.github.shoalapps.shoal.AppLanguage
import io.github.shoalapps.common.expressive.SettingsChoices
import io.github.shoalapps.common.expressive.SettingsGroupBuilder
import io.github.shoalapps.common.expressive.SettingsLink
import io.github.shoalapps.common.expressive.SettingsToggle
import io.github.shoalapps.common.expressive.settingsGroup
import io.github.shoalapps.shoal.data.Channel
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Verified

@Composable
fun SettingsScreen(onBack: () -> Unit, onSetup: () -> Unit = {}, onHistory: () -> Unit = {}, onCheckUp: () -> Unit = {}) {
    val context = LocalContext.current
    val store = Graph.store
    val s by store.settings.collectAsState()
    val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    var methodKey by remember { mutableIntStateOf(0) }
    val shizuku = remember(Graph.methodVersion, methodKey) { Installer.shizukuState(context) }
    val canAddWidget = remember { AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported }
    fun open(url: String) = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }

    Scaffold(topBar = { TopAppBar(title = { Text("Settings") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }) }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(top = pad.calculateTopPadding()).wrapContentWidth().widthIn(max = 720.dp), contentPadding = PaddingValues(bottom = 96.dp)) {
            item(key = "support") {
                SupportCard(
                    title = AppLanguage.text("Support Cuttle Apps"),
                    description = AppLanguage.text("Free, open source and ad-free. Donations on Liberapay keep it going."),
                    donateLabel = AppLanguage.text("Donate"),
                    onDonateLabel = "Donate on Liberapay",
                    heartIcon = Icons.Rounded.Favorite,
                ) { open("https://liberapay.com/ShoalApps") }
            }
            group("Installing") {
                row { sh ->
                    val keys = listOf("auto", "standard", "shizuku", "root")
                    Choices(
                        "Install with",
                        "Automatic uses Shevery or Shizuku if running, then root if you've allowed it, otherwise Android's installer.",
                        listOf("Auto", "Android", "Shevery", "Root"),
                        keys.indexOf(s.installMethod).coerceAtLeast(0), sh,
                    ) { i -> store.updateSettings { it.copy(installMethod = keys[i]) } }
                }
            }
            item(key = "method") {
                Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)) {
                    MethodCard(s.installMethod, shizuku, methodKey + Graph.methodVersion) { methodKey++ }
                }
            }
            group("Release channel") {
                row { sh ->
                    val channel = io.github.shoalapps.shoal.data.Channel.of(s.channel)
                    ChannelChoice(channel, sh) { picked ->
                        store.updateSettings { it.copy(channel = picked.key) }
                        Graph.channelChanged()
                    }
                }
            }
            group("Background updates") {
                row { sh -> Link("Set up Cuttle Apps", "Battery, background updates and permissions", sh) { onSetup() } }
                row { sh -> Link("Check-up", "Finds out why updates aren't arriving", sh) { onCheckUp() } }
                if (canAddWidget) row { sh -> Link("Add the widget", "See and start updates from your home screen", sh) { addWidget(context) } }
                if (UpdateTile.canAdd) row { sh -> Link("Add the Quick Settings tile", "Lights up when there are updates, and starts them with a tap", sh) { UpdateTile.add(context) } }
                row { sh -> Link("Update history", "Installs, updates and failures", sh) { onHistory() } }
                row { sh ->
                    Toggle("Update automatically", "Check every hour; install silently with Shevery (or Shizuku) or root, otherwise notify", s.autoUpdate, sh) { v ->
                        store.updateSettings { it.copy(autoUpdate = v) }
                    }
                }
                row { sh ->
                    Toggle("Only on Wi-Fi", null, s.wifiOnly, sh) { v ->
                        store.updateSettings { it.copy(wifiOnly = v) }
                        UpdateWorker.schedule(context)
                    }
                }
            }
            item(key = "app-language") { io.github.shoalapps.shoal.AppLanguage.SettingsRow() }
            group("Appearance") {
                row { sh -> Choices("Theme", null, listOf("Auto", "Light", "Dark"), s.theme, sh) { i -> store.updateSettings { it.copy(theme = i) } } }
                if (s.theme != 1) row { sh -> Toggle("Pitch black", "Pure black backgrounds in the dark theme", s.pitchBlack, sh) { v -> store.updateSettings { it.copy(pitchBlack = v) } } }
                if (Build.VERSION.SDK_INT >= 31) {
                    row { sh -> Toggle("Dynamic colour", "Match colours to your wallpaper", s.dynamicColor, sh) { v -> store.updateSettings { it.copy(dynamicColor = v) } } }
                }
                row { sh -> IconChoices(sh) }
            }
            group("About") {
                if (io.github.shoalapps.shoal.Telemetry.available) row { sh -> Toggle("Send error reports", "Anonymous crash and error reports help fix bugs. Never your accounts or history.", io.github.shoalapps.shoal.Telemetry.enabled, sh) { v -> io.github.shoalapps.shoal.Telemetry.setEnabled(context, v) } }
                row { sh -> Link("Privacy policy", "What Cuttle Apps sends, and to whom", sh) { open(Releases.website() + "/privacy.html") } }
                row { sh -> Link("Legal", "Licences, trademarks and notices", sh) { open(Releases.website() + "/legal.html") } }
                row { sh -> Link("Cuttle Apps $version", "Source code", sh) { open("https://github.com/ShoalApps/shoal") } }
                row { sh -> Link("Cuttle Apps", "All the apps and their credits", sh) { open(Releases.website()) } }
                row { sh -> Link("GNU GPL v3 or later", "Free software. Installs only apps signed by Cuttle Apps.", sh) { open("https://www.gnu.org/licenses/gpl-3.0.html") } }
                row { sh -> Link("Shevery", "Recommended for silent updates: a Material 3 fork of Shizuku, Apache License 2.0", sh) { open("https://github.com/HmnDev-Tech/shevery") } }
                row { sh -> Link("Shizuku API", "Apache License 2.0, by RikkaApps", sh) { open("https://github.com/RikkaApps/Shizuku-API") } }
                row { sh -> Link("ZXing", "Makes the codes for sharing apps, Apache License 2.0", sh) { open("https://github.com/zxing/zxing") } }
            }
        }
    }
}

// The settings tiles come from the shared Cuttle Apps library (shoal-expressive), so every app looks the same.
private fun LazyListScope.group(title: String, build: SettingsGroupBuilder.() -> Unit) = settingsGroup(title, build = build)

@Composable
private fun Toggle(title: String, body: String?, checked: Boolean, shapes: ListItemShapes, onChange: (Boolean) -> Unit) =
    SettingsToggle(title, body, checked, shapes, onChange = onChange)

@Composable
private fun Link(title: String, body: String?, shapes: ListItemShapes, onClick: () -> Unit) = SettingsLink(title, body, shapes, onClick = onClick)

/** The launcher asks where to put it, or adds it once you agree. */
private fun addWidget(context: Context) {
    runCatching { AppWidgetManager.getInstance(context).requestPinAppWidget(ComponentName(context, ShoalWidgetReceiver::class.java), null, null) }
}

private fun channelIcon(channel: Channel) = when (channel) {
    Channel.STABLE -> Icons.Rounded.Verified
    Channel.BETA -> Icons.Rounded.Science
    Channel.NIGHTLY -> Icons.Rounded.Bedtime
}

private fun channelSummary(channel: Channel) = when (channel) {
    Channel.STABLE -> "Builds that have been out for a week. Fewest surprises."
    Channel.BETA -> "Builds that have been out for two days."
    Channel.NIGHTLY -> "Every build, as soon as it's published."
}

/** Stable, Beta or Nightly for every app. Switching to a slower channel never downgrades: apps wait until it catches up. */
@Composable
private fun ChannelChoice(selected: Channel, shapes: ListItemShapes, onSelect: (Channel) -> Unit) {
    val channels = Channel.entries
    Surface(shape = shapes.shape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("Updates from", style = MaterialTheme.typography.bodyLarge)
            Text(channelSummary(selected), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                channels.forEachIndexed { i, c ->
                    SegmentedButton(
                        selected = selected == c,
                        onClick = { onSelect(c) },
                        shape = SegmentedButtonDefaults.itemShape(i, channels.size),
                        icon = { Icon(channelIcon(c), null, Modifier.size(SegmentedButtonDefaults.IconSize)) },
                    ) { Text(c.label, maxLines = 1) }
                }
            }
            if (selected != Channel.NIGHTLY) Text(
                "Moving to a slower channel doesn't go back a version. Apps update again once the channel catches up.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun Choices(title: String, body: String?, labels: List<String>, selected: Int, shapes: ListItemShapes, onSelect: (Int) -> Unit) =
    SettingsChoices(title, body, labels, selected, shapes, onSelect)
