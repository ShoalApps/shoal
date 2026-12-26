package io.github.shoalapps.shoal

import io.github.shoalapps.shoal.ui.tideTitle
import org.junit.Assert.assertEquals
import org.junit.Test

class TideTest {
    private fun title(problem: String? = null, ready: Int = 0, checking: Boolean = false, before: Boolean = true, current: Boolean = true) = tideTitle(problem, ready, checking, before, current)

    @Test fun saysHowThingsStand() {
        assertEquals("All your apps are up to date", title())
        assertEquals("1 update ready", title(ready = 1))
        assertEquals("3 updates ready", title(ready = 3, checking = true))
        assertEquals("Offline", title(problem = "Offline", ready = 2))
    }

    @Test fun onlyPromisesWhatItKnows() {
        assertEquals("Checking…", title(checking = true, before = false, current = false))
        // An update to a version that's being kept, or an app GitHub said nothing about.
        assertEquals("No updates waiting", title(current = false))
        assertEquals("All your apps are up to date", title(checking = true))
    }
}
