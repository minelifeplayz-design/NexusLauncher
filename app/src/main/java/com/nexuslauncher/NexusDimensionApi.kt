package com.nexuslauncher

import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

enum class NexusDimensionGenerator { VOID }
enum class NexusDimensionTerrainMode { VOID, SCRIPTED_BLOCKS }
enum class NexusDimensionWeather { CLEAR, RAIN, THUNDER, DYNAMIC }
enum class NexusDimensionSurvivalLevel { SAFE, LOW, MODERATE, HIGH, EXTREME, LETHAL }

/**
 * Technical ambition of a dimension, NOT its difficulty or damage.
 * A TRANSCENDENT dimension may be completely peaceful.
 */
enum class NexusDimensionAdvancementTier { FOUNDATION, ADVANCED, HIGHLY_ADVANCED, EXPERIMENTAL, TRANSCENDENT }

enum class NexusDimensionAdvancedFeature {
    SCRIPTED_TERRAIN_GENERATION, PROCEDURAL_STRUCTURE_GENERATION, MULTI_LAYERED_REALITY,
    CUSTOM_PHYSICS, GRAVITY_FIELDS, TIME_DILATION, SPACETIME_DISTORTION,
    DYNAMIC_WEATHER_SYSTEMS, BIOME_TRANSITIONS, CUSTOM_RENDERING_PIPELINE,
    PORTAL_NETWORKS, CROSS_DIMENSION_EVENTS, DIMENSION_INSTANCING, ENTITY_AI_OVERRIDES,
    CUSTOM_SPAWN_DIRECTOR, WORLD_STATE_PERSISTENCE, SCRIPTED_ENVIRONMENT_EVENTS,
    CUSTOM_CELESTIAL_CYCLE
}

/** Declarative feature profile; live runtime support is checked independently at activation. */
data class NexusDimensionAdvancementProfile(
    val tier: NexusDimensionAdvancementTier = NexusDimensionAdvancementTier.FOUNDATION,
    val features: List<NexusDimensionAdvancedFeature> = emptyList()
) {
    init {
        require(features.size <= 32 && features.distinct().size == features.size) {
            "A dimension may declare at most 32 unique advanced features."
        }
    }
}
enum class NexusDimensionHazardType { HEAT, COLD, TOXIC_AIR, RADIATION, VOID, CURSE, ELECTRIC_STORM, LOW_OXYGEN }
enum class NexusDimensionRespawnPolicy { KEEP_IN_DIMENSION, RETURN_TO_OVERWORLD, RETURN_TO_ENTRY, USE_WORLD_SPAWN }
enum class NexusDimensionDeathPenalty { VANILLA, KEEP_INVENTORY, DROP_ALL, DROP_EQUIPPED_ONLY }

data class NexusDimensionEnvironment(
    val weather: NexusDimensionWeather = NexusDimensionWeather.DYNAMIC,
    val dayCycleEnabled: Boolean = true,
    val timeOfDay: Int = 6000,
    val gravityMultiplier: Float = 1.0f,
    val fogColor: String = "#607080",
    val fogStart: Float = 0f,
    val fogEnd: Float = 128f,
    val ambientSound: NexusResourceId? = null
) {
    init {
        require(timeOfDay in 0..23999)
        require(gravityMultiplier.isFinite() && gravityMultiplier in 0.1f..3.0f)
        require(fogColor.matches(Regex("#[0-9A-Fa-f]{6}")))
        require(fogStart.isFinite() && fogEnd.isFinite() && fogStart >= 0f && fogEnd > fogStart && fogEnd <= 2048f)
    }
}

data class NexusDimensionHazard(
    val id: String,
    val type: NexusDimensionHazardType,
    val damagePerSecond: Float,
    val intervalTicks: Int = 20,
    val minY: Int? = null,
    val maxY: Int? = null,
    val requiresExposure: Boolean = true
) {
    init {
        require(id.matches(Regex("[a-z0-9][a-z0-9._-]{1,63}")))
        require(damagePerSecond.isFinite() && damagePerSecond in 0f..100f)
        require(intervalTicks in 1..72000)
        require(minY == null || minY in -512..512)
        require(maxY == null || maxY in -512..512)
        require(minY == null || maxY == null || maxY >= minY)
    }
}

