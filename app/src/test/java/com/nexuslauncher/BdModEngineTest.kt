package com.nexuslauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BdModEngineTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun installsModRegistersDataAndRunsSandboxScriptEvents() {
        val project = BdModProjectCompiler.createStarterProject(temporaryFolder.newFolder("workspace"))
        File(project, "data/items/crystal.json").apply {
            parentFile.mkdirs()
            writeText("""{"id":"example:crystal","displayName":"Crystal","stackSize":16}""")
        }
        val artifact = File(temporaryFolder.root, "build/example.bdmod")
        val report = BdModProjectCompiler.build(project, artifact)
        assertTrue(report.artifact.isFile)

        val logs = mutableListOf<Pair<String, String>>()
        val engine = BdModEngine(File(temporaryFolder.root, "private-mods")) { modId, message ->
            logs += modId to message
        }
        val installed = engine.install(artifact)

        assertEquals("example.my-first-mod", installed.descriptor.id)
        assertEquals(NexusModLifecycle.ACTIVE, installed.lifecycle)
        assertEquals("Crystal", installed.content.find(NexusResourceId.parse("example:crystal"))?.displayName)
        assertTrue(logs.any { it.second == "My First Nexus Mod loaded" })

        val delivered = engine.publishGameEvent("player.join", """{"name":"Alex"}""", 1)
        assertEquals(1, delivered)
        assertTrue(logs.any { it.second.contains("Alex") })
    }

    @Test
    fun refusesUnsupportedCapabilitiesBeforeRunningScript() {
        val project = BdModProjectCompiler.createStarterProject(temporaryFolder.newFolder("workspace"))
        val manifest = File(project, "nexus.json")
        manifest.writeText(
            """{
                "formatVersion": 1,
                "id": "example.unsupported",
                "name": "Unsupported",
                "version": "1.0.0",
                "entrypoint": "scripts/main.js",
                "capabilities": ["world.modify"]
            }"""
        )
        val artifact = File(temporaryFolder.root, "build/unsupported.bdmod")
        BdModProjectCompiler.build(project, artifact)
        val engine = BdModEngine(File(temporaryFolder.root, "private-mods"))

        val failure = runCatching { engine.install(artifact) }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertTrue(failure?.message?.contains("unsupported runtime capabilities") == true)
    }

    @Test
    fun rejectsJavaInteropAndScriptInstructionAbuse() {
        val project = BdModProjectCompiler.createStarterProject(temporaryFolder.newFolder("workspace"))
        File(project, "scripts/main.js").writeText("api.log(java.lang.System.getProperty('user.home'));")
        val artifact = File(temporaryFolder.root, "build/java-interop.bdmod")
        BdModProjectCompiler.build(project, artifact)
        val engine = BdModEngine(File(temporaryFolder.root, "private-mods"))

        val failure = runCatching { engine.install(artifact) }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertTrue(failure?.message?.contains("script initialization") == true)
    }
}
