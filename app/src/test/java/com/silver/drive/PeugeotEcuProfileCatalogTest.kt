package com.silver.drive

import org.junit.Assert.*
import org.junit.Test

class PeugeotEcuProfileCatalogTest {
    @Test fun identifiesExplicitSim2k48VrLabel() {
        assertEquals(
            "SIM2K_48VR",
            PeugeotEcuProfileCatalog.identifyFromReportedName("ECU: Siemens SIM2K-48VR")?.id
        )
    }

    @Test fun identifiesCcxEcmbLabelWithDifferentSeparators() {
        assertEquals(
            "CCX_ECMB",
            PeugeotEcuProfileCatalog.identifyFromReportedName("Crouse CCX/ECMB")?.id
        )
    }

    @Test fun identifiesCrouseCcxThreeConnectorCandidate() {
        val profile = PeugeotEcuProfileCatalog.identifyFromReportedName("CROUSE Siemens CCX ECU")
        assertEquals("CROUSE_CCX_3PLUG", profile?.id)
        assertEquals(3, profile?.connectorCount)
        assertFalse(profile?.manufacturerSpecificDiagnosticsAllowed ?: true)
    }

    @Test fun doesNotIdentifyBareAmbiguousCcxLabel() {
        assertNull(PeugeotEcuProfileCatalog.identifyFromReportedName("CCX"))
        assertNull(PeugeotEcuProfileCatalog.identifyFromReportedName("CCX ECU"))
    }

    @Test fun doesNotGuessFromVehicleOrProtocolText() {
        assertNull(PeugeotEcuProfileCatalog.identifyFromReportedName("Peugeot 405 XU7 CAN"))
        assertNull(PeugeotEcuProfileCatalog.identifyFromReportedName("ELM327 v1.5 protocol 6"))
    }

    @Test fun doesNotMatchCbrAsPartOfAnotherWord() {
        assertNull(PeugeotEcuProfileCatalog.identifyFromReportedName("CBRACKET ECU"))
        assertEquals("CBR", PeugeotEcuProfileCatalog.identifyFromReportedName("ECU CBR")?.id)
    }

    @Test fun unknownEcuFallsBackToGenericReadOnlyProfile() {
        val profile = PeugeotEcuProfileCatalog.genericObdOnlyProfile()
        assertEquals(EcuProfileReadiness.GENERIC_OBD_ONLY, profile.readiness)
        assertTrue(profile.genericObdAllowed)
        assertFalse(profile.manufacturerSpecificDiagnosticsAllowed)
    }

    @Test fun allCandidateProfilesKeepVendorDiagnosticsDisabled() {
        assertTrue(PeugeotEcuProfileCatalog.profiles.isNotEmpty())
        assertTrue(PeugeotEcuProfileCatalog.profiles.all {
            it.readiness == EcuProfileReadiness.IDENTIFICATION_CANDIDATE &&
                !it.manufacturerSpecificDiagnosticsAllowed
        })
    }
}
