package io.github.shoalapps.shoal

import io.github.shoalapps.shoal.data.Changelog
import io.github.shoalapps.shoal.data.Releases.Note
import io.github.shoalapps.shoal.data.UpdateWorker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChangelogTest {
    private val notes = listOf(
        Note(9, "- **Nine** — Newest."),
        Note(8, "- **Eight** — One.\n- **Both** — Two."),
        Note(7, "- Follow shoal-common 1.0.7"),
        Note(6, "- **Both** — Said again."),
        Note(5, null),
    )

    @Test fun anUpdateBringsEveryBuildSinceTheInstalledOne() {
        assertEquals(listOf("Nine", "Eight", "Both"), Changelog.changesBetween(notes, 5, 9))
        assertEquals(listOf("Nine"), Changelog.changesBetween(notes, 8, 9))
        assertEquals(emptyList<String>(), Changelog.changesBetween(notes, 9, 9))
    }

    @Test fun buildsTheChannelDoesNotOfferYetAreLeftOut() {
        assertEquals(listOf("Eight", "Both"), Changelog.changesBetween(notes, 7, 8))
    }

    @Test fun anAppThatIsNotInstalledOnlyShowsItsNewestBuild() {
        assertEquals(listOf("Nine"), Changelog.changesBetween(notes, null, 9))
    }

    @Test fun anUpdateThatDidNotGoInWaitsADayInTheBackground() {
        val hour = 60 * 60 * 1000L
        assertTrue(UpdateWorker.worthTrying(null, 9, 0))
        assertFalse(UpdateWorker.worthTrying(9 to 0L, 9, hour))
        assertTrue(UpdateWorker.worthTrying(9 to 0L, 9, 24 * hour))
        assertTrue(UpdateWorker.worthTrying(8 to 0L, 9, hour))
    }
}
