package com.nexuslauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BdModEngineRegistrationTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun loadsDimensionDefinitionsAndVersionedHookDeclarations() {
        val project = BdModProjectCompiler.createStarterProject(temporaryFolder.newFolder("workspace"))
        File(project, "hooks/dimension-enter.json").apply {
            parentFile.mkdirs()
            writeText("""{"id":"dimension-enter","pointId":"dimension.player.enter","priority":10,"requiredApiVersion":1}""")
        }
        File(project, "data/dimensions/crystal-realm.json").apply {
            parentFile.mkdirs()
            writeText("""{
                "schemaVersion": 1,
                "id": "example:crystal_realm",
                "name": "Crystal Realm",
                "advancement": {"tier": "transcendent", "features": ["custom_physics"]},
                "survival": {"level": "safe", "allowHostileSpawns": false, "maxHostileEntities": 0}
            }""")
        }
        val artifact = File(temporaryFolder.root, "build/registration.bdmod")
        BdModProjectCompiler.build(project, artifact)
        val engine = BdModEngine(File(temporaryFolder.root, "mods"))
        val installed = engine.install(artifact)

        assertEquals(1, installed.dimensions.size)
        assertEquals("example:crystal_realm", installed.dimensions.single().id.toString())
        assertEquals("dimension.player.enter", installed.mixins.single().pointId)
        assertEquals(10, installed.mixins.single().priority)
        assertTrue(installed.mixins.single().requiredApiVersion == NEXUS_MOD_API_VERSION)
    }
}
