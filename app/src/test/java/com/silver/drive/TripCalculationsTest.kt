package com.silver.drive

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TripCalculationsTest {
    @Test fun gpsSpeedUsesReportedValueAndFallsBackToDistance() {
        assertEquals(36f, calculateSpeedKmh(10f, 20f, 2f)!!, 0.001f)
        assertEquals(36f, calculateSpeedKmh(null, 20f, 2f)!!, 0.001f)
        assertEquals(0f, calculateSpeedKmh(0f, 20f, 2f)!!, 0.001f)
    }

    @Test fun gpsSpeedRejectsInvalidFallbackMeasurements() {
        assertNull(calculateSpeedKmh(null, 20f, 0f))
        assertNull(calculateSpeedKmh(null, -1f, 2f))
        assertNull(calculateSpeedKmh(null, 1000f, 1f))
    }

    @Test fun parsesPersianAndArabicDigits() {
        assertEquals(123.5, parseLocalizedNumber("۱۲۳٫۵")!!, 0.0001)
        assertEquals(45.2, parseLocalizedNumber("٤٥,٢")!!, 0.0001)
    }

    @Test fun rejectsInvalidOrNonPositiveEtaInputs() {
        assertNull(estimateDurationMinutes(null, 60.0))
        assertNull(estimateDurationMinutes(0.0, 60.0))
        assertNull(estimateDurationMinutes(10.0, 0.0))
        assertEquals(30, estimateDurationMinutes(30.0, 60.0))
    }

    @Test fun etaRoundsDownButNeverBelowOneMinute() {
        assertEquals(1, estimateDurationMinutes(0.1, 60.0))
        assertEquals(90, estimateDurationMinutes(150.0, 100.0))
    }

    @Test fun fuelCostUsesDistanceAndConsumption() {
        assertEquals(150.0, estimateFuelCost(100.0, 7.5, 20.0)!!, 0.0001)
        assertNull(estimateFuelCost(-1.0, 7.5, 20.0))
    }

    @Test fun compassWrapsAtNorthAndHandlesNegativeAngles() {
        assertEquals("N", compassDirection(0f))
        assertEquals("N", compassDirection(359f))
        assertEquals("E", compassDirection(90f))
        assertEquals("NW", compassDirection(-45f))
    }

    @Test fun historyKeepsOnlyNewestEntries() {
        val history = JSONArray()
        repeat(7) { history.put(JSONObject().put("id", it)) }
        val trimmed = trimTripHistory(history, 5)
        assertEquals(5, trimmed.length())
        assertEquals(2, trimmed.getJSONObject(0).getInt("id"))
        assertEquals(6, trimmed.getJSONObject(4).getInt("id"))
    }
}