data class NexusDimensionSurvivalProfile(
    val level: NexusDimensionSurvivalLevel = NexusDimensionSurvivalLevel.MODERATE,
    val threatMultiplier: Float = 1f,
    val hostileSpawnMultiplier: Float = 1f,
    val mobHealthMultiplier: Float = 1f,
    val mobDamageMultiplier: Float = 1f,
    val ambientDamagePerSecond: Float = 0f,
    val maxHostileEntities: Int = 70,
    val allowHostileSpawns: Boolean = true,
    val respawnPolicy: NexusDimensionRespawnPolicy = NexusDimensionRespawnPolicy.RETURN_TO_ENTRY,
    val deathPenalty: NexusDimensionDeathPenalty = NexusDimensionDeathPenalty.VANILLA,
    val hazards: List<NexusDimensionHazard> = emptyList()
) {
    init {
        listOf(threatMultiplier, hostileSpawnMultiplier, mobHealthMultiplier, mobDamageMultiplier)
            .forEach { require(it.isFinite() && it in 0f..10f) }
        require(ambientDamagePerSecond.isFinite() && ambientDamagePerSecond in 0f..100f)
        require(maxHostileEntities in 0..256)
        require(hazards.size <= 32 && hazards.map { it.id }.distinct().size == hazards.size)
    }

    companion object {
        /** Starting presets only: creators can override every individual number afterwards. */
        fun preset(level: NexusDimensionSurvivalLevel) = when (level) {
            NexusDimensionSurvivalLevel.SAFE -> NexusDimensionSurvivalProfile(level, 0f, 0f, 1f, 1f, 0f, 0, false)
            NexusDimensionSurvivalLevel.LOW -> NexusDimensionSurvivalProfile(level, 0.75f, 0.5f, 0.9f, 0.85f, 0f, 35)
            NexusDimensionSurvivalLevel.MODERATE -> NexusDimensionSurvivalProfile(level)
            NexusDimensionSurvivalLevel.HIGH -> NexusDimensionSurvivalProfile(level, 1.5f, 1.5f, 1.35f, 1.5f, 0.1f, 100)
            NexusDimensionSurvivalLevel.EXTREME -> NexusDimensionSurvivalProfile(level, 2.5f, 2.25f, 2f, 2.5f, 0.35f, 150)
            NexusDimensionSurvivalLevel.LETHAL -> NexusDimensionSurvivalProfile(
                level, 4f, 3f, 3f, 4f, 1f, 200, true, NexusDimensionRespawnPolicy.RETURN_TO_OVERWORLD
            )
        }
    }
}


/** @deprecated Use NexusDimensionSurvivalLevel; advancement tier is a separate axis. */
@Deprecated("Use NexusDimensionSurvivalLevel.")
typealias NexusDimensionDangerLevel = NexusDimensionSurvivalLevel

/** @deprecated Use NexusDimensionSurvivalProfile; danger is not dimension advancement. */
@Deprecated("Use NexusDimensionSurvivalProfile.")
typealias NexusDimensionDangerProfile = NexusDimensionSurvivalProfile

data class NexusDimensionSpawnRule(
    val entityId: NexusResourceId,
    val weight: Int,
    val minGroupSize: Int = 1,
    val maxGroupSize: Int = 4,
    val minY: Int? = null,
    val maxY: Int? = null
) {
    init {
        require(weight in 1..10000)
        require(minGroupSize in 1..64 && maxGroupSize in minGroupSize..64)
        require(minY == null || minY in -512..512)
        require(maxY == null || maxY in -512..512)
        require(minY == null || maxY == null || maxY >= minY)
    }
}

