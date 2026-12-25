package io.github.shoalapps.shoal.data

import org.w3c.dom.Element
import java.time.Instant
import javax.xml.parsers.DocumentBuilderFactory

/**
 * GitHub's public feed of a repository's latest releases. Its API only answers so often for each
 * address, and a mobile network can have a whole town behind one, so this is the other way to the
 * release notes. It lists fewer builds and doesn't say which are pre-releases.
 */
internal object ReleaseFeed {
    fun read(xml: String): List<Releases.Note> {
        val entries = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xml.byteInputStream()).getElementsByTagName("entry")
        return (0 until entries.length).mapNotNull { index ->
            val entry = entries.item(index) as Element
            fun of(tag: String) = entry.getElementsByTagName(tag).item(0)?.textContent.orEmpty()
            val build = Releases.notedBuild(of("id").substringAfterLast('/'), draft = false) ?: return@mapNotNull null
            val published = runCatching { Instant.parse(of("updated")).toEpochMilli() }.getOrDefault(0L)
            Releases.Note(build, Releases.releaseMessage(markdownOf(of("content"))), published, prerelease = true)
        }.distinctBy { it.build }.sortedByDescending { it.build }
    }

    /** The Markdown that release notes were written in, from the page GitHub made of it. */
    fun markdownOf(html: String): String = html
        .replace(Regex("""\s*\n\s*"""), " ")
        .replace(Regex("""<h[1-6][^>]*>"""), "\n\n## ").replace(Regex("""</h[1-6]>"""), "\n\n")
        .replace(Regex("""<li[^>]*>\s*(<p[^>]*>)?"""), "\n- ")
        .replace(Regex("""<p[^>]*>|</p>|</?[uo]l[^>]*>"""), "\n\n")
        .replace(Regex("""<br[^>]*>"""), "\n")
        .replace(Regex("""</?(strong|b)>"""), "**")
        .replace(Regex("""</?(code|tt)[^>]*>"""), "`")
        .replace(Regex("""<a [^>]*href="(https://[^"]*)"[^>]*>(.*?)</a>"""), "[$2]($1)")
        .replace(Regex("""<[^>]*>"""), "")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ").replace("&amp;", "&")
        .lines().joinToString("\n") { it.trim() }
        .replace(Regex("""\n{3,}"""), "\n\n").trim()
}
