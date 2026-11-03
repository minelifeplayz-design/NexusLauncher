package com.nexuslauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class NexusDimensionApiTest {
    @Test
    fun resourceIdsRequireSafeNamespacedPaths() {
        assertEquals("obsidian:ashen_wastes", NexusResourceId.parse("obsidian:ashen_wastes").toString())
        assertThrows(IllegalArgumentException::class.java) { NexusResourceId.parse("obsidian:../outside") }
        assertThrows(IllegalArgumentException::class.java) { NexusResourceId.parse("missing_namespace") }
    }

    @Test
    fun allDangerPresetsAreAvailableAndBounded() {
        NexusDimensionDangerLevel.entries.forEach { level ->
            val profile = NexusDimensionDangerProfile.preset(level)
            assertEquals(level, profile.level)
            assertTrue(profile.threatMultiplier in 0f..10f)
            assertTrue(profile.hostileSpawnMultiplier in 0f..10f)
            assertTrue(profile.mobHealthMultiplier in 0f..10f)
            assertTrue(profile.mobDamageMultiplier in 0f..10f)
            assertTrue(profile.maxHostileEntities in 0..256)
        }

        val safe = NexusDimensionDangerProfile.preset(NexusDimensionDangerLevel.SAFE)
        assertFalse(safe.allowHostileSpawns)
        assertEquals(0, safe.maxHostileEntities)

        val lethal = NexusDimensionDangerProfile.preset(NexusDimensionDangerLevel.LETHAL)
        assertTrue(lethal.mobDamageMultiplier > NexusDimensionDangerProfile.preset(NexusDimensionDangerLevel.HIGH).mobDamageMultiplier)
    }

    @Test
    fun dimensionAllowsIndependentSurvivalTuning() {
        val dimension = NexusDimensionDefinition(
            id = NexusResourceId("obsidian", "ashen_wastes"),
            displayName = "Ashen Wastes",
            survival = NexusDimensionDangerProfile.preset(NexusDimensionDangerLevel.LETHAL).copy(
                ambientDamagePerSecond = 0.0f,
                mobDamageMultiplier = 1.25f,
                maxHostileEntities = 48
            )
        )

        assertEquals(NexusDimensionDangerLevel.LETHAL, dimension.survival.level)
        assertEquals(0.0f, dimension.survival.ambientDamagePerSecond)
        assertEquals(1.25f, dimension.survival.mobDamageMultiplier)
        assertEquals(48, dimension.survival.maxHostileEntities)
    }

    @Test
    fun advancementTierIsIndependentFromSurvivalDifficulty() {
        val peacefulTranscendent = NexusDimensionDefinition(
            id = NexusResourceId("nexus", "quiet_multiverse"),
            displayName = "Quiet Multiverse",
            advancement = NexusDimensionAdvancementProfile(
                NexusDimensionAdvancementTier.TRANSCENDENT,
                listOf(
                    NexusDimensionAdvancedFeature.MULTI_LAYERED_REALITY,
                    NexusDimensionAdvancedFeature.TIME_DILATION,
                    NexusDimensionAdvancedFeature.PORTAL_NETWORKS
                )
            ),
            survival = NexusDimensionDangerProfile.preset(NexusDimensionDangerLevel.SAFE)
        )

        assertEquals(NexusDimensionAdvancementTier.TRANSCENDENT, peacefulTranscendent.advancement.tier)
        assertEquals(3, peacefulTranscendent.advancement.features.size)
        assertEquals(NexusDimensionDangerLevel.SAFE, peacefulTranscendent.survival.level)
        assertFalse(peacefulTranscendent.survival.allowHostileSpawns)
        val requirements = peacefulTranscendent.requiredRuntimeCapabilities()
        assertTrue(NexusDimensionRuntimeCapability.MULTI_LAYERED_REALITY in requirements)
        assertTrue(NexusDimensionRuntimeCapability.TIME_DILATION in requirements)
        assertTrue(NexusDimensionRuntimeCapability.PORTAL_NETWORKS in requirements)

        val roundTrip = NexusDimensionDefinition.fromNexusJson(peacefulTranscendent.toNexusJson().toString())
        assertEquals(peacefulTranscendent.advancement, roundTrip.advancement)
        assertEquals(peacefulTranscendent.survival, roundTrip.survival)
    }

    @Test
    fun advancementFeaturesMustBeUniqueAndBounded() {
        assertThrows(IllegalArgumentException::class.java) {
            NexusDimensionAdvancementProfile(
                NexusDimensionAdvancementTier.EXPERIMENTAL,
                listOf(NexusDimensionAdvancedFeature.CUSTOM_PHYSICS, NexusDimensionAdvancedFeature.CUSTOM_PHYSICS)
            )
        }
    }

    @Test
    fun legacyDangerJsonRemainsReadable() {
        val legacy = """{"schemaVersion":1,"id":"nexus:legacy","name":"Legacy","danger":{"level":"safe","allowHostileSpawns":false,"maxHostileEntities":0}}"""
        val dimension = NexusDimensionDefinition.fromNexusJson(legacy)
        assertEquals(NexusDimensionDangerLevel.SAFE, dimension.survival.level)
        assertFalse(dimension.survival.allowHostileSpawns)
    }

    @Test
    fun scriptedTerrainRequiresSafeScriptEntrypoint() {
        assertThrows(IllegalArgumentException::class.java) {
            NexusDimensionDefinition(
                id = NexusResourceId("obsidian", "badlands"),
                displayName = "Badlands",
                terrainMode = NexusDimensionTerrainMode.SCRIPTED_BLOCKS
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            NexusDimensionDefinition(
                id = NexusResourceId("obsidian", "badlands"),
                displayName = "Badlands",
                terrainMode = NexusDimensionTerrainMode.SCRIPTED_BLOCKS,
                populationEntrypoint = "scripts/../../escape.js"
            )
        }
        val valid = NexusDimensionDefinition(
            id = NexusResourceId("obsidian", "badlands"),
            displayName = "Badlands",
            terrainMode = NexusDimensionTerrainMode.SCRIPTED_BLOCKS,
            populationEntrypoint = "scripts/dimensions/badlands.js"
        )
        assertEquals("scripts/dimensions/badlands.js", valid.populationEntrypoint)
    }

    @Test
    fun dimensionRegistryRejectsDuplicateIds() {
        val registry = NexusDimensionRegistry()
        val dimension = NexusDimensionDefinition(
            id = NexusResourceId("obsidian", "ashen_wastes"),
            displayName = "Ashen Wastes"
        )
        registry.register(dimension)
        assertNotNull(registry.find(dimension.id))
        assertEquals(listOf(dimension), registry.all())
        assertThrows(IllegalArgumentException::class.java) { registry.register(dimension) }
    }

    @Test
    fun spawnAndHazardLimitsAreValidated() {
        assertThrows(IllegalArgumentException::class.java) {
            NexusDimensionHazard(
                id = "ash_heat",
                type = NexusDimensionHazardType.HEAT,
                damagePerSecond = 101f
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            NexusDimensionSpawnRule(
                entityId = NexusResourceId("obsidian", "stalker"),
                weight = 1,
                minGroupSize = 5,
                maxGroupSize = 2
            )
        }
    }
}
