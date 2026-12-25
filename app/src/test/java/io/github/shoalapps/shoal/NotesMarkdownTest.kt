package io.github.shoalapps.shoal

import io.github.shoalapps.shoal.ui.NoteBlock
import io.github.shoalapps.shoal.ui.NoteBlock.Kind.BULLET
import io.github.shoalapps.shoal.ui.NoteBlock.Kind.HEADING
import io.github.shoalapps.shoal.ui.NoteBlock.Kind.PARAGRAPH
import io.github.shoalapps.shoal.ui.NoteSpan
import io.github.shoalapps.shoal.ui.NotesMarkdown
import org.junit.Assert.assertEquals
import org.junit.Test

class NotesMarkdownTest {
    private fun plain(text: String) = listOf(NoteSpan(text))

    @Test fun releaseNotesBecomeHeadingsBulletsAndParagraphs() {
        assertEquals(
            listOf(
                NoteBlock(HEADING, plain("Fixes")),
                NoteBlock(BULLET, listOf(NoteSpan("Pitch black", bold = true), NoteSpan(" — A new switch"))),
                NoteBlock(BULLET, plain("Follow shoal-common 1.0.5")),
                NoteBlock(PARAGRAPH, plain("Thanks for the reports.")),
            ),
            NotesMarkdown.parse("## Fixes\r\n\r\n- **Pitch black** — A new switch\r\n* Follow shoal-common 1.0.5\r\n\r\nThanks for the reports."),
        )
    }

    @Test fun wrappedLinesJoinWhatTheyCarryOn() {
        assertEquals(
            listOf(NoteBlock(BULLET, plain("one two")), NoteBlock(PARAGRAPH, plain("three four"))),
            NotesMarkdown.parse("- one\n  two\n\nthree\nfour"),
        )
        assertEquals(emptyList<NoteBlock>(), NotesMarkdown.parse(" \n\n"))
    }

    @Test fun codeKeepsItsContentsAsWritten() {
        assertEquals(listOf(NoteSpan("Run "), NoteSpan("a **b** [c](d)", code = true), NoteSpan(" now")), NotesMarkdown.spans("Run `a **b** [c](d)` now"))
        assertEquals(listOf(NoteSpan("Use ", bold = true), NoteSpan("x", bold = true, code = true)), NotesMarkdown.spans("**Use `x`**"))
    }

    @Test fun onlySecureLinksCanBeOpened() {
        assertEquals(listOf(NoteSpan("See "), NoteSpan("this", link = "https://a.org/b_(c)"), NoteSpan(".")), NotesMarkdown.spans("See [this](https://a.org/b_(c))."))
        assertEquals(listOf(NoteSpan("this", bold = true, link = "https://a.org")), NotesMarkdown.spans("[**this**](https://a.org)"))
        listOf("http://a.org", "javascript:alert(1)", "intent://a", "https://", "", "/issues").forEach {
            assertEquals(plain("this"), NotesMarkdown.spans("[this]($it)"))
        }
    }

    @Test fun malformedMarkdownStaysAsWritten() {
        listOf(
            "**", "****", "**open", "2 ** 3 ** 4", "`", "``", "`open", "[", "[]", "[a]", "[a](", "[a](https://a.org", "[](https://a.org)",
            "[a](https://a b)", "]()", "[[[[", "a * b", "snake_case",
        ).forEach { assertEquals(it, NotesMarkdown.spans(it).joinToString("") { span -> span.text }) }
        listOf("#", "##", "-", "*", "#5 fixed", "-5 degrees").forEach { assertEquals(listOf(NoteBlock(PARAGRAPH, plain(it))), NotesMarkdown.parse(it)) }
        assertEquals(listOf(NoteSpan("[a "), NoteSpan("b", link = "https://b.org")), NotesMarkdown.spans("[a [b](https://b.org)"))
    }

    @Test fun noScrambledInputCrashes() {
        val random = kotlin.random.Random(1)
        val pieces = listOf("**", "*", "`", "[", "]", "(", ")", "](", "https://a", "#", "# ", "- ", "\n", "\r", " ", "é", "🐟", "a")
        repeat(20_000) { NotesMarkdown.parse(List(random.nextInt(12)) { pieces.random(random) }.joinToString("")) }
        listOf("[", "[a](", "**a ", "`", "(", "- ").forEach { NotesMarkdown.parse(it.repeat(50_000)) }
    }

    @Test fun eachChangeIsOneLine() {
        assertEquals(listOf("Now with RSS and Lemmy", "More"), NotesMarkdown.titles("- **Now with RSS and Lemmy** — Follow any website.\n- **More** — Things."))
        assertEquals(listOf("Smaller downloads"), NotesMarkdown.titles("Smaller downloads"))
        assertEquals(emptyList<String>(), NotesMarkdown.titles("### Changes\n\n- Follow shoal-common 1.0.6"))
        assertEquals(emptyList<String>(), NotesMarkdown.titles(""))
    }
}
