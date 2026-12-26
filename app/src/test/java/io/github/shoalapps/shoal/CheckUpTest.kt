package io.github.shoalapps.shoal

import io.github.shoalapps.shoal.data.CheckUp
import io.github.shoalapps.shoal.data.CheckUp.Facts
import io.github.shoalapps.shoal.data.CheckUp.Fix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckUpTest {
    private val hour = 60 * 60 * 1000L
    private val now = 1000 * hour
    private fun findings(facts: Facts) = CheckUp.findings(facts, now, ago = { "${(now - it) / hour} hours ago" }, amount = { "$it B" })
    private fun fixes(facts: Facts) = findings(facts).mapNotNull { it.fix }

    @Test fun nothingWrongNeedsNothing() {
        assertEquals(emptyList<Fix>(), fixes(Facts(lastHourly = now - hour, installedFor = 100 * hour)))
        // Just installed: the first check hasn't had its turn.
        assertEquals(emptyList<Fix>(), fixes(Facts(installedFor = hour)))
        // Not known yet isn't wrong.
        assertEquals(emptyList<Fix>(), fixes(Facts(githubAnswers = null)))
    }

    @Test fun onlyNamesTheCause() {
        // GitHub can't answer without a connection.
        assertEquals(listOf(Fix.INTERNET), fixes(Facts(online = false, githubAnswers = false)))
        assertEquals(listOf(Fix.DATA_SAVER), fixes(Facts(dataSaver = true, waitsForWifi = true, githubAnswers = false)))
        assertEquals(listOf(Fix.TRY_AGAIN), fixes(Facts(githubAnswers = false)))
        // With automatic updates off, what the hourly check needs doesn't matter.
        assertEquals(listOf(Fix.AUTOMATIC), fixes(Facts(automatic = false, batteryUnlimited = false, installedFor = 100 * hour)))
        assertEquals(listOf(Fix.APP_PAGE), fixes(Facts(backgroundBlocked = true, batteryUnlimited = false)))
    }

    @Test fun noticesAStoppedCheck() {
        assertEquals(listOf(Fix.APP_PAGE), fixes(Facts(lastHourly = now - 30 * hour, installedFor = 100 * hour)))
        assertEquals(listOf(Fix.APP_PAGE), fixes(Facts(lastHourly = 0, installedFor = 100 * hour)))
        assertTrue(findings(Facts(lastHourly = now - 30 * hour, installedFor = 100 * hour)).any { it.detail.orEmpty().startsWith("It last ran 30 hours ago.") })
    }

    private fun notice(facts: Facts, silent: Boolean = false, aside: Set<String> = emptySet()) =
        CheckUp.notice(facts, now, silent, aside, ago = { "$it" }, amount = { "$it" })?.fix

    @Test fun onlySpeaksUpAboutWhatLasts() {
        val fine = Facts(lastHourly = now - hour, installedFor = 100 * hour)
        assertEquals(null, notice(fine))
        // A night in a drawer, optimised battery and mobile data are all ordinary.
        assertEquals(null, notice(fine.copy(lastHourly = now - 10 * hour, batteryUnlimited = false, waitsForWifi = true)))
        assertEquals(null, notice(fine.copy(online = false)))
        assertEquals(Fix.APP_PAGE, notice(fine.copy(lastHourly = now - 30 * hour, notifications = false)))
        assertEquals(Fix.APP_PAGE, notice(Facts(backgroundBlocked = true)))
        // A new install hasn't had the chance to ask.
        assertEquals(null, notice(Facts(notifications = false, canInstall = false, installedFor = hour)))
        assertEquals(Fix.NOTIFICATIONS, notice(fine.copy(notifications = false)))
        assertEquals(null, notice(fine.copy(notifications = false), silent = true))
        assertEquals(null, notice(fine.copy(automatic = false, notifications = false)))
    }

    @Test fun whatIsPutAsideMakesRoomForTheNext() {
        val facts = Facts(backgroundBlocked = true, space = 1, lastHourly = now - hour, installedFor = 100 * hour)
        assertEquals(Fix.SPACE, notice(facts, aside = setOf("APP_PAGE")))
        assertEquals(null, notice(facts, aside = setOf("APP_PAGE", "SPACE")))
    }

    @Test fun titlesAreTheirOwn() {
        // The list on screen tells them apart by title.
        val titles = findings(Facts(held = listOf("CuttleTube"), canInstall = false, notifications = false, space = 1)).map { it.title }
        assertEquals(titles.distinct(), titles)
    }
}
