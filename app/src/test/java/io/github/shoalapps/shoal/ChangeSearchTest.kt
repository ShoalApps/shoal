package io.github.shoalapps.shoal

import io.github.shoalapps.shoal.ui.ChangeSearch
import org.junit.Assert.assertEquals
import org.junit.Test

class ChangeSearchTest {
    private val notes = """
        ## What's new
        - **Subtitles that stay** — Your subtitle language is remembered.
        - **A café theme** — Warm colours for the player.
    """.trimIndent()

    private fun found(typed: String) = ChangeSearch.matches(notes, "CuttleTube 120", ChangeSearch.words(typed)).map { it.spans.first().text }

    @Test
    fun `finds a change by words anywhere in it`() {
        assertEquals(listOf("Subtitles that stay"), found("language SUBTITLE"))
        assertEquals(listOf("A café theme"), found("cafe"))
        assertEquals(listOf("A café theme"), found("Café player"))
        assertEquals(emptyList<String>(), found("subtitle player"))
    }

    @Test
    fun `the app's name narrows it down, and headings aren't changes`() {
        assertEquals(listOf("A café theme"), found("cuttletube colours"))
        assertEquals(2, found("cuttletube").size)
        assertEquals(2, found("120").size)
        assertEquals(emptyList<String>(), found("what's new"))
    }

    @Test
    fun `marks each word where it stands`() {
        assertEquals(listOf(2..5, 7..11), ChangeSearch.ranges("A café theme", ChangeSearch.words("theme cafe")))
        assertEquals(listOf(0..3), ChangeSearch.ranges("abcd", listOf("abc", "bcd")))
        assertEquals(listOf(0..1, 3..4), ChangeSearch.ranges("ab ab", listOf("ab")))
        assertEquals(emptyList<IntRange>(), ChangeSearch.ranges("abc", emptyList()))
    }
}
