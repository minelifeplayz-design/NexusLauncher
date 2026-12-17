package com.nexuslauncher.mods

import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets

/**
 * Reads JSON BDMod definitions into a validated, immutable catalog.
 *
 * This is the launcher-side data layer. It deliberately does not pretend to
 * register definitions inside Minecraft; the in-process runtime must consume
 * this catalog and bridge each registry to a real engine capability.
 */
object BdModDefinitionCatalog {
    private const val MAX_DEFINITION_BYTES = 2L * 1024L * 1024L
    private const val MAX_DEFINITIONS = 20_000
    private val identifier = Regex("[a-z0-9_.-]{1,64}:[a-z0-9_./-]{1,128}")

    data class Definition(
        val registry: String,
        val id: String,
        val schemaVersion: Int,
        val source: String,
        val json: JSONObject
    )

    data class Catalog(val definitions: Map<String, Map<String, Definition>>) {
        fun get(registry: String, id: String): Definition? = definitions[registry]?.get(id)
        fun count(): Int = definitions.values.sumOf { it.size }
        fun registries(): Set<String> = definitions.keys
    }

    @JvmStatic
    fun load(definitionsRoot: File): Catalog {
        require(definitionsRoot.isDirectory) { "BDMod definitions directory does not exist" }
        val root = definitionsRoot.canonicalFile
        val collected = LinkedHashMap<String, LinkedHashMap<String, Definition>>()
        var count = 0

        root.walkTopDown().filter { it.isFile && it.extension.equals("json", ignoreCase = true) }
            .sortedBy { it.relativeTo(root).invariantSeparatorsPath }
            .forEach { file ->
                count++
                require(count <= MAX_DEFINITIONS) { "BDMod contains too many JSON definitions" }
                val canonical = file.canonicalFile
                require(canonical.toPath().startsWith(root.toPath())) { "Definition path escapes package" }
                require(file.length() in 2L..MAX_DEFINITION_BYTES) { "Definition is empty or too large: $file" }

                val relative = file.relativeTo(root).invariantSeparatorsPath
                val registry = relative.substringBefore('/')
                require(registry.matches(Regex("[a-z][a-z0-9_-]{0,63}"))) {
                    "Invalid registry folder in $relative"
                }
                val json = JSONObject(file.readText(StandardCharsets.UTF_8))
                val id = json.optString("id").trim()
                require(identifier.matches(id)) { "Invalid or missing namespaced id in $relative" }
                val schemaVersion = json.optInt("schema_version", 1)
                require(schemaVersion in 1..MAX_SCHEMA_VERSION) {
                    "Unsupported schema_version in $relative"
                }

                val definition = Definition(registry, id, schemaVersion, relative, json)
                val registryItems = collected.getOrPut(registry) { LinkedHashMap() }
                require(!registryItems.containsKey(id)) {
                    "Duplicate BDMod definition '$id' in registry '$registry'"
                }
                registryItems[id] = definition
            }

        return Catalog(collected.mapValues { (_, items) -> items.toMap() })
    }

    private const val MAX_SCHEMA_VERSION = 32
}
