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
            .takeIf { it.length == 2 } ?: return emptyList()

        // Parse complete whitespace-delimited byte tokens only. Removing every
        // non-hex character from the whole response can turn words such as
        // adapter prompts into fake hexadecimal bytes.
        val bytes = response.split(Regex("\\s+"))
            .mapNotNull { token ->
                token.trim().trimEnd('>')
                    .takeIf { it.matches(Regex("(?i)[0-9a-f]{2}")) }
                    ?.toIntOrNull(16)
            }

        val start = bytes.indexOf(marker.toInt(16))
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
