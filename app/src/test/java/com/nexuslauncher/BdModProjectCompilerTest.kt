package com.nexuslauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipFile

class BdModProjectCompilerTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun starterProjectBuildsAndPassesPackageInspection() {
        val workspace = temporaryFolder.newFolder("workspace")
        val project = BdModProjectCompiler.createStarterProject(workspace)
        val output = File(temporaryFolder.root, "build/example.bdmod")

        val summary = BdModProjectCompiler.inspectProject(project)
        assertEquals("example.my-first-mod", summary.id)
        assertTrue(summary.fileCount >= 3)

        val report = BdModProjectCompiler.build(project, output)
        assertTrue(report.artifact.isFile)
        assertTrue(report.sha256.matches(Regex("[a-f0-9]{64}")))
        assertEquals("example.my-first-mod", BdModPackage.inspect(output).id)

        ZipFile(output).use { zip ->
            assertTrue(zip.getEntry("nexus.json") != null)
            assertTrue(zip.getEntry("scripts/main.js") != null)
            assertTrue(zip.getEntry("rendering/shaders/portal.frag") != null)
            assertTrue(zip.getEntry("META-INF/nexus-build.json") != null)
        }
    }

    @Test
    fun compiledLanguagesAreNotReportedAsCompiledWithoutToolchains() {
        val workspace = temporaryFolder.newFolder("workspace")
        val project = BdModProjectCompiler.createStarterProject(workspace)
        File(project, "native/example.cpp").apply {
            parentFile.mkdirs()
            writeText("int nexus_mod_entry() { return 0; }")
        }
        File(project, "managed/Example.cs").apply {
            parentFile.mkdirs()
            writeText("public class ExampleMod { }")
        }

        val summary = BdModProjectCompiler.inspectProject(project)
        assertTrue(summary.languages.any {
            it.language == BdModProjectCompiler.Language.CPP &&
                it.disposition == BdModProjectCompiler.BuildDisposition.TOOLCHAIN_MISSING
        })
        assertTrue(summary.languages.any {
            it.language == BdModProjectCompiler.Language.CSHARP &&
                it.disposition == BdModProjectCompiler.BuildDisposition.TOOLCHAIN_MISSING
        })

        val report = BdModProjectCompiler.build(project, File(temporaryFolder.root, "build/source-only.bdmod"))
        assertTrue(report.warnings.any { it.contains("C / C++") })
        assertTrue(report.warnings.any { it.contains("C#") })
        assertFalse(report.languages.any {
            it.language == BdModProjectCompiler.Language.CPP &&
                it.disposition == BdModProjectCompiler.BuildDisposition.COMPILER_ADAPTER_USED
        })
    }

    @Test
    fun sourceProjectCanBeExportedForExternalMobileEditing() {
        val workspace = temporaryFolder.newFolder("workspace")
        val project = BdModProjectCompiler.createStarterProject(workspace)
        val archive = File(temporaryFolder.root, "exports/starter-source.zip")

        BdModProjectCompiler.exportSourceProject(project, archive)

        assertTrue(archive.isFile)
        ZipFile(archive).use { zip ->
            assertTrue(zip.getEntry("nexus.json") != null)
            assertTrue(zip.getEntry("scripts/main.js") != null)
            assertTrue(zip.getEntry(".bdmodignore") != null)
        }
    }

    @Test
    fun malformedDataJsonFailsProjectValidation() {
        val workspace = temporaryFolder.newFolder("workspace")
        val project = BdModProjectCompiler.createStarterProject(workspace)
        File(project, "data/items/crystal.json").apply {
            parentFile.mkdirs()
            writeText("""{"id": "example:crystal", "properties": }""")
        }

        val failure = runCatching { BdModProjectCompiler.inspectProject(project) }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertTrue(failure?.message?.contains("Invalid JSON") == true)
    }

    @Test
    fun nativeExecutablePayloadsAreRejectedFromOrdinaryProjects() {
        val workspace = temporaryFolder.newFolder("workspace")
        val project = BdModProjectCompiler.createStarterProject(workspace)
        File(project, "native/libexample.so").apply {
            parentFile.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3))
        }

        val failure = runCatching {
            BdModProjectCompiler.build(project, File(temporaryFolder.root, "build/unsafe.bdmod"))
        }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertTrue(failure?.message?.contains("native/<abi>") == true)
    }

    @Test
    fun explicitlyDeclaredAbiNativeModuleCanBePackaged() {
        val workspace = temporaryFolder.newFolder("workspace")
        val project = BdModProjectCompiler.createStarterProject(workspace)
        File(project, "nexus.json").writeText(
            """{
                "formatVersion": 1,
                "id": "example.native-mod",
                "name": "Native Mod",
                "version": "1.0.0",
                "capabilities": ["native.code"],
                "native": {
                    "entries": {
                        "arm64-v8a": "native/arm64-v8a/libnative_mod.so"
                    },
                    "minecraftVersions": ["1.21.*"]
                }
            }"""
        )
        File(project, "native/arm64-v8a/libnative_mod.so").apply {
            parentFile.mkdirs()
            writeBytes(byteArrayOf(0x7f, 0x45, 0x4c, 0x46, 0x01, 0x02))
        }

        val summary = BdModProjectCompiler.inspectProject(project)
        assertTrue(summary.fileCount >= 6)
        val output = File(temporaryFolder.root, "build/native-mod.bdmod")
        val report = BdModProjectCompiler.build(project, output)
        assertTrue(report.artifact.isFile)
        assertEquals("example.native-mod", BdModPackage.inspect(output).id)
        ZipFile(output).use { zip ->
            assertTrue(zip.getEntry("native/arm64-v8a/libnative_mod.so") != null)
        }
    }

    @Test
    fun nativeBinaryRequiresExplicitCapabilityAndAbiDeclaration() {
        val workspace = temporaryFolder.newFolder("workspace")
        val project = BdModProjectCompiler.createStarterProject(workspace)
        File(project, "nexus.json").writeText(
            """{
                "formatVersion": 1,
                "id": "example.unsafe-native",
                "name": "Unsafe Native",
                "version": "1.0.0"
            }"""
        )
        File(project, "native/arm64-v8a/libunsafe.so").apply {
            parentFile.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3))
        }

        val failure = runCatching { BdModProjectCompiler.build(project, File(temporaryFolder.root, "build/unsafe.bdmod")) }
            .exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertTrue(failure?.message?.contains("native/<abi>") == true)
    }

    @Test
    fun starterDeclaresPortalShaderAsOptInModLocalEffect() {
        val project = BdModProjectCompiler.createStarterProject(temporaryFolder.newFolder("workspace"))
        val effect = File(project, "rendering/effects/portal-ripple.json")
        assertTrue(effect.isFile)
        assertTrue(effect.readText().contains(""" "scope": "mod_local" """.trim()))
        assertTrue(effect.readText().contains(""" "target": "portal_surface" """.trim()))
        assertTrue(effect.readText().contains(""" "enabledByDefault": false """.trim()))
        assertTrue(BdModProjectCompiler.inspectProject(project).fileCount >= 5)
    }

    @Test
    fun renderingEffectCannotReferenceMissingShaderOrEnableGlobalPack() {
        val project = BdModProjectCompiler.createStarterProject(temporaryFolder.newFolder("workspace"))
        val effect = File(project, "rendering/effects/portal-ripple.json")
        effect.writeText(
            """{
                "formatVersion": 1,
                "id": "example.portal-ripple",
                "target": "portal_surface",
                "scope": "mod_local",
                "shader": "rendering/shaders/missing.frag",
                "enabledByDefault": false
            }"""
        )
        val failure = runCatching { BdModProjectCompiler.inspectProject(project) }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertTrue(failure?.message?.contains("does not exist") == true)

        effect.writeText(
            """{
                "formatVersion": 1,
                "id": "example.portal-ripple",
                "target": "portal_surface",
                "scope": "mod_local",
                "shader": "rendering/shaders/portal.frag",
                "enabledByDefault": false,
                "globalShaderPack": true
            }"""
        )
        val globalFailure = runCatching { BdModProjectCompiler.inspectProject(project) }.exceptionOrNull()
        assertTrue(globalFailure is IllegalArgumentException)
        assertTrue(globalFailure?.message?.contains("global shader pack") == true)
    }

    @Test
    fun projectManifestMustPointToAnExistingEntrypoint() {
        val workspace = temporaryFolder.newFolder("workspace")
        val project = BdModProjectCompiler.createStarterProject(workspace)
        File(project, "nexus.json").writeText(
            """{
                "formatVersion": 1,
                "id": "example.invalid",
                "name": "Invalid",
                "version": "1.0.0",
                "entrypoint": "scripts/missing.js"
            }"""
        )

        val failure = runCatching { BdModProjectCompiler.inspectProject(project) }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertTrue(failure?.message?.contains("entrypoint") == true)
    }
}
