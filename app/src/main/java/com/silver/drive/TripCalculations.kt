package com.silver.drive

import org.json.JSONArray

/** Uses GPS speed when available, otherwise derives it from consecutive fixes. */
internal fun calculateSpeedKmh(
    reportedSpeedMps: Float?, distanceMeters: Float?, elapsedSeconds: Float?
): Float? {
    if (reportedSpeedMps != null && reportedSpeedMps.isFinite() && reportedSpeedMps >= 0f) {
        val reportedKmh = reportedSpeedMps * 3.6f
        if (reportedKmh.isFinite() && reportedKmh <= 250f) return reportedKmh
    }
    if (distanceMeters == null || elapsedSeconds == null ||
        !distanceMeters.isFinite() || !elapsedSeconds.isFinite() ||
        distanceMeters < 0f || elapsedSeconds !in 0.25f..10f) return null
    val speed = distanceMeters / elapsedSeconds * 3.6f
    return speed.takeIf { it.isFinite() && it in 0f..250f }
}

/** Pure calculations shared by the UI and unit tests. */
internal fun parseLocalizedNumber(raw: String): Double? {
    val normalized = buildString {
        raw.trim().forEach { ch ->
            when (ch) {
                in '۰'..'۹' -> append(('0'.code + (ch.code - '۰'.code)).toChar())
                in '٠'..'٩' -> append(('0'.code + (ch.code - '٠'.code)).toChar())
                '٫', ',' -> append('.')
                '٬', ' ' -> Unit
                else -> append(ch)
            }
        }
    }
    return normalized.toDoubleOrNull()
}

internal fun estimateDurationMinutes(distanceKm: Double?, averageSpeedKmh: Double?): Int? {
    if (distanceKm == null || averageSpeedKmh == null ||
        !distanceKm.isFinite() || !averageSpeedKmh.isFinite() ||
        distanceKm <= 0.0 || averageSpeedKmh <= 0.0) return null
    return (distanceKm / averageSpeedKmh * 60.0).let {
        if (!it.isFinite() || it > Int.MAX_VALUE) null else it.toInt().coerceAtLeast(1)
    }
}

internal fun estimateFuelCost(distanceKm: Double, consumptionLitresPer100Km: Double, pricePerLitre: Double): Double? {
    if (!distanceKm.isFinite() || !consumptionLitresPer100Km.isFinite() || !pricePerLitre.isFinite() ||
        distanceKm < 0.0 || consumptionLitresPer100Km <= 0.0 || pricePerLitre < 0.0) return null
    return distanceKm * consumptionLitresPer100Km / 100.0 * pricePerLitre
}

internal fun compassDirection(degrees: Float): String {
    val directions = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
    val normalized = ((degrees % 360f) + 360f) % 360f
    return directions[((normalized + 22.5f) / 45f).toInt() % 8]
}

internal fun trimTripHistory(history: JSONArray, maxEntries: Int): JSONArray {
    val result = JSONArray()
    val start = (history.length() - maxEntries.coerceAtLeast(0)).coerceAtLeast(0)
    for (index in start until history.length()) result.put(history.get(index))
    return result
}
