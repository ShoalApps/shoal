package io.github.shoalapps.shoal

import io.github.shoalapps.shoal.data.ReleaseFeed
import io.github.shoalapps.shoal.ui.NotesMarkdown
import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseFeedTest {
    private val feed = """<?xml version="1.0" encoding="UTF-8"?>
<feed xmlns="http://www.w3.org/2005/Atom" xmlns:media="http://search.yahoo.com/mrss/" xml:lang="en-US">
  <title>Release notes from shoal</title>
  <entry>
    <id>tag:github.com,2008:Repository/1/build-60</id>
    <updated>2026-12-25T23:09:30Z</updated>
    <title>Cuttle Apps 60</title>
    <content type="html">&lt;h2&gt;What&#39;s new&lt;/h2&gt;
&lt;ul&gt;
&lt;li&gt;&lt;strong&gt;Leave while it downloads&lt;/strong&gt; — It carries on &amp;amp; says when it&#39;s ready.&lt;/li&gt;
&lt;li&gt;&lt;strong&gt;Another&lt;/strong&gt; — With &lt;code&gt;code&lt;/code&gt;.&lt;/li&gt;
&lt;/ul&gt;
&lt;p&gt;Install CuttleApps.apk below. Cuttle Apps, formerly Shoal, installs and updates the Cuttle apps.&lt;/p&gt;</content>
  </entry>
  <entry>
    <id>tag:github.com,2008:Repository/1/v1</id>
    <updated>2026-12-24T23:09:30Z</updated>
    <content>Not a build</content>
  </entry>
</feed>"""

    @Test fun readsTheSameNotesAsTheApi() {
        val note = ReleaseFeed.read(feed).single()
        assertEquals(60, note.build)
        assertEquals(1798240170000, note.published)
        assertEquals("- **Leave while it downloads** — It carries on & says when it's ready.\n- **Another** — With `code`.", note.message)
        assertEquals(listOf("Leave while it downloads", "Another"), NotesMarkdown.titles(note.message!!))
    }
}
