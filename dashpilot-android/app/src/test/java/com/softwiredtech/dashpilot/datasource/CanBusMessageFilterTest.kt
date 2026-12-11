package com.softwiredtech.dashpilot.datasource

import org.junit.Assert.*
import org.junit.Test

class CanBusMessageFilterTest {
    private val catalog = CanBusMessageCatalog("0\t921\tDAS_status\tDAS_suppressSpeedWarning\n1\t905\tDAS_status2\tOther")

    @Test fun resolvesMessageAndSignalNamesWithoutCrossingBusOrSimilarNames() {
        assertEquals(setOf(CanBusId(0, 921)), catalog.search(" das_STATUS "))
        assertEquals(setOf(CanBusId(0, 921)), catalog.search("suppressSpeed"))
        assertEquals(2, catalog.search("DAS_stat").size)
        assertEquals(setOf(CanBusId(0, 921)), catalog.search("0x399"))
        assertTrue(catalog.search("unknown").isEmpty())
    }

    @Test fun parsesIdsAndRejectsOutOfRangeInput() {
        for (text in listOf("0x399", "921", "DAS_status (0X399)")) assertEquals(921, canBusAddress(text))
        for (text in listOf("", "-1", "0x20000000", "999999999999999999999")) assertNull(canBusAddress(text))
    }
}
