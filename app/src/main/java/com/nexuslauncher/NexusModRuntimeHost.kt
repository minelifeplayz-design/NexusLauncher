package com.nexuslauncher

import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

/**
 * Runtime-neutral, deterministic lifecycle/event dispatcher for trusted runtime adapters.
 *
 * This is executable Kotlin infrastructure, not a Minecraft injection mechanism. The
 * game adapter must publish real game events into this bus and expose only capabilities
 * implemented by that adapter. Event payloads are bounded JSON strings to keep the
 * contract portable across JavaScript/native adapters.
 */
enum class NexusModLifecycle { DISCOVERED, INITIALIZING, ACTIVE, DISABLED, FAILED }

data class NexusRuntimeEvent(
    val name: String,
    val payloadJson: String = "{}",
    val sequence: Long = 0L
) {
    init {
        require(name.matches(Regex("[a-z][a-z0-9_.-]{1,95}"))) { "Invalid runtime event name." }
        require(payloadJson.isNotBlank() && payloadJson.length <= 64 * 1024) {
            "Runtime event payload must be between 1 byte and 64 KB."
        }
        require(sequence >= 0L) { "Event sequence cannot be negative." }
    }
}

data class NexusRuntimeCapabilitySpec(
    val id: String,
    val description: String
) {
    init {
        require(id.matches(Regex("[a-z][a-z0-9_.-]{0,63}"))) { "Invalid capability ID." }
        require(description.isNotBlank() && description.length <= 256)
    }
}

data class NexusModRuntimeStatus(
    val modId: String,
    val lifecycle: NexusModLifecycle,
    val grantedCapabilities: Set<String>,
    val failureMessage: String? = null
)

fun interface NexusRuntimeEventHandler {
    fun handle(event: NexusRuntimeEvent)
}

/**
 * A bounded event bus. Registrations are namespaced by mod, delivery order is stable,
 * and one failing handler disables only its own mod's subscriptions.
 */
class NexusModRuntimeHost(
    implementedCapabilities: Collection<NexusRuntimeCapabilitySpec>,
    private val maxHandlersPerMod: Int = 128,
    private val maxTotalHandlers: Int = 2048
) {
    private data class HandlerRecord(
        val modId: String,
        val eventName: String,
        val priority: Int,
        val order: Long,
        val handler: NexusRuntimeEventHandler
    )

    private data class ModRecord(
        var lifecycle: NexusModLifecycle,
        val requested: Set<String>,
        val granted: Set<String>,
        var failure: String? = null
    )

    private val lock = ReentrantReadWriteLock()
    private val capabilities = implementedCapabilities.associateBy { it.id }
    private val mods = linkedMapOf<String, ModRecord>()
    private val handlers = mutableListOf<HandlerRecord>()
    private var nextOrder = 0L

    init {
        require(capabilities.size == implementedCapabilities.size) { "Duplicate runtime capability IDs." }
        require(maxHandlersPerMod in 1..1024)
        require(maxTotalHandlers in 1..16384)
    }

    /** Register a mod's requested and explicitly approved capabilities before initialization. */
    fun discover(modId: String, requestedCapabilities: Set<String>, grantedCapabilities: Set<String>) = lock.write {
        require(modId.matches(Regex("[a-z0-9][a-z0-9._-]{1,63}"))) { "Invalid mod ID." }
        require(!mods.containsKey(modId)) { "Mod '$modId' is already registered." }
        require(requestedCapabilities.size <= 64 && grantedCapabilities.size <= 64) {
            "A mod may declare at most 64 capabilities."
        }
        require(requestedCapabilities.all { it.matches(Regex("[a-z][a-z0-9._-]{0,63}")) }) {
            "Invalid requested capability ID."
        }
        require(grantedCapabilities.all { it in requestedCapabilities }) {
            "A capability cannot be granted unless the mod requested it."
        }
        require(grantedCapabilities.all { it in capabilities }) {
            "A requested capability is not implemented by this runtime."
        }
        mods[modId] = ModRecord(NexusModLifecycle.DISCOVERED, requestedCapabilities.toSet(), grantedCapabilities.toSet())
    }

    fun activate(modId: String) = lock.write {
        val record = mods[modId] ?: throw IllegalArgumentException("Unknown mod '$modId'.")
        require(record.lifecycle == NexusModLifecycle.DISCOVERED) { "Only discovered mods can be activated." }
        record.lifecycle = NexusModLifecycle.ACTIVE
    }

    /** Adds a subscription only for an active mod; event names are stable API identifiers. */
    fun subscribe(modId: String, eventName: String, priority: Int = 0, handler: NexusRuntimeEventHandler) = lock.write {
        val record = mods[modId] ?: throw IllegalArgumentException("Unknown mod '$modId'.")
        require(record.lifecycle == NexusModLifecycle.ACTIVE) { "Mod must be active before subscribing." }
        require(eventName.matches(Regex("[a-z][a-z0-9_.-]{1,95}"))) { "Invalid event name." }
        require(handlers.count { it.modId == modId } < maxHandlersPerMod) { "Mod handler limit reached." }
        require(handlers.size < maxTotalHandlers) { "Runtime handler limit reached." }
        handlers += HandlerRecord(modId, eventName, priority, nextOrder++, handler)
    }

    /**
     * Delivers an event synchronously in descending priority, then registration order.
     * Exceptions are contained and disable the offending mod rather than escaping into
     * the game's event loop. Returns the number of handlers that completed successfully.
     */
    fun publish(event: NexusRuntimeEvent): Int {
        val snapshot = lock.read {
            handlers.filter { it.eventName == event.name && mods[it.modId]?.lifecycle == NexusModLifecycle.ACTIVE }
                .sortedWith(compareByDescending<HandlerRecord> { it.priority }.thenBy { it.order })
        }
        var delivered = 0
        snapshot.forEach { entry ->
            if (status(entry.modId)?.lifecycle != NexusModLifecycle.ACTIVE) return@forEach
            try {
                entry.handler.handle(event)
                delivered++
            } catch (failure: Exception) {
                disable(entry.modId, failure.message ?: failure::class.java.simpleName)
            }
        }
        return delivered
    }

    fun disable(modId: String, reason: String = "Disabled by host") = lock.write {
        val record = mods[modId] ?: throw IllegalArgumentException("Unknown mod '$modId'.")
        record.lifecycle = NexusModLifecycle.DISABLED
        record.failure = reason.take(512)
        handlers.removeAll { it.modId == modId }
    }

    fun status(modId: String): NexusModRuntimeStatus? = lock.read {
        mods[modId]?.let { NexusModRuntimeStatus(modId, it.lifecycle, it.granted.toSet(), it.failure) }
    }

    fun statuses(): List<NexusModRuntimeStatus> = lock.read {
        mods.map { (id, record) -> NexusModRuntimeStatus(id, record.lifecycle, record.granted.toSet(), record.failure) }
    }

    fun implementedCapabilities(): List<NexusRuntimeCapabilitySpec> = capabilities.values.sortedBy { it.id }
}
