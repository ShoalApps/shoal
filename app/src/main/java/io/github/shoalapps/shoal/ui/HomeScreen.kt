@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package io.github.shoalapps.shoal.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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

/** Everything the home screen can list, in order. */
private sealed interface HomeItem {
    val key: String

    data object Tide : HomeItem { override val key = "tide" }
    data object Method : HomeItem { override val key = "method" }
    data object Notice : HomeItem { override val key = "notice" }
    data class Header(val title: String) : HomeItem { override val key = "header-$title" }
    data class Row(val app: ShoalApp) : HomeItem { override val key = app.packageName }
}

/** The apps and how they stand. [beside] is the app whose page is open next to the list, if there's room for both. */
@Composable
fun HomeScreen(highlight: String?, onSettings: () -> Unit, onAccounts: () -> Unit = {}, onChanges: () -> Unit = {}, onApp: (ShoalApp) -> Unit = {}, onCheckUp: () -> Unit = {}, beside: String? = null, updateAsked: Boolean = false, onUpdateStarted: () -> Unit = {}) {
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
    // Only promised when that's known for each of them.
    val current = installed.all { stateOf(it).run { latest != null && !updateAvailable } }
    val notice = rememberNotice(method)
    val items = buildList {
        fun group(title: String, apps: List<ShoalApp>) {
            if (apps.isEmpty()) return
            add(HomeItem.Header(title))
            apps.forEach { add(HomeItem.Row(it)) }
        }
        add(HomeItem.Tide)
        if (methodNeedsFixing(settings.installMethod, shizuku, method)) add(HomeItem.Method)
        if (notice != null) add(HomeItem.Notice)
        group("Ready to update", ready)
        group(if (current) "Up to date" else "Installed", installed)
        group("Not installed", groups[HomeGroup.NOT_INSTALLED].orEmpty())
    }
    var shown by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(highlight) {
        // Opened from another app's "Check for updates": bring that app into view, once (CuttleActivity checks).
        if (highlight == shown) return@LaunchedEffect
        shown = highlight
        val i = items.indexOfFirst { it.key == highlight }
        if (i >= 0) listState.animateScrollToItem(i)
    }
    val download = rememberDownloader()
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
                        HomeItem.Notice -> notice?.let { NoticeCard(it, Modifier.animateItem(), onCheckUp) }
                        HomeItem.Tide -> TideCard(
                            problem, ready.size, current, settings.wifiOnly, settings.autoUpdate, silent = method != null && method != Installer.Method.STANDARD,
                            onUpdateAll = { download(ready) { Graph.startUpdateAll(it) } },
                        )
                        is HomeItem.Header -> Text(
                            item.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.animateItem().padding(top = 8.dp).semantics { heading() },
                        )
                        is HomeItem.Row -> AppRow(
                            item.app, stateOf(item.app), item.app.packageName == highlight, item.app.packageName == beside, item.app.packageName in heldPackages,
                            showMessage = problem == null, onInstall = { download(listOf(item.app)) { Graph.startInstall(item.app, it) } }, onOpen = { onApp(item.app) }, modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
    }
}
