package io.github.shoalapps.shoal

import io.github.shoalapps.shoal.data.Catalog
import io.github.shoalapps.shoal.data.Feedback
import io.github.shoalapps.shoal.data.HistoryEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedbackTest {
    @Test fun fillsInTheForm() {
        assertEquals(
            "https://github.com/ShoalApps/angelfish/issues/new?template=bug.yml&app=CuttleTube&build=124&android=Android+16&phone=Google+Pixel+9",
            Feedback.problem(Catalog.video, 124, "16", "Google Pixel 9", null),
        )
        assertEquals("https://github.com/ShoalApps/shoal/issues/new?template=idea.yml&app=Cuttle+Apps", Feedback.idea(Catalog.manager))
    }

    @Test fun aFailureCannotAddFieldsOfItsOwn() {
        val address = Feedback.problem(Catalog.video, null, "16", "Phone", "Bad & odd #1 = ?" + "x".repeat(5000))
        assertTrue("extra=The+last+install+or+update+failed%3A+Bad+%26+odd+%231+%3D+%3Fxxx" in address)
        assertTrue("build=Not+installed" in address)
        assertFalse('#' in address)
        assertTrue(address.length < 2000)
    }

    @Test fun onlyAFailureThatStillStandsCounts() {
        fun entry(kind: HistoryEntry.Kind, message: String? = null, app: String = Catalog.video.packageName) = HistoryEntry(0, app, "", kind, message = message)
        val failed = entry(HistoryEntry.Kind.FAILED, "No space")
        assertEquals("No space", Feedback.lastFailure(Catalog.video, listOf(entry(HistoryEntry.Kind.UPDATED, app = "other"), failed)))
        assertEquals(null, Feedback.lastFailure(Catalog.video, listOf(entry(HistoryEntry.Kind.UPDATED), failed)))
        assertEquals(null, Feedback.lastFailure(Catalog.social, listOf(failed)))
    }

    @Test fun namesThePhoneOnce() {
        assertEquals("Google Pixel 9", Feedback.phone("google", "Pixel 9"))
        assertEquals("OnePlus 13", Feedback.phone("OnePlus", "OnePlus 13"))
    }
}
