package com.benndzamin.gymapp.core.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GymPackageTest {
    @Test
    fun workerLimitsPerPackage() {
        assertEquals(listOf(0, 1, 5, null), GymPackage.entries.map { it.defaults.maxWorkers })
        assertFalse(GymPackage.FREE.defaults.canAddWorker(0))
        assertTrue(GymPackage.BASIC.defaults.canAddWorker(0))
        assertFalse(GymPackage.BASIC.defaults.canAddWorker(1))
        assertTrue(GymPackage.FULL.defaults.canAddWorker(500))
    }

    @Test
    fun onlyFreeHasAdsAndMemberLimit() {
        assertEquals(listOf(GymPackage.FREE), GymPackage.entries.filter { it.defaults.ads })
        assertTrue(GymPackage.FREE.defaults.canAddMember(49))
        assertFalse(GymPackage.FREE.defaults.canAddMember(50))
        assertTrue(GymPackage.BASIC.defaults.canAddMember(5_000))
    }

    @Test
    fun everyPackageContainsThePreviousOne() {
        GymPackage.entries.zipWithNext { lower, higher ->
            assertTrue(higher.defaults.options.containsAll(lower.defaults.options), "$higher")
        }
    }

    @Test
    fun switchingOneOptionMakesItCustom() {
        val preset = GymPackage.BASIC.defaults
        assertFalse(preset.isCustomizedFrom(preset))
        assertFalse(preset.copy(entryCode = EntryCodeType.BARCODE).isCustomizedFrom(preset))
        val changed = preset.with(GymOption.STATISTICS, true)
        assertTrue(changed.has(GymOption.STATISTICS))
        assertTrue(changed.isCustomizedFrom(preset))
        assertFalse(changed.with(GymOption.STATISTICS, false).isCustomizedFrom(preset))
    }

    @Test
    fun packageChangeKeepsWhatWasSetForOneGym() {
        val old = GymPackage.BASIC.defaults
        val new = old.with(GymOption.STATISTICS, true).with(GymOption.BRANDING, false).copy(maxWorkers = 2)
        assertEquals(new, old.rebased(old, new))
        val custom = old.with(GymOption.ENTRY_HISTORY, true).copy(ads = true, maxWorkers = 3, entryCode = EntryCodeType.BARCODE)
        val result = custom.rebased(old, new)
        assertEquals(setOf(GymOption.STATISTICS, GymOption.ENTRY_HISTORY), result.options)
        assertTrue(result.ads)
        assertEquals(3, result.maxWorkers)
        assertEquals(EntryCodeType.BARCODE, result.entryCode)
    }

    @Test
    fun savedSettingsReadBackTheSame() {
        for (p in GymPackage.entries) {
            val s = p.defaults.copy(entryCode = EntryCodeType.BARCODE)
            assertEquals(s, GymSettings.fromMap(s.toMap()))
        }
        assertEquals(-1, GymPackage.FULL.defaults.toMap()["maxWorkers"])
    }

    @Test
    fun brokenDataFallsBackToFree() {
        assertEquals(GymPackage.FREE.defaults, GymSettings.fromMap(null))
        assertEquals(GymPackage.FREE.defaults, GymSettings.fromMap(emptyMap<String, Any>()))
        val s = GymSettings.fromMap(mapOf("options" to listOf("statistics", "nepoznato", 3), "maxWorkers" to 5L))
        assertEquals(setOf(GymOption.STATISTICS), s.options)
        assertEquals(5, s.maxWorkers)
        assertNull(GymPackage.fromKey("zlatni"))
    }
}