data class NexusDimensionTravelProfile(
    val entryEnabled: Boolean = true,
    val exitEnabled: Boolean = true,
    val requiresUnlock: Boolean = false,
    val entryItem: NexusResourceId? = null,
    val returnDimension: NexusResourceId? = NexusResourceId("minecraft", "overworld")
)

/**
 * Rich Nexus authoring model. Bedrock's native custom-dimension document currently
 * exposes void generation, height, default biome and cloud height; the other
 * settings require a compatible game-side runtime adapter.
 */
data class NexusDimensionDefinition(
    val id: NexusResourceId,
    val displayName: String,
    val description: String = "",
    val generator: NexusDimensionGenerator = NexusDimensionGenerator.VOID,
    val terrainMode: NexusDimensionTerrainMode = NexusDimensionTerrainMode.VOID,
    val populationEntrypoint: String? = null,
    val minY: Int = -64,
    val heightRange: Int = 384,
    val defaultBiome: NexusResourceId = NexusResourceId("minecraft", "plains"),
    val cloudHeight: Int? = 128,
    val advancement: NexusDimensionAdvancementProfile = NexusDimensionAdvancementProfile(),
    val environment: NexusDimensionEnvironment = NexusDimensionEnvironment(),
    /** Actual player-facing survival effects only; independent of advancement.tier. */
    val survival: NexusDimensionSurvivalProfile = NexusDimensionSurvivalProfile(),
    val spawnRules: List<NexusDimensionSpawnRule> = emptyList(),
    val travel: NexusDimensionTravelProfile = NexusDimensionTravelProfile()
) {
    init {
        require(id.namespace != "minecraft") { "The minecraft namespace is reserved." }
        require(displayName.isNotBlank() && displayName.length <= 100 && description.length <= 1000)
        require(minY in -512..512 && heightRange in 16..1024 && minY + heightRange <= 512)
        require(cloudHeight == null || cloudHeight in -512..512)
        require(spawnRules.size <= 128 && spawnRules.map { it.entityId }.distinct().size == spawnRules.size)
        if (terrainMode == NexusDimensionTerrainMode.SCRIPTED_BLOCKS) require(populationEntrypoint != null)
        populationEntrypoint?.let { path ->
            require(path.startsWith("scripts/") && !path.startsWith("/") && !path.contains('\\') &&
                path.split('/').none { it.isBlank() || it == "." || it == ".." } &&
                path.endsWith(".js", ignoreCase = true)) {
                "Population entrypoint must be a safe .js path under scripts/."
            }
        }
    }

    /** Native Bedrock JSON subset; the runtime adapter owns its internal installation path. */
    fun toBedrockDimensionJson(formatVersion: String = "1.26.50"): JSONObject {
        require(formatVersion.matches(Regex("[0-9]+\\.[0-9]+\\.[0-9]+")))
        val components = JSONObject()
            .put("minecraft:generation", JSONObject().put("generator_type", "void"))
            .put("minecraft:dimension_height", JSONObject().put("min_y", minY).put("height_range", heightRange))
            .put("minecraft:default_biome", JSONObject().put("biome", defaultBiome.toString()))
        cloudHeight?.let { components.put("minecraft:clouds", JSONObject().put("height", it)) }
        return JSONObject().put("format_version", formatVersion).put(
            "minecraft:dimension",
            JSONObject().put("description", JSONObject().put("identifier", id.toString()))
                .put("components", components)
        )
    }

    fun toNexusJson(): JSONObject {
        val hazards = JSONArray()
        survival.hazards.forEach { h ->
            hazards.put(JSONObject().put("id", h.id).put("type", h.type.name.lowercase())
                .put("damagePerSecond", h.damagePerSecond.toDouble()).put("intervalTicks", h.intervalTicks)
                .put("requiresExposure", h.requiresExposure).putNullable("minY", h.minY).putNullable("maxY", h.maxY))
        }
        val spawns = JSONArray()
        spawnRules.forEach { s ->
            spawns.put(JSONObject().put("entity", s.entityId.toString()).put("weight", s.weight)
                .put("minGroupSize", s.minGroupSize).put("maxGroupSize", s.maxGroupSize)
                .putNullable("minY", s.minY).putNullable("maxY", s.maxY))
        }
        val environmentJson = JSONObject().put("weather", environment.weather.name.lowercase())
            .put("dayCycleEnabled", environment.dayCycleEnabled).put("timeOfDay", environment.timeOfDay)
            .put("gravityMultiplier", environment.gravityMultiplier.toDouble()).put("fogColor", environment.fogColor)
            .put("fogStart", environment.fogStart.toDouble()).put("fogEnd", environment.fogEnd)
        environment.ambientSound?.let { environmentJson.put("ambientSound", it.toString()) }
        val survivalJson = JSONObject().put("level", survival.level.name.lowercase())
            .put("threatMultiplier", survival.threatMultiplier.toDouble())
            .put("hostileSpawnMultiplier", survival.hostileSpawnMultiplier.toDouble())
            .put("mobHealthMultiplier", survival.mobHealthMultiplier.toDouble())
            .put("mobDamageMultiplier", survival.mobDamageMultiplier.toDouble())
            .put("ambientDamagePerSecond", survival.ambientDamagePerSecond.toDouble())
            .put("maxHostileEntities", survival.maxHostileEntities).put("allowHostileSpawns", survival.allowHostileSpawns)
            .put("respawnPolicy", survival.respawnPolicy.name.lowercase())
            .put("deathPenalty", survival.deathPenalty.name.lowercase()).put("hazards", hazards)
        val terrainJson = JSONObject().put("mode", terrainMode.name.lowercase())
        populationEntrypoint?.let { terrainJson.put("populationEntrypoint", it) }
        val travelJson = JSONObject().put("entryEnabled", travel.entryEnabled)
            .put("exitEnabled", travel.exitEnabled).put("requiresUnlock", travel.requiresUnlock)
        travel.entryItem?.let { travelJson.put("entryItem", it.toString()) }
        travel.returnDimension?.let { travelJson.put("returnDimension", it.toString()) }

        val advancementJson = JSONObject().put("tier", advancement.tier.name.lowercase())
        val advancedFeatures = JSONArray()
        advancement.features.forEach { advancedFeatures.put(it.name.lowercase()) }
        advancementJson.put("features", advancedFeatures)

        return JSONObject().put("schemaVersion", 1).put("id", id.toString()).put("name", displayName)
            .put("description", description).put("generator", generator.name.lowercase())
            .put("minY", minY).put("heightRange", heightRange).put("defaultBiome", defaultBiome.toString())
            .put("cloudHeight", cloudHeight ?: JSONObject.NULL).put("terrain", terrainJson)
            .put("advancement", advancementJson).put("environment", environmentJson)
            .put("survival", survivalJson).put("spawnRules", spawns).put("travel", travelJson)
    }

    companion object {
        fun fromNexusJson(source: String): NexusDimensionDefinition {
            require(source.toByteArray(Charsets.UTF_8).size <= 128 * 1024) { "Dimension definition exceeds 128 KB." }
            val root = JSONObject(source)
            require(root.optInt("schemaVersion", -1) == 1) { "Unsupported Nexus dimension schema version." }
            val terrain = root.optJSONObject("terrain") ?: JSONObject()
            val env = root.optJSONObject("environment") ?: JSONObject()
            // Legacy schema-v1 danger is still accepted; new documents use survival.
            val d = root.optJSONObject("survival") ?: root.optJSONObject("danger") ?: JSONObject()
            val advanced = root.optJSONObject("advancement") ?: JSONObject()
            val advancedFeatures = advanced.optJSONArray("features") ?: JSONArray()
            val advancement = NexusDimensionAdvancementProfile(
                enumValue(advanced.optString("tier", "foundation")),
                (0 until advancedFeatures.length()).map { i ->
                    enumValue<NexusDimensionAdvancedFeature>(advancedFeatures.getString(i))
                }
            )
            val travel = root.optJSONObject("travel") ?: JSONObject()
            val hazardsJson = d.optJSONArray("hazards") ?: JSONArray()
            val hazards = (0 until hazardsJson.length()).map { i ->
                val h = hazardsJson.getJSONObject(i)
                NexusDimensionHazard(h.getString("id"), enumValue(h.getString("type")),
                    h.getDouble("damagePerSecond").toFloat(), h.optInt("intervalTicks", 20),
                    h.optionalInt("minY"), h.optionalInt("maxY"), h.optBoolean("requiresExposure", true))
            }
            val spawnsJson = root.optJSONArray("spawnRules") ?: JSONArray()
            val spawns = (0 until spawnsJson.length()).map { i ->
                val s = spawnsJson.getJSONObject(i)
                NexusDimensionSpawnRule(NexusResourceId.parse(s.getString("entity")), s.getInt("weight"),
                    s.optInt("minGroupSize", 1), s.optInt("maxGroupSize", 4),
                    s.optionalInt("minY"), s.optionalInt("maxY"))
            }
            val level = enumValue<NexusDimensionSurvivalLevel>(d.optString("level", "moderate"))
            return NexusDimensionDefinition(
                id = NexusResourceId.parse(root.getString("id")),
                displayName = root.getString("name"),
                description = root.optString("description", ""),
                generator = enumValue(root.optString("generator", "void")),
                terrainMode = enumValue(terrain.optString("mode", "void")),
                populationEntrypoint = terrain.optString("populationEntrypoint", "").ifBlank { null },
                minY = root.optInt("minY", -64), heightRange = root.optInt("heightRange", 384),
                defaultBiome = NexusResourceId.parse(root.optString("defaultBiome", "minecraft:plains")),
                cloudHeight = if (root.has("cloudHeight")) root.optionalInt("cloudHeight") else 128,
                advancement = advancement,
                environment = NexusDimensionEnvironment(
                    enumValue(env.optString("weather", "dynamic")), env.optBoolean("dayCycleEnabled", true),
                    env.optInt("timeOfDay", 6000), env.optDouble("gravityMultiplier", 1.0).toFloat(),
                    env.optString("fogColor", "#607080"), env.optDouble("fogStart", 0.0).toFloat(),
                    env.optDouble("fogEnd", 128.0).toFloat(),
                    env.optString("ambientSound", "").ifBlank { null }?.let { NexusResourceId.parse(it) }
                ),
                survival = NexusDimensionSurvivalProfile(
                    level, d.optDouble("threatMultiplier", 1.0).toFloat(),
                    d.optDouble("hostileSpawnMultiplier", 1.0).toFloat(),
                    d.optDouble("mobHealthMultiplier", 1.0).toFloat(),
                    d.optDouble("mobDamageMultiplier", 1.0).toFloat(),
                    d.optDouble("ambientDamagePerSecond", 0.0).toFloat(),
                    d.optInt("maxHostileEntities", 70), d.optBoolean("allowHostileSpawns", true),
                    enumValue(d.optString("respawnPolicy", "return_to_entry")),
                    enumValue(d.optString("deathPenalty", "vanilla")), hazards
                ),
                spawnRules = spawns,
                travel = NexusDimensionTravelProfile(
                    travel.optBoolean("entryEnabled", true), travel.optBoolean("exitEnabled", true),
                    travel.optBoolean("requiresUnlock", false),
                    travel.optString("entryItem", "").ifBlank { null }?.let { NexusResourceId.parse(it) },
                    travel.optString("returnDimension", "minecraft:overworld")
                        .ifBlank { null }?.let { NexusResourceId.parse(it) }
                )
            )
        }

        private inline fun <reified T : Enum<T>> enumValue(value: String): T {
            val normalized = value.replace('-', '_').uppercase()
            return enumValues<T>().firstOrNull { it.name == normalized }
                ?: throw IllegalArgumentException("Unsupported enum value.")
        }
    }
}

