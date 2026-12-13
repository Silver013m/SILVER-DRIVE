package com.silver.drive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ObdDtcDescriptionCatalogTest {
    @Test fun describesCommonStandardPowertrainCodes() {
        assertEquals(
            "Oxygen Sensor Slow Response (Bank 1 Sensor 1)",
            ObdDtcDescriptionCatalog.description("P0133")
        )
        assertEquals(
            "System Too Lean (Bank 1)",
            ObdDtcDescriptionCatalog.description("P0171")
        )
    }

    @Test fun normalizesWhitespaceAndCase() {
        assertEquals(
            "Mass or Volume Air Flow Circuit",
            ObdDtcDescriptionCatalog.description(" p0100 ")
        )
    }

    @Test fun unknownAndManufacturerSpecificCodesHaveNoGuessedDescription() {
        assertNull(ObdDtcDescriptionCatalog.description("P1A23"))
        assertNull(ObdDtcDescriptionCatalog.description("U3000"))
        assertEquals("P1A23", ObdDtcDescriptionCatalog.display("p1a23"))
    }

    @Test fun displayAddsDescriptionOnlyWhenKnown() {
        assertEquals(
            "P0420 — Catalyst System Efficiency Below Threshold (Bank 1)",
            ObdDtcDescriptionCatalog.display("P0420")
        )
    }
}
