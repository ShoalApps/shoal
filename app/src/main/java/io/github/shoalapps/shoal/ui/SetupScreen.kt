package io.github.shoalapps.shoal.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import io.github.shoalapps.shoal.Graph
import io.github.shoalapps.common.ui.LocalisedText as Text
import io.github.shoalapps.shoal.data.Catalog
import io.github.shoalapps.shoal.data.ShoalApp

private fun battery(context: Context, pkg: String) =
    context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(pkg)

/** Covers the Android 13 permission, and notifications switched off in Settings on any version. */
private fun notificationsAllowed(context: Context) = NotificationManagerCompat.from(context).areNotificationsEnabled()

@Composable
private fun Step(title: String, why: String, done: Boolean, action: String, onAction: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(why, style = MaterialTheme.typography.bodyMedium)
            if (done) Text("Done", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            else OutlinedButton(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
private fun Choice(title: String, why: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(why, style = MaterialTheme.typography.bodySmall)
        }
        Switch(on, onChange)
    }
}

/** An app to install along with the others picked. */
@Composable
private fun Pick(app: ShoalApp, on: Boolean, onChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().toggleable(on, role = Role.Checkbox, onValueChange = onChange).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        BubblingIcon(app, 44.dp)
        Column(Modifier.weight(1f)) {
            Text(app.name, localise = false, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(app.description, style = MaterialTheme.typography.bodySmall)
            Graph.downloadSize(app)?.let { Text(Formatter.formatShortFileSize(context, it), localise = false, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
        }
        Checkbox(on, onCheckedChange = null)
    }
}

/** What Cuttle Apps needs from Android to keep the apps updated. Everything can be skipped. */
@Composable
fun SetupScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    val settings by Graph.store.settings.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val watcher = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(watcher)
        onDispose { owner.lifecycle.removeObserver(watcher) }
    }
    val packageUri = Uri.parse("package:${context.packageName}")
    /** Opens the first of these pages the phone has, or else Cuttle Apps' own page in Settings. */
    fun open(vararg pages: Intent) {
        for (page in listOf(*pages, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri))) {
            if (runCatching { context.startActivity(page) }.isSuccess) return
        }
    }
    fun openNotificationSettings() = open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        tick++
        // Once it's been refused for good, Android says no without asking, so only Settings can change it.
        if (!granted && (context as? Activity)?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == false) openNotificationSettings()
    }
    tick.let { }
    val others = Catalog.apps.filter { it != Catalog.manager && it.packageName.let { p -> runCatching { context.packageManager.getPackageInfo(p, 0) }.isSuccess } }
    val offered = Catalog.apps - Catalog.manager - others.toSet()
    var picked by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val picks = offered.filter { it.packageName in picked }
    val download = rememberDownloader()
    LaunchedEffect(Unit) { Graph.checkIfStale() }
    val allowed = listOf(context.packageManager.canRequestPackageInstalls(), battery(context, context.packageName), notificationsAllowed(context))
    Scaffold { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 620.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Set up Cuttle Apps", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                FishBar(progress = allowed.count { it } / allowed.size.toFloat(), behind = MaterialTheme.colorScheme.background)
                if (offered.isNotEmpty()) Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 16.dp)) {
                        Text("Pick your apps", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("They're installed once you finish here.", Modifier.padding(horizontal = 16.dp).padding(bottom = 4.dp), style = MaterialTheme.typography.bodyMedium)
                        offered.forEach { app -> Pick(app, app in picks) { on -> picked = if (on) picked + app.packageName else picked - app.packageName } }
                    }
                }
                Text("A few things Android needs you to allow, so your apps stay up to date by themselves. You can change any of them later.", style = MaterialTheme.typography.bodyLarge)
                Step("Install and update apps", "Lets Cuttle Apps install the apps and their updates. Without this, it can't update anything.", context.packageManager.canRequestPackageInstalls(), "Allow") {
                    open(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, packageUri), Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES))
                }
                Step("Stop battery optimisation", "Android can otherwise put off Cuttle Apps' update checks, sometimes for days.", battery(context, context.packageName), "Allow") {
                    open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri), Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
                Step("Notifications", "Tells you when updates are ready, or when one needs a tap.", notificationsAllowed(context), "Allow") {
                    if (Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) else openNotificationSettings()
                }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Updates in the background", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Choice("Update automatically", "Check every hour and download anything new", settings.autoUpdate) { v -> Graph.store.updateSettings { it.copy(autoUpdate = v) }; io.github.shoalapps.shoal.data.UpdateWorker.schedule(context) }
                        Choice("Wi-Fi only", "Turn off to allow updates on mobile data too", settings.wifiOnly) { v -> Graph.store.updateSettings { it.copy(wifiOnly = v) }; io.github.shoalapps.shoal.data.UpdateWorker.schedule(context) }
                        Text("Android lets Cuttle Apps update apps it installed without asking, on Android 12 and later. Some updates still need one tap, unless you use Shevery, Shizuku or root.", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (others.isNotEmpty()) {
                    Text("Your other Cuttle apps", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Worth doing if an app's reminders or notifications arrive late. Open its page, then find Battery and choose Unrestricted.", style = MaterialTheme.typography.bodyMedium)
                    others.forEach { app ->
                        // Android's page has the installed copy's own name, which may be from before the rename.
                        val name = remember(app, tick) { runCatching { context.packageManager.run { getApplicationLabel(getApplicationInfo(app.packageName, 0)).toString() } }.getOrDefault(app.name) }
                        Step(name, if (battery(context, app.packageName)) "Battery optimisation is off for this app." else "Battery optimisation is on for this app.", battery(context, app.packageName), "Open $name's page") {
                            open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}")))
                        }
                    }
                }
                Button(
                    onClick = { if (picks.isEmpty()) onDone() else download(picks) { Graph.startInstallAll(picks, it); onDone() } },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) { Text(when (picks.size) { 0 -> "Finish"; 1 -> "Install 1 app"; else -> "Install ${picks.size} apps" }) }
            }
        }
    }
}
