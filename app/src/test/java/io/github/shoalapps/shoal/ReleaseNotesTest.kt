package io.github.shoalapps.shoal

import io.github.shoalapps.shoal.data.Releases.Note
import io.github.shoalapps.shoal.ui.splitNotes
import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseNotesTest {
    private fun split(installed: Int?, latest: Int?, vararg builds: Int): Pair<List<Int>, List<Int>> {
        val (shown, history) = splitNotes(builds.map { Note(it, null) }, installed, latest)
        return shown.map { it.build } to history.map { it.build }
    }

    @Test fun everyBuildAnUpdateBringsIsShown() {
        assertEquals(listOf(9, 8, 6) to listOf(5, 4), split(5, 9, 9, 8, 6, 5, 4))
        assertEquals(listOf(9, 8) to emptyList<Int>(), split(3, 9, 9, 8))
        assertEquals(listOf(9, 8) to listOf(7), split(7, null, 9, 8, 7))
    }

    @Test fun onlyTheNewestIsShownWithNothingToUpdate() {
        assertEquals(listOf(9) to listOf(8, 7), split(null, 9, 9, 8, 7))
        assertEquals(listOf(9) to listOf(8, 7), split(9, 9, 9, 8, 7))
        assertEquals(listOf(9) to listOf(8), split(12, 9, 9, 8))
        assertEquals(emptyList<Int>() to emptyList<Int>(), split(3, 9))
    }

    @Test fun buildsTheChannelDoesNotOfferYetWaitInTheHistory() {
        assertEquals(listOf(8, 7) to listOf(9, 6), split(6, 8, 9, 8, 7, 6))
    }

    @Test fun aLongListOfMissedBuildsIsCutShort() {
        val (shown, history) = splitNotes(listOf(9, 8, 7, 6, 5).map { Note(it, null) }, 5, 9, atMost = 2)
        assertEquals(listOf(9, 8), shown.map { it.build })
        assertEquals(listOf(7, 6, 5), history.map { it.build })
    }
}
