package com.silver.drive

/**
 * User-selected target label for a bi-fuel diagnostic session.
 *
 * This does not route the OBD transport to a physical ECU. The active connector
 * remains the vehicle's standard diagnostic socket until wiring/protocol support
 * for independent modules is verified.
 */
enum class EcuModuleTarget {
    UNKNOWN,
    PETROL,
    GAS;

    companion object {
        fun fromStoredValue(value: String?): EcuModuleTarget =
            values().firstOrNull { it.name == value } ?: UNKNOWN
    }
}
