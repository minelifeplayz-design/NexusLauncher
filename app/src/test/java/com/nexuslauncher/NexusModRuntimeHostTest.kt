package com.nexuslauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class NexusModRuntimeHostTest {
    private val host = NexusModRuntimeHost(
        listOf(
            NexusRuntimeCapabilitySpec("events.player", "Receive player lifecycle events."),
            NexusRuntimeCapabilitySpec("world.read", "Read world state.")
        )
    )

    @Test
    fun onlyRequestedImplementedCapabilitiesCanBeGranted() {
        assertThrows(IllegalArgumentException::class.java) {
            host.discover("example.mod", setOf("events.player"), setOf("world.read"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            host.discover("example.other", setOf("unknown.capability"), setOf("unknown.capability"))
        }
        host.discover("example.good", setOf("events.player"), setOf("events.player"))
        assertEquals(setOf("events.player"), host.status("example.good")?.grantedCapabilities)
    }

    @Test
    fun dispatchOrderIsPriorityThenRegistrationOrder() {
        host.discover("example.mod", setOf("events.player"), setOf("events.player"))
        host.activate("example.mod")
        val seen = mutableListOf<String>()
        host.subscribe("example.mod", "player.join", priority = 0) { seen += "first" }
        host.subscribe("example.mod", "player.join", priority = 5) { seen += "high" }
        host.subscribe("example.mod", "player.join", priority = 0) { seen += "second" }

        val delivered = host.publish(NexusRuntimeEvent("player.join", """{"player":"Alex"}""", sequence = 1))
        assertEquals(3, delivered)
        assertEquals(listOf("high", "first", "second"), seen)
    }

    @Test
    fun failingHandlerDisablesOnlyItsModAndStopsItsLaterHandlers() {
        host.discover("example.broken", setOf("events.player"), setOf("events.player"))
        host.discover("example.healthy", setOf("events.player"), setOf("events.player"))
        host.activate("example.broken")
        host.activate("example.healthy")
        var brokenLaterRan = false
        var healthyRan = false
        host.subscribe("example.broken", "player.join", priority = 10) { throw IllegalStateException("script failed") }
        host.subscribe("example.broken", "player.join") { brokenLaterRan = true }
        host.subscribe("example.healthy", "player.join") { healthyRan = true }

        assertEquals(1, host.publish(NexusRuntimeEvent("player.join")))
        assertFalse(brokenLaterRan)
        assertTrue(healthyRan)
        assertEquals(NexusModLifecycle.DISABLED, host.status("example.broken")?.lifecycle)
        assertEquals("script failed", host.status("example.broken")?.failureMessage)
        assertEquals(NexusModLifecycle.ACTIVE, host.status("example.healthy")?.lifecycle)
    }

    @Test
    fun inactiveModsCannotSubscribeAndEventPayloadsAreBounded() {
        host.discover("example.mod", emptySet(), emptySet())
        assertThrows(IllegalArgumentException::class.java) {
            host.subscribe("example.mod", "player.join") { }
        }
        assertThrows(IllegalArgumentException::class.java) {
            NexusRuntimeEvent("Player.Join")
        }
        assertThrows(IllegalArgumentException::class.java) {
            NexusRuntimeEvent("player.join", "x".repeat(64 * 1024 + 1))
        }
    }
}
