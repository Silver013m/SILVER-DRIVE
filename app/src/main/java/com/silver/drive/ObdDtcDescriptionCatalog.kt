package com.silver.drive

/**
 * Short descriptions for a limited set of common standardized SAE OBD-II codes.
 * Unknown and manufacturer-specific codes deliberately remain code-only.
 * These descriptions are informational and do not identify a failed component.
 */
internal object ObdDtcDescriptionCatalog {
    private val descriptions = mapOf(
        "P0100" to "Mass or Volume Air Flow Circuit",
        "P0101" to "Mass or Volume Air Flow Circuit Range/Performance",
        "P0115" to "Engine Coolant Temperature Circuit",
        "P0120" to "Throttle/Pedal Position Sensor/Switch A Circuit",
        "P0130" to "Oxygen Sensor Circuit (Bank 1 Sensor 1)",
        "P0133" to "Oxygen Sensor Slow Response (Bank 1 Sensor 1)",
        "P0171" to "System Too Lean (Bank 1)",
        "P0300" to "Random/Multiple Cylinder Misfire Detected",
        "P0420" to "Catalyst System Efficiency Below Threshold (Bank 1)",
        "P0443" to "Evaporative Emission System Purge Control Valve Circuit",
        "P0500" to "Vehicle Speed Sensor A"
    )

    fun description(code: String): String? = descriptions[code.trim().uppercase()]

    fun display(code: String): String =
        description(code)?.let { "$code — $it" } ?: code.trim().uppercase()
}
