@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package io.github.shoalapps.shoal.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.shoalapps.common.expressive.SettingsLink
import io.github.shoalapps.common.expressive.SettingsToggle
import io.github.shoalapps.common.expressive.settingsGroup
import io.github.shoalapps.common.ui.LocalisedIcon as Icon
import io.github.shoalapps.common.ui.LocalisedText as Text
import io.github.shoalapps.shoal.AppLanguage
import io.github.shoalapps.shoal.AppState
import io.github.shoalapps.shoal.Graph
import io.github.shoalapps.shoal.R
import io.github.shoalapps.shoal.data.Catalog
import io.github.shoalapps.shoal.data.ShoalApp
import java.io.File

/** Pictures of each app, kept in Cuttle Apps so they show offline. */
private fun pictures(app: ShoalApp): List<Int> = when (app) {
    Catalog.reminders -> listOf(R.drawable.shot_cuttlenotes_1, R.drawable.shot_cuttlenotes_2, R.drawable.shot_cuttlenotes_3)
    Catalog.video -> listOf(R.drawable.shot_cuttletube_1, R.drawable.shot_cuttletube_2)
    Catalog.social -> listOf(R.drawable.shot_cuttlefeed_1)
    Catalog.manager -> listOf(R.drawable.shot_cuttleapps_1, R.drawable.shot_cuttleapps_2)
    else -> emptyList()
}

/** Everything about one app: what it is, how it looks, what changed, and all you can do with it. */
@Composable
fun AppPage(app: ShoalApp, onBack: () -> Unit) {
    val context = LocalContext.current
    val state = Graph.states[app.packageName] ?: AppState()
    val heldPackages by Graph.store.heldPackages.collectAsState()
    val held = app.packageName in heldPackages
    val busy = state.progress != null
    val download = rememberDownloader()
    val install = { download(listOf(app)) { Graph.startInstall(app, it) } }
    val shots = pictures(app)
    var viewing by rememberSaveable { mutableStateOf<Int?>(null) }
    var sharing by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { Graph.checkIfStale() }
    fun open(intent: Intent) = runCatching { context.startActivity(intent) }

    Scaffold(topBar = {
        TopAppBar(
            title = {},
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
            actions = { IconButton(onClick = { sharing = true }) { Icon(Icons.Rounded.Share, "Share") } },
        )
    }) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(top = pad.calculateTopPadding()).wrapContentWidth().widthIn(max = 720.dp),
            contentPadding = PaddingValues(bottom = 96.dp),
        ) {
            item(key = "header") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    BubblingIcon(app, 96.dp, Modifier.flyingIcon(app))
                    Column(Modifier.weight(1f)) {
                        Text(app.name, Modifier.semantics { heading() }, localise = false, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        app.formerly?.let { Text("Formerly $it", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
            item(key = "description") { Text(app.description, Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp), style = MaterialTheme.typography.bodyLarge) }
            item(key = "action") {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                    val wide = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    when {
                        busy -> InstallProgress(app, state)
                        state.installed == null -> Button(onClick = install, wide, enabled = state.latest != null) { Text("Install") }
                        state.updateAvailable -> Button(onClick = install, wide) { Text("Update") }
                        app != Catalog.manager -> Button(onClick = { launch(context, app) }, wide) { Text("Open") }
                    }
                    InstallMessage(state, install, Modifier.padding(top = 8.dp))
                }
            }
            item(key = "facts") { Facts(app, state) }
            if (shots.isNotEmpty()) item(key = "pictures") {
                LazyRow(Modifier.padding(top = 20.dp), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(shots) { i, shot ->
                        Image(
                            painterResource(shot), AppLanguage.text("Picture ${i + 1} of ${app.name}"),
                            Modifier.height(360.dp).clip(RoundedCornerShape(20.dp)).clickable { viewing = i }, contentScale = ContentScale.FillHeight,
                        )
                    }
                }
            }
            item(key = "new") {
                Column(Modifier.padding(horizontal = 16.dp).padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("What's new", Modifier.padding(start = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                        ReleaseNotes(app, state.latest?.build, Modifier.padding(16.dp), installedBuild = state.installed)
                    }
                }
            }
            settingsGroup("This app") {
                if (state.installed != null || held) row { sh ->
                    val warning = if (app == Catalog.manager) "Keeping Cuttle Apps on this version means it won't get fixes." else "Updates wait until you turn this off or tap Update here"
                    SettingsToggle("Keep this version", warning, held, sh) { Graph.store.setHeld(app.packageName, it) }
                }
                row { sh -> SettingsLink("Source code", "See how it's made on GitHub", sh) { open(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/${app.repo}"))) } }
                if (state.installed != null) {
                    row { sh -> SettingsLink("App info", "Permissions, storage and notifications in Android's settings", sh) { open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}"))) } }
                    if (app != Catalog.manager) row { sh -> SettingsLink("Uninstall", "Removes the app and what it keeps on this phone", sh) { open(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}"))) } }
                }
            }
        }
    }
    if (sharing) ShareSheet(app) { sharing = false }
    viewing?.let { first -> PictureViewer(app, shots, first) { viewing = null } }
}

/** The app's version, size and age, side by side. */
@Composable
private fun Facts(app: ShoalApp, state: AppState) {
    val context = LocalContext.current
    val onPhone = remember(state.installed) { onPhone(context, app) }
    val facts = buildList {
        val build = state.installed ?: state.latest?.build
        if (build != null) add("Version" to AppLanguage.text("Build $build"))
        Graph.downloadSize(app)?.let { add("Download" to Formatter.formatShortFileSize(context, it)) }
        if (onPhone != null) {
            add("App size" to Formatter.formatShortFileSize(context, onPhone.first))
            add("Updated" to DateUtils.getRelativeTimeSpanString(onPhone.second, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString())
        }
    }.take(3)
    if (facts.isEmpty()) return
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        facts.forEach { (name, value) ->
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.weight(1f)) {
                Column(Modifier.padding(horizontal = 8.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(value, localise = false, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
}

/** The installed app's size and when it was last updated, or null if it isn't there. */
private fun onPhone(context: Context, app: ShoalApp): Pair<Long, Long>? = runCatching {
    val info = context.packageManager.getPackageInfo(app.packageName, 0)
    File(info.applicationInfo!!.sourceDir).length() to info.lastUpdateTime
}.getOrNull()

/** The pictures filling the screen, to swipe between. A tap closes them. */
@Composable
private fun PictureViewer(app: ShoalApp, shots: List<Int>, first: Int, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val pager = rememberPagerState(first) { shots.size }
        HorizontalPager(pager, Modifier.fillMaxSize().background(Color.Black.copy(alpha = .9f))) { i ->
            Box(Modifier.fillMaxSize().clickable(onClickLabel = AppLanguage.text("Close"), onClick = onClose).padding(vertical = 32.dp, horizontal = 16.dp), contentAlignment = Alignment.Center) {
                Image(painterResource(shots[i]), AppLanguage.text("Picture ${i + 1} of ${app.name}"), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
        }
    }
}
