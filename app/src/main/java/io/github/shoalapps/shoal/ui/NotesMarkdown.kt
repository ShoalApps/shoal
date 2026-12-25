package io.github.shoalapps.shoal.ui

/** A run of text in one style. [link] is always an https address. */
internal data class NoteSpan(val text: String, val bold: Boolean = false, val code: Boolean = false, val link: String? = null)

internal data class NoteBlock(val kind: Kind, val spans: List<NoteSpan>) {
    enum class Kind { HEADING, BULLET, PARAGRAPH }
}

/**
 * The small part of Markdown that release notes use: headings, bullets, bold, code and links.
 * Anything else, or anything malformed, stays as the text it was written as.
 */
internal object NotesMarkdown {
    private val heading = Regex("""#{1,6}\s+(.+)""")
    private val bullet = Regex("""[*+•\-]\s+(.+)""")

    /** The changes in some notes, one line each: a bullet's bold title if it has one, or all of it. Upkeep nobody would notice is left out. */
    fun titles(markdown: String): List<String> {
        val blocks = parse(markdown)
        val changes = listOf(NoteBlock.Kind.BULLET, NoteBlock.Kind.PARAGRAPH, NoteBlock.Kind.HEADING)
            .map { kind -> blocks.filter { it.kind == kind } }.firstOrNull { it.isNotEmpty() }.orEmpty()
        return changes.map { block ->
            val spans = block.spans.dropWhile { it.text.isBlank() }
            spans.takeWhile { it.bold }.ifEmpty { spans }.joinToString("") { it.text }.trim().removeSuffix(":").trim()
        }.filter { it.isNotEmpty() && !upkeep.containsMatchIn(it) }
    }

    /** Every bullet in some notes, in full, for telling whether two builds say the same thing. */
    fun bullets(markdown: String): Set<String> =
        parse(markdown).filter { it.kind == NoteBlock.Kind.BULLET }.map(::words).toSet()

    /** Some notes without the bullets that are in [said], or null if those were all they had. */
    fun without(markdown: String, said: Set<String>): String? {
        if (bullets(markdown).none { it in said }) return markdown
        // Each bullet with the lines that carry it on, and whatever stands between them.
        val parts = mutableListOf(mutableListOf<String>())
        for (line in markdown.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || bullet.matches(trimmed) || heading.matches(trimmed)) parts += mutableListOf<String>()
            parts.last() += line
        }
        val left = parts.filterNot { part -> parse(part.joinToString("\n")).any { it.kind == NoteBlock.Kind.BULLET && words(it) in said } }
            .flatten().joinToString("\n").trim()
        return left.takeIf { rest -> parse(rest).any { it.kind != NoteBlock.Kind.HEADING } }
    }

    private fun words(block: NoteBlock) = block.spans.joinToString("") { it.text }.trim()

    private val upkeep = Regex("""^(Follow shoal-common |Bump |Merge |This build uses the same source)""")

    fun parse(markdown: String): List<NoteBlock> {
        val blocks = mutableListOf<NoteBlock>()
        var kind = NoteBlock.Kind.PARAGRAPH
        val text = StringBuilder()
        fun finish() {
            if (text.isNotEmpty()) blocks += NoteBlock(kind, spans(text.toString()))
            text.clear()
            kind = NoteBlock.Kind.PARAGRAPH
        }
        markdown.lineSequence().map { it.trim() }.forEach { line ->
            val title = heading.matchEntire(line)
            val item = bullet.matchEntire(line)
            when {
                line.isEmpty() -> finish()
                title != null -> {
                    finish()
                    blocks += NoteBlock(NoteBlock.Kind.HEADING, spans(title.groupValues[1]))
                }
                item != null -> {
                    finish()
                    kind = NoteBlock.Kind.BULLET
                    text.append(item.groupValues[1])
                }
                // A line that starts nothing new carries on the bullet or paragraph above it.
                else -> {
                    if (text.isNotEmpty()) text.append(' ')
                    text.append(line)
                }
            }
        }
        finish()
        return blocks
    }

    fun spans(text: String): List<NoteSpan> = mutableListOf<NoteSpan>().also { read(text, NoteSpan(""), it) }

    /** Adds [text] to [out], with [style] being what surrounds it. */
    private fun read(text: String, style: NoteSpan, out: MutableList<NoteSpan>) {
        val plain = StringBuilder()
        fun flush() {
            if (plain.isNotEmpty()) out += style.copy(text = plain.toString())
            plain.clear()
        }
        var i = 0
        while (i < text.length) {
            if (text[i] == '`') {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    flush()
                    out += style.copy(text = text.substring(i + 1, end), code = true)
                    i = end + 1
                    continue
                }
            } else if (!style.bold && text.startsWith("**", i)) {
                val end = text.indexOf("**", i + 2)
                val inner = if (end > 0) text.substring(i + 2, end) else ""
                if (inner.isNotEmpty() && !inner.first().isWhitespace() && !inner.last().isWhitespace()) {
                    flush()
                    read(inner, style.copy(bold = true), out)
                    i = end + 2
                    continue
                }
                // Both asterisks, so the second isn't taken for the start of another pair.
                plain.append("**")
                i += 2
                continue
            } else if (style.link == null && text[i] == '[') {
                val link = linkAt(text, i)
                if (link != null) {
                    flush()
                    // Other kinds of address keep their words but can't be opened.
                    val safe = link.url.takeIf { it.startsWith("https://", ignoreCase = true) && it.length > "https://".length }
                    read(link.label, style.copy(link = safe), out)
                    i = link.end
                    continue
                }
            }
            plain.append(text[i])
            i++
        }
        flush()
    }

    private class Link(val label: String, val url: String, val end: Int)

    /** The [label](address) starting at [start], or null if it isn't a whole one. */
    private fun linkAt(text: String, start: Int): Link? {
        var close = start + 1
        while (close < text.length && text[close] != ']') {
            if (text[close] == '[') return null
            close++
        }
        if (close == start + 1 || !text.startsWith("](", close)) return null
        // Addresses may hold brackets of their own, as Wikipedia's do.
        var depth = 1
        var end = close + 2
        while (end < text.length) {
            when {
                text[end].isWhitespace() || text[end] == '[' -> return null
                text[end] == '(' -> depth++
                text[end] == ')' -> depth--
            }
            if (depth == 0) return Link(text.substring(start + 1, close), text.substring(close + 2, end), end + 1)
            end++
        }
        return null
    }
}
