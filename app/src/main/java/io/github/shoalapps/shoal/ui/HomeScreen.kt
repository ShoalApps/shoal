@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package io.github.shoalapps.shoal.ui

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.shoalapps.common.ui.LocalisedIcon as Icon
import io.github.shoalapps.common.ui.LocalisedText as Text
import io.github.shoalapps.shoal.AppState
import io.github.shoalapps.shoal.Graph
import io.github.shoalapps.shoal.data.Catalog
import io.github.shoalapps.shoal.data.Changelog
import io.github.shoalapps.shoal.data.Installer
import io.github.shoalapps.shoal.data.NetworkPolicy
import io.github.shoalapps.shoal.data.ShoalApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Where an app belongs on the home screen. */
internal enum class HomeGroup { READY, INSTALLED, NOT_INSTALLED }

/** An update to a version being kept isn't asking for anything, so it stays with the rest. */
internal fun groupOf(state: AppState, held: Boolean): HomeGroup = when {
    state.installed == null -> HomeGroup.NOT_INSTALLED
    state.updateAvailable && !held -> HomeGroup.READY
    else -> HomeGroup.INSTALLED
}

/** The problem every app has, such as no connection, so it can be said once instead of on each row. */
internal fun sharedProblem(states: List<AppState>): String? =
    states.firstOrNull()?.message?.takeIf { message -> states.all { it.message == message && it.messageKind == AppState.MessageKind.CHECK } }

/** A download that needs a yes to mobile data first. */
private data class MobileData(val apps: List<ShoalApp>, val start: () -> Unit)

/** Everything the home screen can list, in order. */
private sealed interface HomeItem {
    val key: String

    data object Method : HomeItem { override val key = "method" }
    data class UpdateAll(val count: Int) : HomeItem { override val key = "all" }
    data class Header(val title: String) : HomeItem { override val key = "header-$title" }
    data class Row(val app: ShoalApp) : HomeItem { override val key = app.packageName }
    data object Status : HomeItem { override val key = "status" }
}

