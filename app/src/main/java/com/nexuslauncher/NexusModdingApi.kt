package com.nexuslauncher

import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

/**
 * Public contract for the future Nexus Mod SDK.
 *
 * This is a declaration/registry layer only. It does not inject code into Minecraft,
 * register content with Bedrock, or execute mod scripts. A compatible game runtime
 * adapter must implement those operations before a declared feature becomes active.
 */
const val NEXUS_MOD_API_VERSION = 1

/** Stable namespaced identifier, e.g. "example:crystal_ore". */
data class NexusResourceId(val namespace: String, val path: String) {
    init {
        require(namespace.matches(Regex("[a-z0-9_.-]{1,64}"))) { "Invalid resource namespace." }
        require(path.matches(Regex("[a-z0-9_./-]{1,128}")) && !path.startsWith("/") &&
            path.split('/').none { it == "." || it == ".." || it.isEmpty() }) {
            "Invalid resource path."
        }
    }

    override fun toString(): String = "$namespace:$path"

    companion object {
        fun parse(value: String): NexusResourceId {
            val split = value.split(':', limit = 2)
            require(split.size == 2) { "Resource IDs must use namespace:path syntax." }
            return NexusResourceId(split[0], split[1])
        }
    }
}

enum class NexusContentKind { ITEM, BLOCK, ENTITY, RECIPE, EFFECT, BIOME, DIMENSION, COMPONENT }

data class NexusContentDefinition(
    val id: NexusResourceId,
    val kind: NexusContentKind,
    val displayName: String,
    /** Runtime-neutral JSON object encoded as a string; validated by the adapter's schema. */
    val definitionJson: String
) {
    init {
        require(displayName.isNotBlank() && displayName.length <= 128)
        require(definitionJson.isNotBlank() && definitionJson.length <= 256 * 1024)
    }
}

/**
 * Duplicate-safe content registry. Definitions are metadata until a runtime adapter
 * confirms it has translated and registered them with the game.
 */
class NexusContentRegistry {
    private val lock = ReentrantReadWriteLock()
    private val definitions = linkedMapOf<NexusResourceId, NexusContentDefinition>()

    fun register(definition: NexusContentDefinition) = lock.write {
        val existing = definitions[definition.id]
        require(existing == null) {
            "Content ID '${definition.id}' is already registered."
        }
        definitions[definition.id] = definition
    }

    fun find(id: NexusResourceId): NexusContentDefinition? = lock.read { definitions[id] }

    fun all(): List<NexusContentDefinition> = lock.read { definitions.values.toList() }

    fun ofKind(kind: NexusContentKind): List<NexusContentDefinition> =
        lock.read { definitions.values.filter { it.kind == kind } }
}

/** Named, versioned game hook that a runtime may expose to mixin-style extensions. */
data class NexusMixinPoint(
    val id: String,
    val target: String,
    val minApiVersion: Int = NEXUS_MOD_API_VERSION,
    val maxApiVersion: Int = NEXUS_MOD_API_VERSION,
    val description: String
) {
    init {
        require(id.matches(Regex("[a-z][a-z0-9_.-]{1,95}"))) { "Invalid mixin point ID." }
        require(target.isNotBlank() && target.length <= 200) { "Invalid mixin target." }
        require(minApiVersion > 0 && maxApiVersion >= minApiVersion)
        require(description.isNotBlank())
    }
}

/**
 * Declarative mixin/transform registration. No arbitrary class name or executable
 * payload is loaded here. The runtime adapter must whitelist supported hook points
 * and provide the actual implementation using its documented SDK.
 */
data class NexusMixinDeclaration(
    val id: String,
    val modId: String,
    val pointId: String,
    val priority: Int = 0,
    val requiredApiVersion: Int = NEXUS_MOD_API_VERSION
) {
    init {
        require(id.matches(Regex("[a-z0-9][a-z0-9._-]{1,95}"))) { "Invalid mixin declaration ID." }
        require(modId.matches(Regex("[a-z0-9][a-z0-9._-]{1,63}"))) { "Invalid mod ID." }
        require(pointId.matches(Regex("[a-z][a-z0-9_.-]{1,95}"))) { "Invalid mixin point ID." }
        require(requiredApiVersion > 0)
    }
}

