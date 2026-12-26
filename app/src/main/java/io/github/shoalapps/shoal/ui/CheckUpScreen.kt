@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package io.github.shoalapps.shoal.ui

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateUtils
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.shoalapps.common.ui.LocalisedIcon as Icon
import io.github.shoalapps.common.ui.LocalisedText as Text
import io.github.shoalapps.shoal.AppLanguage
import io.github.shoalapps.shoal.Graph
import io.github.shoalapps.shoal.data.CheckUp
import io.github.shoalapps.shoal.data.CheckUp.Fix
import io.github.shoalapps.shoal.data.Installer
import io.github.shoalapps.shoal.data.UpdateWorker

/** Goes through everything updates depend on, with a way to fix what's in the way. */
@Composable
fun CheckUpScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val settings by Graph.store.settings.collectAsState()
    val held by Graph.store.heldPackages.collectAsState()
    var round by remember { mutableIntStateOf(0) }
    var looks by remember { mutableIntStateOf(0) }
    var answers by remember { mutableStateOf<Boolean?>(null) }
    var method by remember { mutableStateOf<Installer.Method?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Whatever was fixed in Android's settings shows on coming back.
    LaunchedEffect(lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { looks++ } }
    LaunchedEffect(settings.installMethod, Graph.methodVersion) { method = Installer.pick(context, settings.installMethod) }
    LaunchedEffect(round) {
        answers = null
        answers = Graph.check()
        looks++
    }
    val now = remember(looks) { System.currentTimeMillis() }
    val facts = remember(looks, answers, method, settings, held) { CheckUp.look(context, answers, method, now) }
    val found = CheckUp.findings(
        facts, now, ago = { DateUtils.getRelativeTimeSpanString(it, now, DateUtils.MINUTE_IN_MILLIS).toString() }, amount = { Formatter.formatShortFileSize(context, it) },
    )
    val wrong = found.count { !it.fine }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        looks++
        // Refused for good, only Settings can change it.
        if (!granted && (context as? Activity)?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == false) openNotificationSettings(context)
    }

    fun fix(what: Fix) {
        val uri = Uri.parse("package:${context.packageName}")
        when (what) {
            Fix.INTERNET -> openFirst(context, Intent(Settings.ACTION_WIRELESS_SETTINGS))
            Fix.DATA_SAVER -> openFirst(context, Intent(Settings.ACTION_IGNORE_BACKGROUND_DATA_RESTRICTIONS_SETTINGS, uri))
            Fix.MOBILE_DATA -> {
                Graph.store.updateSettings { it.copy(wifiOnly = false) }
                UpdateWorker.schedule(context)
            }
            Fix.TRY_AGAIN -> round++
            Fix.INSTALLING -> openFirst(context, Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, uri), Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES))
            Fix.BATTERY -> openFirst(context, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, uri), Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            Fix.APP_PAGE -> openFirst(context)
            Fix.NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) else openNotificationSettings(context)
            Fix.AUTOMATIC -> {
                Graph.store.updateSettings { it.copy(autoUpdate = true) }
                UpdateWorker.schedule(context)
            }
            Fix.SPACE -> openFirst(context, Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
        }
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Check-up") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }) }) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(top = pad.calculateTopPadding()).wrapContentWidth().widthIn(max = 720.dp),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "verdict") {
                val card = if (wrong > 0) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.primaryContainer
                val words = if (wrong > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimaryContainer
                Surface(shape = RoundedCornerShape(28.dp), color = card, contentColor = words, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            when { answers == null -> "Checking…"; wrong == 0 -> "Everything's working"; wrong == 1 -> "1 thing to look at"; else -> "$wrong things to look at" },
                            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                        )
                        // It swims as far as things are fine.
                        FishBar(progress = if (answers == null) null else (found.size - wrong) / found.size.toFloat(), behind = card)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { round++ }, enabled = answers != null) { Text("Check again") }
                            OutlinedButton(onClick = {
                                val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
                                val text = CheckUp.report(version, method?.name?.lowercase() ?: "?", settings.channel, found)
                                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Cuttle Apps", text))
                                // Newer Android says so itself.
                                if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, AppLanguage.translate("Copied"), Toast.LENGTH_SHORT).show()
                            }, enabled = answers != null, colors = ButtonDefaults.outlinedButtonColors(contentColor = words), border = BorderStroke(1.dp, words.copy(alpha = .5f))) { Text("Copy report") }
                        }
                    }
                }
            }
            items(found.sortedBy { it.fine }, key = { it.title }) { finding -> FindingRow(finding, Modifier.animateItem()) { finding.fix?.let(::fix) } }
        }
    }
}

@Composable
private fun FindingRow(finding: CheckUp.Finding, modifier: Modifier, onFix: () -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(
                if (finding.fine) Icons.Rounded.CheckCircle else Icons.Rounded.Error, if (finding.fine) "Fine" else "Needs a look", Modifier.size(24.dp),
                tint = if (finding.fine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
            Column(Modifier.weight(1f)) {
                Text(finding.title, style = MaterialTheme.typography.titleMedium)
                finding.detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                finding.fix?.let { Button(onClick = onFix, Modifier.padding(top = 8.dp)) { Text(labelOf(it)) } }
            }
        }
    }
}

private fun labelOf(fix: Fix) = when (fix) {
    Fix.INTERNET, Fix.APP_PAGE, Fix.SPACE -> "Open Android's settings"
    Fix.DATA_SAVER, Fix.INSTALLING, Fix.BATTERY, Fix.NOTIFICATIONS -> "Allow"
    Fix.MOBILE_DATA -> "Use mobile data too"
    Fix.TRY_AGAIN -> "Try again"
    Fix.AUTOMATIC -> "Turn on"
}

/** Opens the first of these pages the phone has, or else Cuttle Apps' own page in Settings. */
internal fun openFirst(context: Context, vararg pages: Intent) {
    for (page in listOf(*pages, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))) {
        if (runCatching { context.startActivity(page) }.isSuccess) return
    }
}

internal fun openNotificationSettings(context: Context) =
    openFirst(context, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
