package io.github.shoalapps.shoal.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.shoalapps.shoal.Graph
import io.github.shoalapps.common.ui.LocalisedText as Text
import io.github.shoalapps.shoal.data.Channel
import io.github.shoalapps.shoal.data.Releases
import io.github.shoalapps.shoal.data.ShoalApp
import kotlinx.coroutines.CancellationException

@Composable
internal fun ReleaseNotes(app: ShoalApp, latestBuild: Int?, onClose: () -> Unit, installedBuild: Int? = null) {
    var notes by remember(app, latestBuild) { mutableStateOf<List<Releases.Note>?>(null) }
    var failed by remember(app, latestBuild) { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var history by rememberSaveable(app.packageName, latestBuild) { mutableStateOf(false) }

    LaunchedEffect(app, latestBuild, attempt) {
        failed = false
        try {
            val channel = Channel.of(Graph.store.settings.value.channel)
            notes = Releases.notes(Graph.http, app, includePrereleases = channel == Channel.NIGHTLY)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }

    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("What's new", style = MaterialTheme.typography.titleMedium)
        val entries = notes
        when {
            failed -> {
                Text("Couldn't load release notes")
                TextButton(onClick = { attempt++ }) { Text("Try again") }
            }
            entries == null -> Text("Loading release notes…")
            entries.isEmpty() -> Text("No releases yet")
            else -> {
                val (shown, older) = splitNotes(entries, installedBuild, latestBuild)
                shown.forEach { ReleaseNote(it) }
                if (older.isNotEmpty()) {
                    TextButton(onClick = { history = !history }) {
                        Text(if (history) "Hide history" else "Show more history")
                    }
                    if (history) older.forEach { ReleaseNote(it) }
                }
            }
        }
        TextButton(onClick = onClose) { Text("Close") }
    }
}

/**
 * The notes to show straight away, and those to keep behind the history button. With an update
 * waiting, that's every build it brings; otherwise it's just the newest.
 */
internal fun splitNotes(notes: List<Releases.Note>, installedBuild: Int?, latestBuild: Int?): Pair<List<Releases.Note>, List<Releases.Note>> {
    val (update, others) = notes.partition { installedBuild != null && it.build > installedBuild && (latestBuild == null || it.build <= latestBuild) }
    return if (update.isEmpty()) notes.take(1) to notes.drop(1) else update to others
}

@Composable
private fun ReleaseNote(note: Releases.Note) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Build ${note.build}", style = MaterialTheme.typography.labelLarge)
        if (note.message == null) Text("Minor bug fixes")
        else remember(note.message) { NotesMarkdown.parse(note.message) }.forEach { NoteBlockText(it) }
    }
}

@Composable
private fun NoteBlockText(block: NoteBlock) {
    val text = styled(block.spans)
    when (block.kind) {
        NoteBlock.Kind.HEADING -> Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, localise = false)
        NoteBlock.Kind.BULLET -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("•", localise = false)
            Text(text, Modifier.weight(1f), localise = false)
        }
        NoteBlock.Kind.PARAGRAPH -> Text(text, localise = false)
    }
}

@Composable
private fun styled(spans: List<NoteSpan>): AnnotatedString {
    val linkStyle = SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline)
    val codeBackground = MaterialTheme.colorScheme.surfaceVariant
    return buildAnnotatedString {
        spans.forEach { span ->
            val style = SpanStyle(
                fontWeight = if (span.bold) FontWeight.Bold else null,
                fontFamily = if (span.code) FontFamily.Monospace else null,
                background = if (span.code) codeBackground else Color.Unspecified,
            )
            if (span.link == null) withStyle(style) { append(span.text) }
            else withLink(LinkAnnotation.Url(span.link, TextLinkStyles(linkStyle))) { withStyle(style) { append(span.text) } }
        }
    }
}
