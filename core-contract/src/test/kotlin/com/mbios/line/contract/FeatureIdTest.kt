package com.mbios.line.contract

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureIdTest {
    @Test
    fun hasExact39CanonicalUniqueEntries() {
        assertEquals(FeatureId.EXPECTED_COUNT, FeatureId.entries.size)
        assertEquals((1..39).toSet(), FeatureId.entries.map(FeatureId::number).toSet())
        assertEquals(39, FeatureId.allKeys().size)
        for (id in FeatureId.entries) {
            assertEquals(id, FeatureId.fromKey(id.key))
            assertEquals(id, FeatureId.fromNumber(id.number))
        }
    }

    @Test
    fun feasibilityCountsMatchDocsFeatureFeasibility() {
        val counts = FeatureId.entries.groupingBy(FeatureId::feasibility).eachCount()
        assertEquals(9, counts[FeasibilityClass.CLIENT_DETERMINISTIC])
        assertEquals(25, counts[FeasibilityClass.HYBRID])
        assertEquals(1, counts[FeasibilityClass.HEURISTIC])
        assertEquals(4, counts[FeasibilityClass.SERVER_LIMITED])
    }

    @Test
    fun highRiskFeaturesDefaultOffInConfig() {
        val defaults = WpiosConfig.default()
        assertTrue(!defaults.masterEnabled)
        assertTrue(FeatureId.UNLIMITED_CHATS_FORWARD.highRiskDefaultOff)
        assertTrue(!defaults.isFeatureEnabled(FeatureId.UNLIMITED_CHATS_FORWARD))
        assertNotNull(FeatureId.fromKey("theme_engine_local"))
    }
}
