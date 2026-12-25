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

    @Test fun aChangeIsListedUnderTheBuildThatFirstHadIt() {
        val again = listOf(
            Note(4, "- **New** — Only here.\n- **Old** — Said\n  before."),
            Note(3, "- **Old** — Said before.\n\nThanks for reading."),
            Note(2, "### Changes\n- **Old** — Said before."),
            Note(1, "- **Old** — Said before."),
        )
        assertEquals(listOf("- **New** — Only here.", "Thanks for reading.", null, "- **Old** — Said before."), Changelog.withoutRepeats(again).map { it.message })
        // The same title for something else isn't a repeat.
        val reworded = listOf(Note(2, "- **Smaller touches** — Two."), Note(1, "- **Smaller touches** — One."))
        assertEquals(reworded, Changelog.withoutRepeats(reworded))
    }

    @Test fun whatAPreReleaseSaidIsStillSaidToThoseWhoDoNotGetIt() {
        val notes = listOf(Note(2, "- **Fix** — It works."), Note(1, "- **Fix** — It works.", prerelease = true))
        assertEquals(notes, Changelog.withoutRepeats(notes))
    }

    @Test fun anUpdateThatDidNotGoInWaitsADayInTheBackground() {
        val hour = 60 * 60 * 1000L
        assertTrue(UpdateWorker.worthTrying(null, 9, 0))
        assertFalse(UpdateWorker.worthTrying(9 to 0L, 9, hour))
        assertTrue(UpdateWorker.worthTrying(9 to 0L, 9, 24 * hour))
        assertTrue(UpdateWorker.worthTrying(8 to 0L, 9, hour))
    }
}
