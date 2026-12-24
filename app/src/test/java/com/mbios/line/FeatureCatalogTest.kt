package com.mbios.line

import com.mbios.line.data.schema.ConfigSchema
import com.mbios.line.data.schema.FeatureCatalog
import com.mbios.line.data.schema.FeatureCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureCatalogTest {
    @Test
    fun allFeatureIdsAreUniqueAndAllCategoriesCovered() {
        val ids = FeatureCatalog.ALL.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.size >= 50)
        FeatureCategory.entries.forEach { category ->
            assertTrue(
                "Category $category must contain at least one feature",
                FeatureCatalog.byCategory(category).isNotEmpty(),
            )
        }
    }

    @Test
    fun defaultsMatchSchemaAndEveryToggleRoundTrips() {
        val defaultCfg = ConfigSchema.default()
        FeatureCatalog.ALL.forEach { def ->
            assertEquals("Default mismatch for ${def.id}", def.defaultEnabled, def.isEnabled(defaultCfg))
            val flipped = def.setEnabled(defaultCfg, !def.defaultEnabled)
            assertEquals("Toggle failed for ${def.id}", !def.defaultEnabled, def.isEnabled(flipped))
        }
    }
}