class NexusDimensionRegistry {
    private val lock = ReentrantReadWriteLock()
    private val values = linkedMapOf<NexusResourceId, NexusDimensionDefinition>()
    fun register(definition: NexusDimensionDefinition) = lock.write {
        require(!values.containsKey(definition.id)) { "Dimension " + definition.id + " is already registered." }
        values[definition.id] = definition
    }
    fun find(id: NexusResourceId): NexusDimensionDefinition? = lock.read { values[id] }
    fun all(): List<NexusDimensionDefinition> = lock.read { values.values.toList() }
}

enum class NexusDimensionRuntimeCapability {
    CUSTOM_DIMENSION_REGISTRATION, CUSTOM_DIMENSION_HEIGHTS, CUSTOM_DIMENSION_BIOME,
    CUSTOM_DIMENSION_CLOUDS, SCRIPTED_TERRAIN, DIMENSION_ENVIRONMENT, DIMENSION_PHYSICS,
    DIMENSION_DANGER_RULES, DIMENSION_SPAWN_RULES, DIMENSION_TRAVEL_RULES,
    PROCEDURAL_STRUCTURE_GENERATION, MULTI_LAYERED_REALITY, TIME_DILATION,
    SPACETIME_DISTORTION, DYNAMIC_WEATHER_SYSTEMS, BIOME_TRANSITIONS,
    CUSTOM_RENDERING_PIPELINE, PORTAL_NETWORKS, CROSS_DIMENSION_EVENTS,
    DIMENSION_INSTANCING, ENTITY_AI_OVERRIDES, CUSTOM_SPAWN_DIRECTOR,
    WORLD_STATE_PERSISTENCE, SCRIPTED_ENVIRONMENT_EVENTS, CUSTOM_CELESTIAL_CYCLE
}

