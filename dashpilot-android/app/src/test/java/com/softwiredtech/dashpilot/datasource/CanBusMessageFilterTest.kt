package com.softwiredtech.dashpilot.datasource

import org.junit.Assert.*
import org.junit.Test

class CanBusMessageFilterTest {
    private val catalog = CanBusMessageCatalog.fromDbcs(intArrayOf(0, 1), arrayOf(
        "BO_ 921 DAS_status: 8 CH\nBO_ 905 DAS_status2: 8 VEH\nBO_ 291 Other: 8 CH",
        "BO_ 923 DAS_status: 8 PARTY\nBO_ 921 Different_message: 8 PARTY"
    ))
    private fun entry(bus: Int, id: Int) = CanBusLogEntry(0, 0, bus, id, 0, "", catalog.name(bus, id))

    @Test fun resolvesActiveDbcDefinitionsPerBusAndNormalizesExtendedIds() {
        assertEquals("DAS_status", catalog.name(0, 0x399))
        assertEquals("Different_message", catalog.name(1, 0x399))
        assertEquals("DAS_status", catalog.name(1, 0x39B))
        assertNull(catalog.name(2, 0x399))
        val extended = CanBusMessageCatalog.fromDbcs(intArrayOf(0), arrayOf("BO_ 2147483939 Extended: 8 X"))
        assertEquals("Extended", extended.name(0, 0x123))
    }

    @Test fun exactCaseInsensitiveNameExcludesSimilarlyNamedMessages() {
        val filter = CanBusMessageFilter(" das_STATUS ", catalog.messageNames)
        assertTrue(filter.matches(entry(0, 0x399)))
        assertTrue(filter.matches(entry(1, 0x39B)))
        assertFalse(filter.matches(entry(0, 905)))
        assertFalse(filter.matches(entry(1, 0x399)))
        assertFalse(filter.matches(entry(0, 0x123)))
    }

    @Test fun acceptsHexDecimalAndPastedNameWithId() {
        for (query in listOf("0x399", " 0X399 ", "921", "DAS_status (0x399)")) {
            val filter = CanBusMessageFilter(query, catalog.messageNames)
            assertTrue(query, filter.matches(entry(0, 0x399)))
            assertTrue(query, filter.matches(entry(1, 0x399)))
            assertFalse(query, filter.matches(entry(1, 0x39B)))
        }
        assertTrue(CanBusMessageFilter("0x123", emptySet()).matches(entry(8, 0x123)))
    }

    @Test fun supportsNameFragmentsAndRejectsUnknownOrOutOfRangeQueries() {
        val partial = CanBusMessageFilter("DAS_stat", catalog.messageNames)
        assertTrue(partial.matches(entry(0, 921)))
        assertTrue(partial.matches(entry(0, 905)))
        for (query in listOf("missing_name", "0x20000000", "0xFFFFFFFF", "-1", "0x", "999999999999999999999")) {
            assertFalse(query, CanBusMessageFilter(query, catalog.messageNames).matches(entry(0, 921)))
        }
        assertTrue(CanBusMessageFilter("  ", catalog.messageNames).matches(entry(0, 921)))
    }

    @Test fun filtersFrozenChangesAndPreservesCatalogWhenLogIsCleared() {
        val log = CanBusLog()
        log.setMessageCatalog(catalog)
        log.append(RawCanFrame(0, 921, byteArrayOf(1)))
        log.append(RawCanFrame(0, 291, byteArrayOf(1)))
        log.append(RawCanFrame(0, 921, byteArrayOf(1)))
        val paused = log.capture()
        log.append(RawCanFrame(0, 921, byteArrayOf(2)))
        val filter = CanBusMessageFilter("DAS_status", paused.messageNames)
        assertEquals(2, paused.all.filter(filter::matches).size)
        assertEquals(1, paused.changes.filter(filter::matches).size)
        assertEquals("01", paused.changes.filter(filter::matches).single().hexData)
        log.clear()
        log.append(RawCanFrame(0, 921, byteArrayOf(3)))
        assertEquals("DAS_status", log.snapshot().single().messageName)
    }
    @Test fun resolvesSignalNamesToContainingFramesWithBusScopeAndExactPrecedence() {
        val definitions = CanBusMessageCatalog.fromDbcs(intArrayOf(0, 1), arrayOf(
            """BO_ 921 DAS_status: 8 CH
 SG_ DAS_suppressSpeedWarning: 13|1@1+ (1,0) [0|1] "" X
 SG_ DAS_other m0 : 14|1@1+ (1,0) [0|1] "" X
BO_ 905 DAS_status2: 8 CH
 SG_ DAS_suppressSpeedWarningOther : 13|1@1+ (1,0) [0|1] "" X""",
            """BO_ 921 Different: 8 X
 SG_ unrelated : 0|1@1+ (1,0) [0|1] "" X"""
        ))
        val log = CanBusLog()
        log.setMessageCatalog(definitions)
        for (frame in listOf(RawCanFrame(0, 921, byteArrayOf(0, 0x20)),
            RawCanFrame(0, 905, byteArrayOf(0, 0x20)), RawCanFrame(1, 921, byteArrayOf(0, 0x20)))) log.append(frame)
        val paused = log.capture()
        val exact = CanBusMessageFilter(" das_SUPPRESSspeedwarning ", paused.messageNames)
        assertEquals(listOf(0 to 921), paused.all.filter(exact::matches).map { it.bus to it.address })
        val partial = CanBusMessageFilter("suppressSpeed", paused.messageNames)
        assertEquals(2, paused.all.filter(partial::matches).size)
        assertEquals(1, paused.changes.filter(exact::matches).size)
        assertTrue("DAS_other" in definitions.signalNames(0, 921))
        log.clear()
        log.append(RawCanFrame(0, 921, byteArrayOf(0, 0)))
        assertTrue(exact.matches(log.snapshot().single())) // Match the frame regardless of the signal's value.
    }

    @Test fun activeTeslaDbcsContainSpeedWarningSignalInChassisStatus() {
        for (file in listOf("bus_1_tesla_vehicle.dbc", "new_gen_juniper.dbc")) {
            val dbc = java.io.File("src/main/assets/vehicles/tesla/$file").readText()
            val definitions = CanBusMessageCatalog.fromDbcs(intArrayOf(0), arrayOf(dbc))
            assertTrue(file, "DAS_suppressSpeedWarning" in definitions.signalNames(0, 0x399))
            val log = CanBusLog()
            log.setMessageCatalog(definitions)
            log.append(RawCanFrame(0, 0x399, byteArrayOf(0, 0x20, 0, 0, 0, 0, 0, 0)))
            val snapshot = log.capture()
            assertEquals(1, snapshot.all.filter(CanBusMessageFilter("DAS_suppressSpeedWarning", snapshot.messageNames)::matches).size)
        }
    }

}
