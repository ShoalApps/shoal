@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.shoalapps.shoal.ui

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.shoalapps.common.ui.LocalisedIcon as Icon
import io.github.shoalapps.common.ui.LocalisedText as Text
import io.github.shoalapps.shoal.AppLanguage
import io.github.shoalapps.shoal.Graph
import io.github.shoalapps.shoal.data.Catalog
import io.github.shoalapps.shoal.data.Changelog
import io.github.shoalapps.shoal.data.Releases
import io.github.shoalapps.shoal.data.ShoalApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** What changed lately in every Cuttle app, newest first. Without [onBack], it is there to stay. */
@Composable
fun ChangesScreen(onBack: (() -> Unit)?, onApp: (ShoalApp) -> Unit) {
    var only by rememberSaveable { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val entries by remember { derivedStateOf { Changelog.timeline() } }
    var typed by rememberSaveable { mutableStateOf("") }
    val words = remember(typed) { ChangeSearch.words(typed) }
    val days = remember(entries, only, words) {
        entries.filter { only == null || it.first.packageName == only }
            .map { (app, note) -> Found(app, note, if (words.isEmpty()) emptyList() else ChangeSearch.matches(note.message.orEmpty(), "${app.name} ${note.build}", words)) }
            .filter { words.isEmpty() || it.changes.isNotEmpty() }
            .groupBy { if (it.note.published > 0) dayOf(it.note.published) else 0L }
    }
    val list = rememberLazyListState()
    val focus = LocalFocusManager.current
    BackHandler(enabled = typed.isNotEmpty()) { typed = "" }
    // What was found starts at the top, wherever you had scrolled to.
    LaunchedEffect(words) { if (words.isNotEmpty()) list.scrollToItem(0) }
    val seenBefore = remember { Graph.store.changesSeen.value }
    LaunchedEffect(attempt) {
        loading = true
        failed = false
        var left = Catalog.apps
        // A connection that comes and goes gets a few chances before you're asked to try again.
        for (pause in listOf(0L, 2_000L, 6_000L)) {
            delay(pause)
            left = left.filter { app ->
                try { Changelog.load(app, Graph.states[app.packageName]?.latest?.build, again = attempt > 0 || pause > 0); false }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { true }
            }
            if (left.isEmpty()) break
        }
        failed = left.isNotEmpty()
        loading = false
    }
    LaunchedEffect(entries) { entries.firstOrNull()?.let { Graph.store.sawChanges(it.second.published) } }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("What's new") },
            navigationIcon = { onBack?.let { IconButton(onClick = it) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } } },
        )
    }) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(top = pad.calculateTopPadding()).wrapContentWidth().widthIn(max = 720.dp),
            state = list,
            contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "search") {
                OutlinedTextField(
                    value = typed, onValueChange = { typed = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(28.dp),
                    placeholder = { Text("Search every change") },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = { if (typed.isNotEmpty()) IconButton(onClick = { typed = "" }) { Icon(Icons.Rounded.Close, "Clear") } },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                )
            }
            item(key = "filter") {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = only == null, onClick = { only = null }, label = { Text("All") })
                    Catalog.apps.forEach { app ->
                        FilterChip(selected = only == app.packageName, onClick = { only = app.packageName }, label = { Text(app.name, localise = false) })
                    }
                }
            }
            if (loading && entries.isEmpty()) item(key = "loading") { FishBar(Modifier.padding(top = 24.dp), behind = MaterialTheme.colorScheme.surface) }
            if (failed && !loading) item(key = "failed") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Couldn't load release notes", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { attempt++ }) { Text("Try again") }
                }
            }
            if (words.isNotEmpty() && days.isEmpty() && !loading) item(key = "nothing") {
                Column(Modifier.padding(horizontal = 4.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("No change mentions that", style = MaterialTheme.typography.titleMedium)
                    if (LocalConfiguration.current.locales[0].language != "en") Text("Release notes are written in English, so search for English words.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            days.forEach { (day, found) ->
                if (day > 0) item(key = "day-$day") {
                    Text(
                        DateUtils.getRelativeTimeSpanString(day, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS, DateUtils.FORMAT_SHOW_DATE).toString(),
                        Modifier.padding(start = 4.dp, top = 12.dp).semantics { heading() }, localise = false,
                        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                    )
                }
                items(found, key = { "${it.app.packageName}-${it.note.build}" }) { (app, note, changes) ->
                    Change(app, note, changes, words, isNew = seenBefore > 0 && note.published > seenBefore, onApp = { onApp(app) })
                }
            }
        }
    }
}

/** A build, and which of its [changes] have what was searched for. */
private data class Found(val app: ShoalApp, val note: Releases.Note, val changes: List<NoteBlock>)

/** One build: its changes in a line each, and in full once tapped. While searching, the [changes] that were [found][words] in full. */
@Composable
private fun Change(app: ShoalApp, note: Releases.Note, changes: List<NoteBlock>, words: List<String>, isNew: Boolean, onApp: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val state = Graph.states[app.packageName]
    val held by Graph.store.heldPackages.collectAsState()
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier
                .clickable(onClickLabel = AppLanguage.text(if (open) "Show less" else "Show more")) { open = !open }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BubblingIcon(app)
                Column(Modifier.padding(start = 14.dp).weight(1f)) {
                    Text(app.name, localise = false, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    val ago = if (note.published > 0) " · " + DateUtils.getRelativeTimeSpanString(note.published, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS) else ""
                    Text(AppLanguage.text("Build ${note.build}") + ago, localise = false, style = MaterialTheme.typography.bodySmall, color = quiet)
                }
                val tag = when {
                    state?.installed == note.build -> "Installed"
                    state?.installed != null && note.build > state.installed && app.packageName !in held && state.latest?.build == note.build -> "Ready to update"
                    isNew -> "New"
                    else -> null
                }
                tag?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
            }
            val message = note.message.orEmpty()
            if (open) {
                remember(message) { NotesMarkdown.parse(message) }.forEach { NoteBlockText(it, words) }
                TextButton(onClick = onApp) { Text("See this app") }
            } else if (words.isNotEmpty()) changes.forEach { NoteBlockText(it, words) }
            else ChangeList(remember(message) { NotesMarkdown.titles(message) })
        }
    }
}

/** Changes in a line each. */
@Composable
internal fun ChangeList(changes: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        changes.forEach {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("•", localise = false, style = MaterialTheme.typography.bodyMedium)
                Text(it, Modifier.weight(1f), localise = false, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
