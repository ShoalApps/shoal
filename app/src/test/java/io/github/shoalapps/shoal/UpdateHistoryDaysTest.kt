package io.github.shoalapps.shoal

import io.github.shoalapps.shoal.ui.dayOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class UpdateHistoryDaysTest {
    private val london = ZoneId.of("Europe/London")
    private fun at(day: Int, hour: Int, minute: Int) = LocalDateTime.of(2026, 7, day, hour, minute).atZone(london).toInstant().toEpochMilli()

    @Test
    fun `a day lasts from midnight to midnight where the phone is`() {
        assertEquals(dayOf(at(3, 0, 0), london), dayOf(at(3, 23, 59), london))
        assertNotEquals(dayOf(at(3, 23, 59), london), dayOf(at(4, 0, 0), london))
        assertEquals(at(3, 0, 0), dayOf(at(3, 0, 30), london))
    }
}
