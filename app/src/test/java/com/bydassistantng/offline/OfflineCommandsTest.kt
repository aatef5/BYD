package com.bydassistantng.offline

import org.junit.Assert.*
import org.junit.Test

class OfflineCommandsTest {
    @Test fun egyptianAndEnglishMeanTheSameControl() {
        assertEquals(OfflineCommands.parse("turn on the ac"), OfflineCommands.parse("شغّل التكييف"))
        assertEquals(OfflineCommands.Action.Volume(-2), OfflineCommands.parse("وطّي الصوت"))
        assertEquals(OfflineCommands.Action.Vehicle("ac.temperature", "22"), OfflineCommands.parse("خلي التكييف على ٢٢"))
    }
    @Test fun questionsAndNegationsNeverExecuteCarCommands() {
        assertEquals(OfflineCommands.Action.Unclear, OfflineCommands.parse("don't turn on the ac temperature"))
        assertEquals(OfflineCommands.Action.Unclear, OfflineCommands.parse("متفتحش شباك السواق"))
        assertEquals(OfflineCommands.Action.Unclear, OfflineCommands.parse("هل ممكن تشرحلي التكييف"))
        assertEquals(OfflineCommands.Action.Unclear, OfflineCommands.parse("افتح الشباك"))
        assertNull(OfflineCommands.parse("ازيك عامل ايه"))
    }
    @Test fun windowsRequireAnExactTarget() {
        assertEquals(OfflineCommands.Action.Vehicle("window.driver", "open"), OfflineCommands.parse("افتح شباك السواق"))
        assertEquals(OfflineCommands.Action.Vehicle("window.passenger", "close"), OfflineCommands.parse("close passenger window"))
    }
    @Test fun multipleRequestsNeverExecuteAsOne() {
        assertEquals(OfflineCommands.Action.Unclear, OfflineCommands.parse("شغل التكييف واقفل الشباك"))
        assertEquals(OfflineCommands.Action.Unclear, OfflineCommands.parse("set ac.temperature 22 and open window"))
    }
}
