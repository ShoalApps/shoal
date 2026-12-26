package io.github.shoalapps.shoal

import io.github.shoalapps.shoal.data.InUse
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InUseTest {
    @Test fun olderAndroidWaitsForAQuietPhone() {
        assertTrue(InUse.maybe(screenOn = true, playing = false))
        // Listening with the screen off.
        assertTrue(InUse.maybe(screenOn = false, playing = true))
        assertFalse(InUse.maybe(screenOn = false, playing = false))
    }

    @Test fun asksForATapAfterADay() {
        val now = 100 * InUse.PATIENCE
        assertFalse(InUse.waitedLongEnough(null, now))
        assertFalse(InUse.waitedLongEnough(now - InUse.PATIENCE / 2, now))
        assertTrue(InUse.waitedLongEnough(now - InUse.PATIENCE, now))
    }
}
