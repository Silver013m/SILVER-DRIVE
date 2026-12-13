package com.silver.drive

/**
 * ECU family catalogue for Peugeot bi-fuel vehicles in Iran.
 *
 * IMPORTANT:
 * - An ELM327 protocol result is NOT an ECU identity.
 * - These entries are identification candidates, not proof of fitment on every Peugeot.
 * - The Crouse CCX listing is commercial fitment evidence, not a protocol specification.
 * - Until a family is verified against an ECU label/diagnostic trace, only generic
 *   standards-based OBD-II services may be used.
 * - No proprietary PID, actuator, coding, adaptation, or flashing command is defined here.
 */
enum class EcuProfileReadiness {
    GENERIC_OBD_ONLY,
    IDENTIFICATION_CANDIDATE
}

data class PeugeotEcuProfile(
    val id: String,
    val displayName: String,
    val aliases: Set<String>,
    val vehicleNotes: String,
    val connectorCount: Int? = null,
    val readiness: EcuProfileReadiness = EcuProfileReadiness.IDENTIFICATION_CANDIDATE,
    val genericObdAllowed: Boolean = true,
    val manufacturerSpecificDiagnosticsAllowed: Boolean = false
)

object PeugeotEcuProfileCatalog {
    val profiles: List<PeugeotEcuProfile> = listOf(
        PeugeotEcuProfile(
            id = "SIM2K_48VR",
            displayName = "Siemens SIM2K-48VR",
            aliases = setOf("SIM2K-48VR", "SIM2K 48VR", "SIM2K48VR"),
            vehicleNotes = "Candidate reported for Peugeot 405 / Pars bi-fuel applications; verify exact hardware and software numbers."
        ),
        PeugeotEcuProfile(
            id = "CCX_ECMB",
            displayName = "Crouse CCX ECMB",
            aliases = setOf("CCX ECMB", "CCX-ECMB", "CCXECMB"),
            vehicleNotes = "Separate identification candidate. Do not assume it is identical to the Crouse CCX listing; verify the complete ECU label."
        ),
        PeugeotEcuProfile(
            id = "CROUSE_CCX_3PLUG",
            displayName = "Crouse CCX / Siemens • 3 connectors",
            // Deliberately avoid the bare alias "CCX": it is too ambiguous to
            // distinguish this three-connector candidate from other CCX variants.
            aliases = setOf("CROUSE CCX", "SIEMENS CCX"),
            vehicleNotes = "Commercial listing identifies a Crouse-branded Siemens CCX ECU for Peugeot 405 XU7 bi-fuel with 3 connectors. Confirm the physical label and part number before selecting.",
            connectorCount = 3
        ),
        PeugeotEcuProfile(
            id = "SIM2K_IB",
            displayName = "Siemens SIM2K-IB",
            aliases = setOf("SIM2K-IB", "SIM2K IB", "SIM2KIB"),
            vehicleNotes = "Candidate associated with some older dual-ECU bi-fuel layouts; do not assume it is the only ECU."
        ),
        PeugeotEcuProfile(
            id = "CIX48",
            displayName = "Crouse CIX48",
            aliases = setOf("CIX48", "CIX-48"),
            vehicleNotes = "Family candidate only; Peugeot bi-fuel fitment and diagnostic protocol require confirmation."
        ),
        PeugeotEcuProfile(
            id = "CBR",
            displayName = "Crouse CBR",
            aliases = setOf("CBR"),
            vehicleNotes = "Family candidate only; Peugeot bi-fuel fitment and diagnostic protocol require confirmation."
        )
    )

    /**
     * Matches only an explicit ECU label/name. It intentionally does not infer
     * a family from the vehicle model, engine, ELM protocol, or adapter name.
     */
    fun identifyFromReportedName(reportedName: String?): PeugeotEcuProfile? {
        val normalized = normalize(reportedName.orEmpty())
        if (normalized.isBlank()) return null

        return profiles.firstOrNull { profile ->
            profile.aliases.any { alias ->
                val candidate = normalize(alias)
                Regex("(^| )${Regex.escape(candidate)}($| )").containsMatchIn(normalized)
            }
        }
    }

    fun normalize(value: String): String =
        value.uppercase()
            .replace(Regex("[^A-Z0-9]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")

    fun genericObdOnlyProfile(): PeugeotEcuProfile = PeugeotEcuProfile(
        id = "GENERIC_OBD_II",
        displayName = "Generic OBD-II (ECU family not identified)",
        aliases = emptySet(),
        vehicleNotes = "Read standard OBD-II data only. ECU-specific coverage is not confirmed.",
        readiness = EcuProfileReadiness.GENERIC_OBD_ONLY
    )
}
