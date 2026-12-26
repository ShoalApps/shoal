@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.shoalapps.shoal.ui

import android.text.format.DateUtils
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.shoalapps.common.ui.LocalisedIcon as Icon
import io.github.shoalapps.common.ui.LocalisedText as Text
import io.github.shoalapps.shoal.AppLanguage
import io.github.shoalapps.shoal.Graph
import io.github.shoalapps.shoal.data.Catalog
import io.github.shoalapps.shoal.data.Changelog
import io.github.shoalapps.shoal.data.HistoryEntry
import java.time.Instant
import java.time.ZoneId

/** Every install, update and failure Cuttle Apps has recorded on this phone, newest first. */
@Composable
fun UpdateHistoryScreen(onBack: () -> Unit) {
    val history by Graph.store.history.collectAsState()
    var confirmClear by rememberSaveable { mutableStateOf(false) }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Update history") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
            actions = {
                if (history.isNotEmpty()) IconButton(onClick = { confirmClear = true }) { Icon(Icons.Rounded.Delete, "Clear history") }
            },
        )
    }) { pad ->
        if (history.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(pad).padding(32.dp), contentAlignment = Alignment.Center) {
                Text("Installs, updates and failures will appear here.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            val days = remember(history) { history.groupBy { dayOf(it.time) } }
            LazyColumn(
                Modifier.fillMaxSize().padding(top = pad.calculateTopPadding()).wrapContentWidth().widthIn(max = 720.dp),
                contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                days.forEach { (day, entries) ->
                    item(key = "day-$day") {
                        Text(
                            DateUtils.getRelativeTimeSpanString(day, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS, DateUtils.FORMAT_SHOW_DATE).toString(),
                            Modifier.padding(start = 4.dp, top = 12.dp).semantics { heading() }, localise = false,
                            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    itemsIndexed(entries, key = { i, e -> "${e.time}-${e.packageName}-$i" }) { _, entry -> HistoryCard(entry) }
                }
            }
        }
    }

    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear update history?") },
        text = { Text("This only removes the list. Your apps stay as they are.") },
        confirmButton = { TextButton(onClick = { Graph.store.clearHistory(); confirmClear = false }) { Text("Clear") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
    )
}

/** The start of the day [time] was in. */
internal fun dayOf(time: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
    Instant.ofEpochMilli(time).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()

/** One install, update or failure, with what it brought. */
@Composable
private fun HistoryCard(entry: HistoryEntry) {
    val context = LocalContext.current
    val app = Catalog.of(entry.packageName)
    val failed = entry.kind == HistoryEntry.Kind.FAILED
    val status = AppLanguage.text(
        when (entry.kind) {
            HistoryEntry.Kind.INSTALLED -> "Installed"
            HistoryEntry.Kind.UPDATED -> "Updated"
            HistoryEntry.Kind.FAILED -> if (entry.fromBuild == null) "Couldn't install" else "Couldn't update"
        },
    )
    val builds = when {
        entry.fromBuild != null && entry.toBuild != null && entry.fromBuild != entry.toBuild -> "${entry.fromBuild} → ${entry.toBuild}"
        entry.toBuild != null -> "${entry.toBuild}"
        else -> null
    }
    val details = listOfNotNull(
        status,
        builds?.let { "${AppLanguage.text("Build")} $it" },
        if (entry.background) AppLanguage.text("Automatic") else null,
    ).joinToString(" · ")
    val changes = if (app == null || failed || entry.toBuild == null) emptyList() else Changelog.changes(app, entry.fromBuild, entry.toBuild)
    var open by rememberSaveable { mutableStateOf(false) }
    val more = changes.size > FEW

    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier
                .then(if (more) Modifier.clickable(onClickLabel = AppLanguage.text(if (open) "Show less" else "Show more")) { open = !open } else Modifier)
                .animateContentSize()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                app?.let { BubblingIcon(it, 44.dp) }
                Column(Modifier.weight(1f)) {
                    Text(app?.name ?: entry.name, localise = false, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(details, localise = false, style = MaterialTheme.typography.bodySmall, color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    DateUtils.formatDateTime(context, entry.time, DateUtils.FORMAT_SHOW_TIME), localise = false,
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            entry.message?.let { Text(AppLanguage.text(it), localise = false, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
            if (changes.isNotEmpty()) ChangeList(if (open) changes else changes.take(FEW))
            if (more && !open) Text("Show ${changes.size - FEW} more", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/** How many changes are listed before the rest take a tap. */
private const val FEW = 3
