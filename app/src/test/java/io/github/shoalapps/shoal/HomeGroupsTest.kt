package io.github.shoalapps.shoal

import io.github.shoalapps.shoal.data.Catalog
import io.github.shoalapps.shoal.data.Installer
import io.github.shoalapps.shoal.data.Installer.ShizukuState
import io.github.shoalapps.shoal.data.Releases
import io.github.shoalapps.shoal.ui.HomeGroup
import io.github.shoalapps.shoal.ui.groupOf
import io.github.shoalapps.shoal.ui.methodNeedsFixing
import io.github.shoalapps.shoal.ui.sharedProblem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeGroupsTest {
    private fun state(installed: Int?, latest: Int?, message: String? = null) =
        AppState(installed, latest?.let { Releases.Release(Catalog.video, it, "", "") }, message = message)

    @Test fun appsAreGroupedByWhatTheyNeed() {
        assertEquals(HomeGroup.READY, groupOf(state(4, 5), held = false))
        assertEquals(HomeGroup.INSTALLED, groupOf(state(4, 5), held = true))
        assertEquals(HomeGroup.INSTALLED, groupOf(state(5, 5), held = false))
        assertEquals(HomeGroup.INSTALLED, groupOf(state(5, null), held = false))
        assertEquals(HomeGroup.NOT_INSTALLED, groupOf(state(null, 5), held = false))
    }

    @Test fun onlyAProblemEveryAppHasIsSaidOnce() {
        assertEquals("Offline", sharedProblem(listOf(state(1, 1, "Offline"), state(null, 1, "Offline"))))
        assertNull(sharedProblem(listOf(state(1, 1, "Offline"), state(1, 1))))
        assertNull(sharedProblem(listOf(state(1, 1), state(1, 1))))
        assertNull(sharedProblem(emptyList()))
    }

    @Test fun silentInstallsAreOnlyMentionedWhenTheyStoppedWorking() {
        val android = Installer.Method.STANDARD
        assertTrue(methodNeedsFixing("auto", ShizukuState.NOT_RUNNING, android))
        assertTrue(methodNeedsFixing("root", ShizukuState.NOT_INSTALLED, android))
        assertFalse(methodNeedsFixing("auto", ShizukuState.NOT_INSTALLED, android))
        assertFalse(methodNeedsFixing("standard", ShizukuState.NOT_RUNNING, android))
        assertFalse(methodNeedsFixing("auto", ShizukuState.READY, Installer.Method.SHIZUKU))
        assertFalse(methodNeedsFixing("auto", ShizukuState.NOT_RUNNING, null))
    }
}
