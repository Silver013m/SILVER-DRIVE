package com.silver.drive

import org.junit.Assert.assertEquals
import org.junit.Test

class ObdDtcDecoderTest {
    @Test fun decodesPowertrainCode() {
        assertEquals(listOf("P0133"), ObdDtcDecoder.decode("43 01 33 00 00 >", "43"))
    }

    @Test fun decodesCompactAts0Response() {
        assertEquals(listOf("P0133"), ObdDtcDecoder.decode("4301330000>", "43"))
    }

    @Test fun decodesCompactResponseAfterAdapterPrompt() {
        assertEquals(listOf("P0133"), ObdDtcDecoder.decode("SEARCHING...\\r\\n4301330000>", "43"))
    }

    @Test fun decodesChassisBodyAndNetworkCodes() {
        assertEquals(
            listOf("C1234", "B0001", "U3000"),
            ObdDtcDecoder.decode("47 52 34 80 01 F0 00 >", "47")
        )
    }

    @Test fun ignoresZeroPaddingAndDuplicateCodes() {
        assertEquals(
            listOf("P0133"),
            ObdDtcDecoder.decode("43 01 33 00 00 01 33 >", "43")
        )
    }

    @Test fun ignoresAdapterPromptTextBeforeHexResponse() {
        assertEquals(
            listOf("P0133"),
            ObdDtcDecoder.decode("SEARCHING...\r\n43 01 33 00 00 >", "43")
        )
    }

    @Test fun ignoresNonByteTokensAndDoesNotExtractHexFromWords() {
        assertEquals(
            listOf("P0133"),
            ObdDtcDecoder.decode("SEARCHING... 43 01 33 00 00 OK >", "43")
        )
    }

    @Test fun rejectsInvalidResponseServiceMarker() {
        assertEquals(emptyList<String>(), ObdDtcDecoder.decode("43 01 33", "430"))
        assertEquals(emptyList<String>(), ObdDtcDecoder.decode("43 01 33", "4X3"))
        assertEquals(emptyList<String>(), ObdDtcDecoder.decode("43 01 33", ""))
    }

    @Test fun returnsEmptyWhenServiceIsUnavailable() {
        assertEquals(emptyList<String>(), ObdDtcDecoder.decode("NO DATA", "43"))
        assertEquals(emptyList<String>(), ObdDtcDecoder.decode("7F 03 11", "43"))
    }

    @Test fun doesNotDecodeWhenResponseMarkerIsAbsent() {
        assertEquals(emptyList<String>(), ObdDtcDecoder.decode("41 0C 1A F8", "43"))
    }
}
