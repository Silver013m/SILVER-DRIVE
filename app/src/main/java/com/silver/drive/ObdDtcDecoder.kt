package com.silver.drive

/**
 * Pure decoder for standard OBD-II DTC response payloads.
 * It decodes the two-byte SAE/J2012 code format only; it does not assign
 * manufacturer-specific meanings to codes.
 */
internal object ObdDtcDecoder {
    fun decode(response: String, responseService: String): List<String> {
        if (response.contains("NO DATA", true) ||
            response.contains("UNABLE", true) ||
            response.contains("STOPPED", true) ||
            response.contains("ERROR", true)
        ) return emptyList()

        val marker = responseService
            .replace(Regex("[^0-9A-Fa-f]"), "")
            .uppercase()
        if (marker.isBlank()) return emptyList()

        val hex = response.replace(Regex("[^0-9A-Fa-f]"), "").uppercase()
        val start = hex.indexOf(marker)
        if (start < 0) return emptyList()

        val payload = hex.substring(start + marker.length)
        val codes = mutableListOf<String>()
        var index = 0
        while (index + 4 <= payload.length) {
            val first = payload.substring(index, index + 2).toIntOrNull(16) ?: break
            val second = payload.substring(index + 2, index + 4).toIntOrNull(16) ?: break
            index += 4
            if (first == 0 && second == 0) continue

            val prefix = when ((first and 0xC0) shr 6) {
                0 -> 'P'
                1 -> 'C'
                2 -> 'B'
                else -> 'U'
            }
            val digit = (first and 0x30) shr 4
            codes.add(
                "$prefix$digit" +
                    (first and 0x0F).toString(16).uppercase() +
                    (second shr 4).toString(16).uppercase() +
                    (second and 0x0F).toString(16).uppercase()
            )
        }
        return codes.distinct()
    }
}
