package io.github.shoalapps.shoal

import io.github.shoalapps.shoal.data.ReleaseFeed
import org.junit.Test

/** One look at GitHub's real feed. */
class LiveFeedTest {
    @Test fun live() {
        for (repo in listOf("shoal", "angelfish")) {
            val xml = java.net.URI("https://github.com/ShoalApps/$repo/releases.atom").toURL().readText()
            val notes = ReleaseFeed.read(xml)
            throw AssertionError("LIVE ${notes.size} ${notes.map { it.build to it.published }}\n${notes.first().message}\nRAW " + xml.take(2500))
        }
    }
}
