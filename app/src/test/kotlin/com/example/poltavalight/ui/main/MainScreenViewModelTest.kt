package com.example.poltavalight.ui.main

import com.example.poltavalight.data.PoltavaScheduleProvider
import com.example.poltavalight.data.model.DaySchedule
import com.example.poltavalight.data.model.SlotStatus
import com.example.poltavalight.data.network.PoltavaOEDataFetcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MainScreenViewModelTest {

    @Test
    fun schedule_has48HalfHourSlotsAnd24HourlySlots() {
        val schedule = PoltavaScheduleProvider.getScheduleForQueue("3.2", LocalDate.now())
        assertEquals(48, schedule.halfHourSlots.size)
        assertEquals(24, schedule.hourlySlots.size)
    }

    @Test
    fun queue3_1_officialScheduleAndIntervals_onOct29() {
        val oct29 = LocalDate.of(2026, 10, 29)
        val schedule = PoltavaScheduleProvider.getScheduleForQueue("3.1", oct29)
        val expected = listOf("00:00 - 00:30", "06:00 - 08:00", "12:00 - 15:00", "18:00 - 21:00")
        assertEquals(expected, schedule.officialCardIntervals)
    }

    @Test
    fun queue3_1_statusAt11_30_isOnUntil12_00_onOct29() {
        val oct29 = LocalDate.of(2026, 10, 29)
        val schedule = PoltavaScheduleProvider.getScheduleForQueue("3.1", oct29)
        val statusAt11_30 = PoltavaScheduleProvider.calculateCurrentStatus(schedule, 11, 30)

        // At 11:30 power is ON, next outage starts at 12:00
        assertEquals(SlotStatus.ON, statusAt11_30.status)
        assertEquals("12:00", statusAt11_30.nextChangeTimeFormatted)
        assertEquals(30L, statusAt11_30.minutesUntilNextChange)
        assertTrue(statusAt11_30.headline.contains("є"))
        assertTrue(statusAt11_30.subline.contains("12:00"))
    }

    @Test
    fun queue3_1_statusAt12_15_isOffUntil14_30_onOct29() {
        val oct29 = LocalDate.of(2026, 10, 29)
        val schedule = PoltavaScheduleProvider.getScheduleForQueue("3.1", oct29)
        val statusAt12_15 = PoltavaScheduleProvider.calculateCurrentStatus(schedule, 12, 15)

        // At 12:15 power is OFF (12:00-14:30 guaranteed outage)
        assertEquals(SlotStatus.OFF, statusAt12_15.status)
        assertEquals("14:30", statusAt12_15.nextChangeTimeFormatted)
        assertEquals(135L, statusAt12_15.minutesUntilNextChange)
        assertTrue(statusAt12_15.headline.contains("немає"))
        assertTrue(statusAt12_15.subline.contains("14:30"))
    }

    @Test
    fun queue3_2_officialIntervalsMatchCard_onOct28() {
        val oct28 = LocalDate.of(2026, 10, 28)
        val schedule = PoltavaScheduleProvider.getScheduleForQueue("3.2", oct28)
        val expected = listOf("06:00 - 07:30", "11:30 - 14:30", "17:30 - 21:00", "23:30 - 00:00")
        assertEquals(expected, schedule.officialCardIntervals)
    }

    @Test
    fun queueChannelMapping_matchesMozambiqueMediaChannels() {
        assertEquals("mo3ambik_gpv_1", PoltavaOEDataFetcher.getChannelForQueue("1.1"))
        assertEquals("mo3ambik_gpv_1_2", PoltavaOEDataFetcher.getChannelForQueue("1.2"))
        assertEquals("mo3ambik_gpv_2", PoltavaOEDataFetcher.getChannelForQueue("2.1"))
        assertEquals("mo3ambik_gpv_2_2", PoltavaOEDataFetcher.getChannelForQueue("2.2"))
        assertEquals("mo3ambik_gpv_3", PoltavaOEDataFetcher.getChannelForQueue("3.1"))
        assertEquals("mo3ambik_gpv_3_2", PoltavaOEDataFetcher.getChannelForQueue("3.2"))
        assertEquals("mo3ambik_gpv_6", PoltavaOEDataFetcher.getChannelForQueue("6.1"))
        assertEquals("mo3ambik_gpv_6_2", PoltavaOEDataFetcher.getChannelForQueue("6.2"))
    }

    @Test
    fun dynamicScheduleInjection_overridesDefaultSchedule() {
        val testDate = LocalDate.of(2026, 11, 15)
        val customSlots = List(48) { SlotStatus.OFF }
        val customSchedule = DaySchedule(
            dateIso = testDate.toString(),
            displayTitle = "Тестовий день",
            halfHourSlots = customSlots,
            officialCardIntervals = listOf("00:00 - 24:00")
        )
        PoltavaScheduleProvider.setDynamicSchedulesForDate(testDate, mapOf("3.1" to customSchedule))
        assertTrue(PoltavaScheduleProvider.hasDynamicScheduleForDate(testDate))

        val retrieved = PoltavaScheduleProvider.getScheduleForQueue("3.1", testDate)
        assertEquals(SlotStatus.OFF, retrieved.halfHourSlots[0])
        assertEquals("Тестовий день", retrieved.displayTitle)
    }
}