class NexusMixinRegistry(
    hookPoints: Collection<NexusMixinPoint>
) {
    private val lock = ReentrantReadWriteLock()
    private val points = hookPoints.associateBy { it.id }
    private val declarations = linkedMapOf<String, NexusMixinDeclaration>()

    init {
        require(points.size == hookPoints.size) { "Duplicate mixin point IDs." }
    }

    fun register(declaration: NexusMixinDeclaration) = lock.write {
        val point = points[declaration.pointId]
            ?: throw IllegalArgumentException("Unknown mixin point '${declaration.pointId}'.")
        require(declaration.requiredApiVersion in point.minApiVersion..point.maxApiVersion) {
            "Mixin '${declaration.id}' requires an incompatible API version."
        }
        val key = "${declaration.modId}:${declaration.id}"
        require(!declarations.containsKey(key)) { "Mixin declaration '$key' is already registered." }
        declarations[key] = declaration
    }

    fun forPoint(pointId: String): List<NexusMixinDeclaration> = lock.read {
        require(points.containsKey(pointId)) { "Unknown mixin point '$pointId'." }
        declarations.values.filter { it.pointId == pointId }
            .sortedWith(compareByDescending<NexusMixinDeclaration> { it.priority }.thenBy { it.modId }.thenBy { it.id })
    }

    fun all(): List<NexusMixinDeclaration> = lock.read {
        declarations.values.sortedWith(compareBy<NexusMixinDeclaration> { it.pointId }
            .thenByDescending { it.priority }.thenBy { it.modId }.thenBy { it.id })
    }
}

/** One isolated registry bundle for a single mod installation/session. */
data class NexusModContext(
    val modId: String,
    val content: NexusContentRegistry,
    val mixins: NexusMixinRegistry,
    val dimensions: NexusDimensionRegistry = NexusDimensionRegistry()
)

/**
 * Standard dimension hook names reserved by the Nexus SDK. These are stable
 * declaration targets only; a runtime must explicitly expose each hook before use.
 */
object NexusStandardMixinPoints {
    val DIMENSION_HOOKS = listOf(
        NexusMixinPoint("dimension.lifecycle.register", "DimensionRegistry.register", description = "Validate and register a dimension before world start."),
        NexusMixinPoint("dimension.world.populate", "DimensionWorld.populate", description = "Populate a newly created dimension using the mod's script adapter."),
        NexusMixinPoint("dimension.player.enter", "DimensionPlayer.enter", description = "Run when a player enters a custom dimension."),
        NexusMixinPoint("dimension.player.exit", "DimensionPlayer.exit", description = "Run when a player leaves a custom dimension."),
        NexusMixinPoint("dimension.environment.tick", "DimensionEnvironment.tick", description = "Apply supported environment settings during dimension ticks."),
        NexusMixinPoint("dimension.hazard.evaluate", "DimensionHazard.evaluate", description = "Evaluate configured environmental hazards for an entity."),
        NexusMixinPoint("dimension.entity.spawn", "DimensionSpawnRules.evaluate", description = "Evaluate custom dimension spawn rules."),
        NexusMixinPoint("dimension.player.death", "DimensionRespawn.resolve", description = "Resolve dimension-specific death and respawn rules.")
    )

    fun createRegistry(additionalPoints: Collection<NexusMixinPoint> = emptyList()) =
        NexusMixinRegistry(DIMENSION_HOOKS + additionalPoints)
}

interface NexusModInitializer {
    /** Called by a compatible, trusted mod loader; not called by the launcher today. */
    fun onInitialize(context: NexusModContext)
}