/** Exact runtime capability required by each declarative high-advancement feature. */
fun NexusDimensionAdvancedFeature.requiredRuntimeCapability(): NexusDimensionRuntimeCapability =
    when (this) {
        NexusDimensionAdvancedFeature.SCRIPTED_TERRAIN_GENERATION -> NexusDimensionRuntimeCapability.SCRIPTED_TERRAIN
        NexusDimensionAdvancedFeature.PROCEDURAL_STRUCTURE_GENERATION -> NexusDimensionRuntimeCapability.PROCEDURAL_STRUCTURE_GENERATION
        NexusDimensionAdvancedFeature.MULTI_LAYERED_REALITY -> NexusDimensionRuntimeCapability.MULTI_LAYERED_REALITY
        NexusDimensionAdvancedFeature.CUSTOM_PHYSICS,
        NexusDimensionAdvancedFeature.GRAVITY_FIELDS -> NexusDimensionRuntimeCapability.DIMENSION_PHYSICS
        NexusDimensionAdvancedFeature.TIME_DILATION -> NexusDimensionRuntimeCapability.TIME_DILATION
        NexusDimensionAdvancedFeature.SPACETIME_DISTORTION -> NexusDimensionRuntimeCapability.SPACETIME_DISTORTION
        NexusDimensionAdvancedFeature.DYNAMIC_WEATHER_SYSTEMS -> NexusDimensionRuntimeCapability.DYNAMIC_WEATHER_SYSTEMS
        NexusDimensionAdvancedFeature.BIOME_TRANSITIONS -> NexusDimensionRuntimeCapability.BIOME_TRANSITIONS
        NexusDimensionAdvancedFeature.CUSTOM_RENDERING_PIPELINE -> NexusDimensionRuntimeCapability.CUSTOM_RENDERING_PIPELINE
        NexusDimensionAdvancedFeature.PORTAL_NETWORKS -> NexusDimensionRuntimeCapability.PORTAL_NETWORKS
        NexusDimensionAdvancedFeature.CROSS_DIMENSION_EVENTS -> NexusDimensionRuntimeCapability.CROSS_DIMENSION_EVENTS
        NexusDimensionAdvancedFeature.DIMENSION_INSTANCING -> NexusDimensionRuntimeCapability.DIMENSION_INSTANCING
        NexusDimensionAdvancedFeature.ENTITY_AI_OVERRIDES -> NexusDimensionRuntimeCapability.ENTITY_AI_OVERRIDES
        NexusDimensionAdvancedFeature.CUSTOM_SPAWN_DIRECTOR -> NexusDimensionRuntimeCapability.CUSTOM_SPAWN_DIRECTOR
        NexusDimensionAdvancedFeature.WORLD_STATE_PERSISTENCE -> NexusDimensionRuntimeCapability.WORLD_STATE_PERSISTENCE
        NexusDimensionAdvancedFeature.SCRIPTED_ENVIRONMENT_EVENTS -> NexusDimensionRuntimeCapability.SCRIPTED_ENVIRONMENT_EVENTS
        NexusDimensionAdvancedFeature.CUSTOM_CELESTIAL_CYCLE -> NexusDimensionRuntimeCapability.CUSTOM_CELESTIAL_CYCLE
    }
