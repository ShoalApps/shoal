package io.github.shoalapps.shoal.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import io.github.shoalapps.common.ui.LocalisedText as Text
import io.github.shoalapps.shoal.data.Changelog
import io.github.shoalapps.shoal.data.Releases
import io.github.shoalapps.shoal.data.ShoalApp
import kotlinx.coroutines.CancellationException

@Composable
internal fun ReleaseNotes(app: ShoalApp, latestBuild: Int?, modifier: Modifier = Modifier, installedBuild: Int? = null) {
    val entries = Changelog.of(app)
    var failed by remember(app, latestBuild) { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var history by rememberSaveable(app.packageName, latestBuild) { mutableStateOf(false) }

    LaunchedEffect(app, latestBuild, attempt) {
        failed = false
        try {
            Changelog.load(app, latestBuild, again = attempt > 0)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Whatever was kept from last time is still worth showing.
            failed = Changelog.of(app) == null
        }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            failed -> {
                Text("Couldn't load release notes")
                TextButton(onClick = { attempt++ }) { Text("Try again") }
            }
            entries == null -> FishBar()
            entries.isEmpty() -> Text("No releases yet")
            else -> {
                val (shown, older) = splitNotes(entries, installedBuild, latestBuild, atMost = 3)
                shown.forEach { ReleaseNote(it) }
                if (older.isNotEmpty()) {
                    TextButton(onClick = { history = !history }) {
                        Text(if (history) "Hide history" else "Show more history")
                    }
                    if (history) older.forEach { ReleaseNote(it) }
                }
            }
        }
    }
}

/**
 * The notes to show straight away, and those to keep behind the history button. With an update
 * waiting, that's the builds it brings, newest first and no more than [atMost]; otherwise it's just the newest.
 */
internal fun splitNotes(notes: List<Releases.Note>, installedBuild: Int?, latestBuild: Int?, atMost: Int = Int.MAX_VALUE): Pair<List<Releases.Note>, List<Releases.Note>> {
    val update = notes.filter { installedBuild != null && it.build > installedBuild && (latestBuild == null || it.build <= latestBuild) }
    val shown = update.ifEmpty { notes }.take(if (update.isEmpty()) 1 else atMost)
    return shown to notes - shown.toSet()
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
internal fun NoteBlockText(block: NoteBlock, marked: List<String> = emptyList()) {
    val text = marked(styled(block.spans), marked)
    when (block.kind) {
        NoteBlock.Kind.HEADING -> Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, localise = false)
        NoteBlock.Kind.BULLET -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("•", localise = false)
            Text(text, Modifier.weight(1f), localise = false)
        }
        NoteBlock.Kind.PARAGRAPH -> Text(text, localise = false)
    }
}

/** [text] with [words] standing out in it. */
@Composable
private fun marked(text: AnnotatedString, words: List<String>): AnnotatedString {
    if (words.isEmpty()) return text
    val mark = SpanStyle(background = MaterialTheme.colorScheme.tertiaryContainer, color = MaterialTheme.colorScheme.onTertiaryContainer)
    return buildAnnotatedString {
        append(text)
        ChangeSearch.ranges(text.text, words).forEach { addStyle(mark, it.first, it.last + 1) }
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
