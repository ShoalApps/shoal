package io.github.shoalapps.shoal.ui

import java.text.Normalizer

/** Finds words in release notes, whatever their capitals and accents. */
internal object ChangeSearch {
    /** What was typed, as the separate words to look for. */
    fun words(typed: String): List<String> = fold(typed).split(Regex("""\s+""")).filter { it.isNotEmpty() }.distinct()

    /**
     * The changes in some notes that have every one of [words], in the change or in [about], which is
     * the app's name and build. Words that are all in [about] find every change.
     */
    fun matches(markdown: String, about: String, words: List<String>): List<NoteBlock> {
        val left = fold(about).let { name -> words.filter { it !in name } }
        return NotesMarkdown.parse(markdown).filter { block ->
            block.kind != NoteBlock.Kind.HEADING && fold(block.spans.joinToString("") { it.text }).let { text -> left.all { it in text } }
        }
    }

    /** Where [words] are in [text], in order and joined up where they touch. */
    fun ranges(text: String, words: List<String>): List<IntRange> {
        val plain = fold(text)
        val found = words.filter { it.isNotEmpty() }.flatMap { word ->
            generateSequence(plain.indexOf(word)) { plain.indexOf(word, it + word.length) }.takeWhile { it >= 0 }.map { it until it + word.length }
        }.sortedBy { it.first }
        return found.fold(emptyList()) { all, next ->
            val last = all.lastOrNull()
            if (last != null && next.first <= last.last + 1) all.dropLast(1) + listOf(last.first..maxOf(last.last, next.last)) else all + listOf(next)
        }
    }

    /** Small letters without accents. Each letter stays one letter, so places in it are places in the original. */
    private fun fold(text: String): String = buildString(text.length) {
        text.forEach { append(if (it.code < 128) it.lowercaseChar() else Normalizer.normalize(it.toString(), Normalizer.Form.NFD)[0].lowercaseChar()) }
    }
}
