package com.bydassistantng.offline

import com.bydassistantng.vehicle.*
import org.junit.Assert.*
import org.junit.Test

class OfflineRegistryMatcherTest {
    private val temperature = VehicleCommand(
        id = "ac.temperature", domain = VehicleDomain.CLIMATE,
        displayName = "AC temperature", labelAr = "درجة حرارة المكيف",
        invocation = VehicleInvocation.AudioStreamVolume(3), parameter = VehicleParameter.Range(17, 33),
    )

    @Test fun spokenNumbersAndEgyptianAliasesResolveExplicitTemperature() {
        assertEquals(OfflineCommands.Action.Vehicle("ac.temperature", "22"),
            OfflineRegistryMatcher.match("set AC temperature to twenty two", listOf(temperature)))
        assertEquals(OfflineCommands.Action.Vehicle("ac.temperature", "22"),
            OfflineRegistryMatcher.match("ظبط درجة حرارة التكييف على اتنين وعشرين", listOf(temperature)))
    }

    @Test fun invalidOrAmbiguousValuesDoNotExecute() {
        assertNull(OfflineRegistryMatcher.match("set AC temperature to 99", listOf(temperature)))
        assertNull(OfflineRegistryMatcher.match("don't set AC temperature to 22", listOf(temperature)))
        assertNull(OfflineRegistryMatcher.match("set AC temperature to 22", listOf(temperature, temperature.copy(id = "ac.other"))))
    }
}
