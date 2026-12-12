package com.silver.drive

import org.junit.Assert.assertEquals
import org.junit.Test

class EcuModuleTargetTest {
    @Test fun restoresKnownTargets() {
        assertEquals(EcuModuleTarget.PETROL, EcuModuleTarget.fromStoredValue("PETROL"))
        assertEquals(EcuModuleTarget.GAS, EcuModuleTarget.fromStoredValue("GAS"))
        assertEquals(EcuModuleTarget.UNKNOWN, EcuModuleTarget.fromStoredValue("UNKNOWN"))
    }

    @Test fun invalidOrMissingStoredValueFallsBackToUnknown() {
        assertEquals(EcuModuleTarget.UNKNOWN, EcuModuleTarget.fromStoredValue(null))
        assertEquals(EcuModuleTarget.UNKNOWN, EcuModuleTarget.fromStoredValue(""))
        assertEquals(EcuModuleTarget.UNKNOWN, EcuModuleTarget.fromStoredValue("ECU_3"))
    }
}
