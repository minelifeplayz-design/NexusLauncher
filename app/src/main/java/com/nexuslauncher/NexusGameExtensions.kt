package com.nexuslauncher

import android.content.Context
import android.content.Intent
import java.io.File
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Stable seam between Nexus UI/features and a future Bedrock runtime adapter.
 *
 * API v1 deliberately exposes capability checks instead of pretending that the
 * stock Minecraft package can be modified by a launcher.
 */
const val NEXUS_GAME_EXTENSION_API = 1

enum class NexusRuntimeCapability {
    LAUNCH_INSTALLED_GAME,
    INSTALL_USER_PROVIDED_APK,
    GAME_SETTINGS_BRIDGE,
    MOD_LOADING,
    HUD_TELEMETRY,
    IN_GAME_OVERLAY,
    GAME_EXTENSION_INSTALL,
    GAME_FEATURE_COMMANDS
}

data class NexusFeatureDescriptor(
    val id: String,
    val name: String,
    val description: String,
    val requiredCapabilities: Set<NexusRuntimeCapability> = emptySet()
) {
    init {
        require(id.matches(Regex("[a-z0-9][a-z0-9._-]{1,63}"))) {
            "Feature IDs must be 2-64 lowercase characters and use only a-z, 0-9, dot, underscore or hyphen."
        }
        require(name.isNotBlank())
        require(description.isNotBlank())
    }
}

/** Implement this interface to register a new launcher/game feature module. */
interface NexusFeatureModule {
    val descriptor: NexusFeatureDescriptor
}

/** Implement this interface for features that consume game HUD telemetry. */
interface NexusHudFeatureModule : NexusFeatureModule {
    fun onHudSnapshot(snapshot: NexusHudSnapshot)
}

enum class NexusArmorSlot { HELMET, CHESTPLATE, LEGGINGS, BOOTS }

data class NexusArmorPiece(
    val slot: NexusArmorSlot,
    val durabilityPercent: Int? = null
) {
    init {
        require(durabilityPercent == null || durabilityPercent in 0..100)
    }
}

data class NexusHudSnapshot(
    val health: Float? = null,
    val maxHealth: Float? = null,
    val armorPoints: Int? = null,
    val maxArmorPoints: Int = 20,
    val armorPieces: List<NexusArmorPiece> = emptyList(),
    val capturedAtMillis: Long = System.currentTimeMillis()
) {
    init {
        require(health == null || health >= 0f)
        require(maxHealth == null || maxHealth >= 0f)
        require(armorPoints == null || armorPoints >= 0)
        require(maxArmorPoints > 0)
    }
}

/**
 * Runtime adapters publish normalized telemetry here. The stock Android
 * Minecraft app does not publish it; a compatible game-side bridge is required.
 */
object NexusHudEventBus {
    private val listeners = CopyOnWriteArraySet<(NexusHudSnapshot) -> Unit>()

    fun subscribe(listener: (NexusHudSnapshot) -> Unit): AutoCloseable {
        listeners.add(listener)
        return AutoCloseable { listeners.remove(listener) }
    }

    fun publish(snapshot: NexusHudSnapshot) {
        NexusFeatureRegistry.all()
            .filterIsInstance<NexusHudFeatureModule>()
            .forEach { module -> runCatching { module.onHudSnapshot(snapshot) } }
        listeners.forEach { listener -> runCatching { listener(snapshot) } }
    }
}

/** Registry used by Nexus to discover built-in and future feature modules. */
object NexusFeatureRegistry {
    private val modules = linkedMapOf<String, NexusFeatureModule>()

    init {
        register(ArmorHudFeatureModule)
    }

    @Synchronized
    fun register(module: NexusFeatureModule) {
        val id = module.descriptor.id
        val current = modules[id]
        require(current == null || current === module) {
            "A Nexus feature is already registered with ID '$id'."
        }
        modules[id] = module
    }

    @Synchronized
    fun all(): List<NexusFeatureModule> = modules.values.toList()
}

/**
 * Reference Armor HUD module. It is registered now, but remains unavailable
 * until a runtime can supply HUD telemetry and an in-game overlay host.
 */
object ArmorHudFeatureModule : NexusHudFeatureModule {
    override val descriptor = NexusFeatureDescriptor(
        id = "nexus.armor-hud",
        name = "Armor HUD",
        description = "Shows armor points and equipment durability over gameplay.",
        requiredCapabilities = setOf(
            NexusRuntimeCapability.HUD_TELEMETRY,
            NexusRuntimeCapability.IN_GAME_OVERLAY
        )
    )

    @Volatile
    private var latestSnapshot: NexusHudSnapshot? = null

    fun latestSnapshot(): NexusHudSnapshot? = latestSnapshot

    override fun onHudSnapshot(snapshot: NexusHudSnapshot) {
        latestSnapshot = snapshot
    }
}

/** Implement this interface when a real game runtime/loader is integrated. */
interface NexusGameRuntimeBridge {
    val apiVersion: Int
    fun capabilities(context: Context): Set<NexusRuntimeCapability>
    fun launch(context: Context): Boolean

    /** Installs a runtime-compatible extension package, when the adapter supports it. */
    fun installExtension(context: Context, extensionFile: File): Boolean = false

    /** Sends a typed-by-convention command to a registered in-game feature. */
    fun sendFeatureCommand(
        context: Context,
        featureId: String,
        command: String,
        values: Map<String, String> = emptyMap()
    ): Boolean = false
}

/** Current adapter: launches the normal Android-installed Minecraft app only. */
object AndroidInstalledMinecraftBridge : NexusGameRuntimeBridge {
    private const val MINECRAFT_PACKAGE_NAME = "com.mojang.minecraftpe"

    override val apiVersion: Int = NEXUS_GAME_EXTENSION_API

    override fun capabilities(context: Context): Set<NexusRuntimeCapability> {
        val installed = runCatching {
            context.packageManager.getPackageInfo(MINECRAFT_PACKAGE_NAME, 0)
        }.isSuccess
        return if (installed) setOf(NexusRuntimeCapability.LAUNCH_INSTALLED_GAME) else emptySet()
    }

    override fun launch(context: Context): Boolean {
        val intent: Intent = context.packageManager.getLaunchIntentForPackage(MINECRAFT_PACKAGE_NAME)
            ?: return false
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