enum class NexusDimensionActivationState { ACTIVE, UNSUPPORTED, REJECTED, FAILED }
data class NexusDimensionActivationResult(
    val dimensionId: NexusResourceId,
    val state: NexusDimensionActivationState,
    val message: String
)

/** Resolves declared requirements; it does not activate or emulate missing engine features. */
fun NexusDimensionDefinition.requiredRuntimeCapabilities(): Set<NexusDimensionRuntimeCapability> =
    buildSet {
        add(NexusDimensionRuntimeCapability.CUSTOM_DIMENSION_REGISTRATION)
        if (minY != -64 || heightRange != 384) add(NexusDimensionRuntimeCapability.CUSTOM_DIMENSION_HEIGHTS)
        if (defaultBiome != NexusResourceId("minecraft", "plains")) add(NexusDimensionRuntimeCapability.CUSTOM_DIMENSION_BIOME)
        if (cloudHeight != null) add(NexusDimensionRuntimeCapability.CUSTOM_DIMENSION_CLOUDS)
        if (terrainMode == NexusDimensionTerrainMode.SCRIPTED_BLOCKS) add(NexusDimensionRuntimeCapability.SCRIPTED_TERRAIN)
        if (environment != NexusDimensionEnvironment()) add(NexusDimensionRuntimeCapability.DIMENSION_ENVIRONMENT)
        if (environment.gravityMultiplier != 1.0f) add(NexusDimensionRuntimeCapability.DIMENSION_PHYSICS)
        if (survival != NexusDimensionSurvivalProfile()) add(NexusDimensionRuntimeCapability.DIMENSION_DANGER_RULES)
        if (spawnRules.isNotEmpty()) add(NexusDimensionRuntimeCapability.DIMENSION_SPAWN_RULES)
        if (travel != NexusDimensionTravelProfile()) add(NexusDimensionRuntimeCapability.DIMENSION_TRAVEL_RULES)
        advancement.features.forEach { add(it.requiredRuntimeCapability()) }
    }

/** Only a game-side adapter that truly controls the live world may implement this contract. */
interface NexusDimensionRuntimeAdapter {
    fun capabilities(): Set<NexusDimensionRuntimeCapability>
    fun register(definition: NexusDimensionDefinition): NexusDimensionActivationResult
}

/** Allows callers to block activation when even one declared capability is unavailable. */
fun NexusDimensionRuntimeAdapter.missingCapabilities(
    definition: NexusDimensionDefinition
): Set<NexusDimensionRuntimeCapability> = definition.requiredRuntimeCapabilities() - capabilities()

private fun JSONObject.putNullable(key: String, value: Int?): JSONObject {
    if (value != null) put(key, value)
    return this
}
private fun JSONObject.optionalInt(key: String): Int? = if (!has(key) || isNull(key)) null else getInt(key)
