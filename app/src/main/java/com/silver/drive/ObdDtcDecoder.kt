package com.silver.drive

/**
 * Pure decoder for standard OBD-II DTC response payloads.
 * It decodes the two-byte SAE/J2012 code format only; it does not assign
 * manufacturer-specific meanings to codes.
 */
internal object ObdDtcDecoder {
    fun decode(response: String, responseService: String): List<String> {
        if (listOf("NO DATA", "UNABLE", "STOPPED", "ERROR").any { response.contains(it, true) }) {
            return emptyList()
        }

        // A service marker is exactly one hexadecimal byte; do not sanitize malformed input.
        if (!responseService.matches(Regex("(?i)[0-9a-f]{2}"))) return emptyList()
        val marker = responseService.toIntOrNull(16) ?: return emptyList()
        val bytes = ObdHexResponseParser.parse(response)
        val start = bytes.indexOf(marker)
        if (start < 0) return emptyList()

        val payload = bytes.drop(start + 1)
        val codes = mutableListOf<String>()
        var index = 0
        while (index + 1 < payload.size) {
            val first = payload[index]
            val second = payload[index + 1]
            index += 2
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
