package com.silver.drive

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class ObdHexResponseParserTest {
    @Test fun parsesCompactAts0ByteStream() {
        assertArrayEquals(
            intArrayOf(0x41, 0x00, 0xBE, 0x1F, 0xA8, 0x13),
            ObdHexResponseParser.parse("4100BE1FA813>")
        )
    }

    @Test fun parsesWhitespaceSeparatedBytes() {
        assertArrayEquals(
            intArrayOf(0x43, 0x01, 0x33, 0x00, 0x00),
            ObdHexResponseParser.parse("43 01 33 00 00 >")
        )
    }

    @Test fun ignoresAdapterWordsInsteadOfExtractingHexCharacters() {
        assertArrayEquals(
            intArrayOf(0x43, 0x01, 0x33),
            ObdHexResponseParser.parse("SEARCHING...\\r\\n430133 OK >")
        )
    }

    @Test fun findsACompleteMultiByteResponseMarker() {
        assertEquals(
            1,
            ObdHexResponseParser.findSequence(
                intArrayOf(0x7E, 0x41, 0x0C, 0x1A, 0xF8),
                intArrayOf(0x41, 0x0C)
            )
        )
    }
}
