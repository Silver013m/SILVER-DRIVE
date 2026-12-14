package com.silver.drive

/**
 * Parses ELM327 hexadecimal output without extracting hex-looking letters from
 * adapter prose. Supports both ATS0 compact streams (e.g. 410C1AF8) and
 * whitespace-separated bytes (e.g. 41 0C 1A F8).
 */
internal object ObdHexResponseParser {
    fun parse(response: String): IntArray {
        val bytes = mutableListOf<Int>()
        response.split(Regex("\\s+")).forEach { rawToken ->
            val token = rawToken.trim().trimEnd('>', ':', ',')
            if (token.isEmpty() || token.length % 2 != 0 ||
                !token.matches(Regex("(?i)[0-9a-f]+"))
            ) return@forEach

            token.chunked(2).forEach { byteToken ->
                byteToken.toIntOrNull(16)?.let(bytes::add)
            }
        }
        return bytes.toIntArray()
    }

    fun findSequence(bytes: IntArray, marker: IntArray): Int {
        if (marker.isEmpty() || marker.size > bytes.size) return -1
        for (start in 0..(bytes.size - marker.size)) {
            if (marker.indices.all { bytes[start + it] == marker[it] }) return start
        }
        return -1
    }
}