@Composable
fun HomeScreen(highlight: String?, onSettings: () -> Unit, onAccounts: () -> Unit = {}, onChanges: () -> Unit = {}, updateAsked: Boolean = false, onUpdateStarted: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by Graph.store.settings.collectAsState()
    val heldPackages by Graph.store.heldPackages.collectAsState()
    var methodKey by remember { mutableIntStateOf(0) }
    val shizuku = remember(Graph.methodVersion, methodKey) { Installer.shizukuState(context) }
    var method by remember { mutableStateOf<Installer.Method?>(null) }
    LaunchedEffect(settings.installMethod, shizuku, Graph.methodVersion, methodKey) { method = Installer.pick(context, settings.installMethod) }
    val listState = rememberLazyListState()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        // On opening or coming back, then every so often for as long as it's looked at.
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                Graph.checkIfStale()
                delay(5 * 60_000L)
            }
        }
    }
    val changesSeen by Graph.store.changesSeen.collectAsState()
    val unseen by remember { derivedStateOf { Changelog.timeline().any { it.second.published > changesSeen } } }

    fun stateOf(app: ShoalApp) = Graph.states[app.packageName] ?: AppState()
    val groups = Catalog.apps.groupBy { groupOf(stateOf(it), it.packageName in heldPackages) }
    val ready = groups[HomeGroup.READY].orEmpty()
    val installed = groups[HomeGroup.INSTALLED].orEmpty()
    val problem = sharedProblem(Catalog.apps.map(::stateOf))
    val items = buildList {
        fun group(title: String, apps: List<ShoalApp>) {
            if (apps.isEmpty()) return
            add(HomeItem.Header(title))
            apps.forEach { add(HomeItem.Row(it)) }
        }
        if (methodNeedsFixing(settings.installMethod, shizuku, method)) add(HomeItem.Method)
        // One update has its own button already.
        if (ready.size > 1) add(HomeItem.UpdateAll(ready.size))
        group("Ready to update", ready)
        // Only promised when that's known for each of them.
        group(if (installed.all { stateOf(it).run { latest != null && !updateAvailable } }) "Up to date" else "Installed", installed)
        group("Not installed", groups[HomeGroup.NOT_INSTALLED].orEmpty())
        add(HomeItem.Status)
    }
    var shown by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(highlight) {
        // Opened from another app's "Check for updates": bring that app into view, once (MainActivity checks).
        if (highlight == shown) return@LaunchedEffect
        shown = highlight
        val i = items.indexOfFirst { it.key == highlight }
        if (i >= 0) listState.animateScrollToItem(i)
    }
    // What to do once you agree to use mobile data, when Cuttle Apps is set to Wi-Fi only.
    var askMobileData by remember { mutableStateOf<MobileData?>(null) }
    fun download(apps: List<ShoalApp>, start: (Boolean) -> Unit) {
        if (NetworkPolicy.needsMobileData()) askMobileData = MobileData(apps) { start(true) } else start(false)
    }
    LaunchedEffect(updateAsked) {
        if (!updateAsked) return@LaunchedEffect
        // There may be something newer than what the notification or widget knew about.
        Graph.checkIfStale()
        val waiting = Catalog.apps.filter(Graph::eligible)
        if (NetworkPolicy.allowed() && waiting.isNotEmpty()) download(waiting) { Graph.startUpdateAll(it) }
        onUpdateStarted()
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text("Cuttle Apps", fontWeight = FontWeight.Bold) },
                    actions = {
                        IconButton(onClick = onChanges) {
                            BadgedBox(badge = { if (unseen) Badge() }) { Icon(Icons.Rounded.AutoAwesome, "What's new") }
                        }
                        IconButton(onClick = onAccounts) { Icon(Icons.Rounded.AccountCircle, "Accounts") }
                        IconButton(onClick = onSettings) { Icon(Icons.Rounded.Settings, "Settings") }
                    },
                )
                AnimatedVisibility(Graph.checking) { FishBar(Modifier.padding(horizontal = 16.dp), behind = MaterialTheme.colorScheme.surface) }
            }
        },
    ) { pad ->
        val pull = rememberPullToRefreshState()
        PullToRefreshBox(
            isRefreshing = Graph.checking, onRefresh = { scope.launch { Graph.check() } }, state = pull,
            modifier = Modifier.padding(top = pad.calculateTopPadding()),
            // Once it's checking, the cuttlefish above says so.
            indicator = { if (!Graph.checking) PullToRefreshDefaults.Indicator(pull, isRefreshing = false, modifier = Modifier.align(Alignment.TopCenter)) },
        ) {
            LazyColumn(
                Modifier.fillMaxSize().wrapContentWidth().widthIn(max = 720.dp),
                state = listState,
                contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(items, key = { it.key }, contentType = { it::class }) { item ->
                    when (item) {
                        HomeItem.Method -> MethodCard(settings.installMethod, shizuku, methodKey + Graph.methodVersion) { methodKey++ }
                        is HomeItem.UpdateAll -> UpdateAllCard(item.count, settings.wifiOnly) { download(ready) { Graph.startUpdateAll(it) } }
                        is HomeItem.Header -> Text(
                            item.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.animateItem().padding(top = 8.dp).semantics { heading() },
                        )
                        is HomeItem.Row -> AppRow(
                            item.app, stateOf(item.app), item.app.packageName == highlight, item.app.packageName in heldPackages,
                            showMessage = problem == null, onInstall = { download(listOf(item.app)) { Graph.startInstall(item.app, it) } }, modifier = Modifier.animateItem(),
                        )
                        HomeItem.Status -> Status(problem, ready.isEmpty(), settings.autoUpdate, silent = method != null && method != Installer.Method.STANDARD)
                    }
                }
            }
        }
    }

    askMobileData?.let { (apps, start) ->
        // Only a total when every part of it is known.
        val sizes = apps.map { Graph.downloadSize(it) }
        val size = if (sizes.any { it == null }) null else Formatter.formatShortFileSize(context, sizes.sumOf { it ?: 0L })
        AlertDialog(
            onDismissRequest = { askMobileData = null },
            title = { Text("Use mobile data?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Cuttle Apps is set to download only on Wi-Fi. You can use mobile data just this once.")
                    size?.let { Text("Download size: $it") }
                }
            },
            confirmButton = { TextButton(onClick = { askMobileData = null; start() }) { Text("Download") } },
            dismissButton = { TextButton(onClick = { askMobileData = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun UpdateAllCard(count: Int, wifiOnly: Boolean, onUpdate: () -> Unit) {
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp)) {
            Text("$count updates ready", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(if (wifiOnly) "Downloads on Wi-Fi, one tap for all of them" else "One tap for all of them", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))
            Button(onClick = onUpdate, enabled = !Graph.updatingAll, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Update all") }
        }
    }
}

/** The quiet line under the apps: how updates happen, when that was last looked at, or what's wrong. */
@Composable
private fun Status(problem: String?, upToDate: Boolean, autoUpdate: Boolean, silent: Boolean) {
    val scope = rememberCoroutineScope()
    Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (problem != null) Icon(Icons.Rounded.Info, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.error)
        else if (upToDate && Graph.lastCheck > 0) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            val line = when {
                problem != null -> problem
                !upToDate || !autoUpdate -> null
                silent -> "Updates install by themselves."
                else -> "Looks for updates every hour."
            }
            line?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            LastChecked(Graph.lastCheck)
        }
        TextButton(onClick = { scope.launch { Graph.check() } }, enabled = !Graph.checking) {
            Text(if (Graph.checking) "Checking…" else if (problem != null) "Try again" else "Check now")
        }
    }
}

/** When Cuttle Apps last heard from GitHub, kept up to date while it's on screen. */
@Composable
private fun LastChecked(time: Long) {
    if (time <= 0) return
    val now by produceState(System.currentTimeMillis(), time) {
        while (true) {
            value = System.currentTimeMillis()
            delay(60_000)
        }
    }
    Text(
        if (now - time < DateUtils.MINUTE_IN_MILLIS) "Last checked just now" else "Last checked ${DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS)}",
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
