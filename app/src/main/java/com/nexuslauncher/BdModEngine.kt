package com.nexuslauncher

import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.javascript.BaseFunction
import org.mozilla.javascript.ClassShutter
import org.mozilla.javascript.Context
import org.mozilla.javascript.ContextFactory
import org.mozilla.javascript.Function
import org.mozilla.javascript.Scriptable
import org.mozilla.javascript.ScriptableObject
import org.mozilla.javascript.Undefined
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * First-version BDMod engine: validates and stages a .bdmod, reads its manifest and
 * data-driven content, grants only runtime-supported permissions, and executes its
 * JavaScript entrypoint in an embedded Rhino context with Java class access disabled.
 *
 * This engine can run mod logic and dispatch events published by a game adapter. It
 * does not itself patch Minecraft/Bedrock internals or make unsupported game hooks work.
 */
class BdModEngine(
    private val privateModsDirectory: File,
    implementedCapabilities: Collection<NexusRuntimeCapabilitySpec> = defaultCapabilities(),
    private val logger: (String, String) -> Unit = { _, _ -> }
) {
    data class InstalledMod(
        val descriptor: BdModPackage.Descriptor,
        val directory: File,
        val content: NexusContentRegistry,
        val dimensions: List<NexusDimensionDefinition>,
        val mixins: List<NexusMixinDeclaration>,
        val lifecycle: NexusModLifecycle,
        val loadedScripts: List<String>,
        val warnings: List<String> = emptyList()
    )

    private val host = NexusModRuntimeHost(implementedCapabilities)
    private val loaded = linkedMapOf<String, InstalledMod>()
    private val lock = Any()

    init {
        check(privateModsDirectory.isDirectory || privateModsDirectory.mkdirs()) {
            "Could not create private mod directory."
        }
        require(privateModsDirectory.canonicalFile.isDirectory) { "Mod directory must be a directory." }
        restoreInstalledMods()
    }

    /** Reconstructs registrations and script subscriptions from private installed folders on app startup. */
    private fun restoreInstalledMods() {
        privateModsDirectory.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }?.forEach { idDirectory ->
            idDirectory.listFiles()?.filter { it.isDirectory }?.forEach { versionDirectory ->
                try {
                    val manifestFile = File(versionDirectory, BdModPackage.INDEX_FILE)
                    require(manifestFile.isFile) { "Missing manifest in installed mod." }
                    val manifest = JSONObject(manifestFile.readText(Charsets.UTF_8))
                    val id = manifest.getString("id")
                    val version = manifest.getString("version")
                    require(id == idDirectory.name && version == versionDirectory.name) {
                        "Installed directory does not match its manifest identity."
                    }
                    val dimensionIds = File(versionDirectory, "data/dimensions").takeIf { it.isDirectory }
                        ?.walkTopDown()?.filter { it.isFile && it.extension.equals("json", true) }
                        ?.map { NexusDimensionDefinition.fromNexusJson(it.readText(Charsets.UTF_8)).id.toString() }
                        ?.toList().orEmpty()
                    val capabilitiesJson = manifest.optJSONArray("capabilities") ?: JSONArray()
                    val descriptor = BdModPackage.Descriptor(
                        id = id,
                        name = manifest.getString("name"),
                        version = version,
                        description = manifest.optString("description", ""),
                        entrypoint = manifest.optString("entrypoint", "").trim().ifEmpty { null },
                        capabilities = (0 until capabilitiesJson.length()).map { capabilitiesJson.getString(it) },
                        fileCount = versionDirectory.walkTopDown().count { it.isFile },
                        dimensionIds = dimensionIds
                    )
                    loadInstalled(descriptor, versionDirectory)
                } catch (failure: Exception) {
                    logger(idDirectory.name, "Could not restore installed mod: " + (failure.message ?: failure::class.java.simpleName))
                }
            }
        }
    }

    /** Install atomically into a fresh private directory after full package validation. */
    @Throws(IOException::class)
    fun install(packageFile: File): InstalledMod = synchronized(lock) {
        val descriptor = BdModPackage.inspect(packageFile)
        require(!loaded.containsKey(descriptor.id)) { "Mod '${descriptor.id}' is already loaded; unload it before replacing." }
        val finalDirectory = File(File(privateModsDirectory, descriptor.id), descriptor.version).canonicalFile
        val idRoot = File(privateModsDirectory, descriptor.id).canonicalFile
        require(idRoot.path.startsWith(privateModsDirectory.canonicalFile.path + File.separator)) {
            "Unsafe mod installation path."
        }
        require(!finalDirectory.exists()) { "This mod version is already installed." }
        check(idRoot.isDirectory || idRoot.mkdirs()) { "Could not create mod install directory." }
        val staging = File(privateModsDirectory, ".staging-${UUID.randomUUID()}").canonicalFile
        check(staging.mkdirs()) { "Could not create staging directory." }
        try {
            val extracted = BdModPackage.extractValidated(packageFile, staging)
            require(extracted.id == descriptor.id && extracted.version == descriptor.version) {
                "Package identity changed during installation."
            }
            val manifest = JSONObject(File(staging, BdModPackage.INDEX_FILE).readText(Charsets.UTF_8))
            validateStructure(staging, manifest)
            check(staging.renameTo(finalDirectory)) { "Could not finalize mod installation." }
        } catch (failure: Throwable) {
            staging.deleteRecursively()
            throw failure
        }
        try {
            loadInstalled(descriptor, finalDirectory)
        } catch (failure: Exception) {
            finalDirectory.deleteRecursively()
            throw failure
        }
    }

    /** Load a previously validated install folder; script and content registrations are per-mod. */
    fun loadInstalled(descriptor: BdModPackage.Descriptor, directory: File): InstalledMod = synchronized(lock) {
        require(!loaded.containsKey(descriptor.id)) { "Mod '${descriptor.id}' is already loaded." }
        val root = directory.canonicalFile
        require(root.isDirectory && File(root, BdModPackage.INDEX_FILE).isFile) { "Installed mod folder is incomplete." }
        val manifest = JSONObject(File(root, BdModPackage.INDEX_FILE).readText(Charsets.UTF_8))
        validateStructure(root, manifest)
        val content = parseContent(root)
        val dimensions = parseDimensions(root)
        val mixins = parseMixins(root, descriptor.id)
        val requested = descriptor.capabilities.toSet()
        val implemented = host.implementedCapabilities().map { it.id }.toSet()
        val unsupported = requested - implemented
        require(unsupported.isEmpty()) {
            "Mod requests unsupported runtime capabilities: ${unsupported.sorted().joinToString()}."
        }
        // Capabilities are not auto-granted simply because a package requests them.
        // First-version policy grants only low-risk API capabilities that the host implements.
        val grants = requested.filter { it in setOf("events.listen", "content.register", "log") }.toSet()
        require(grants.containsAll(requested)) {
            "This engine version does not auto-grant one or more requested capabilities. Review and grant them explicitly in a future permissions UI."
        }
        host.discover(descriptor.id, requested, grants)
        host.activate(descriptor.id)
        val loadedScripts = mutableListOf<String>()
        try {
            val entrypoint = descriptor.entrypoint
            if (entrypoint != null) {
                val entryFile = safeChild(root, entrypoint)
                require(entryFile.isFile) { "Mod entrypoint is missing: $entrypoint." }
                BdModScriptRuntime.execute(descriptor.id, entrypoint, entryFile.readText(Charsets.UTF_8), host, logger)
                loadedScripts += entrypoint
            }
        } catch (failure: Throwable) {
            runCatching { host.disable(descriptor.id, failure.message ?: "Entrypoint failed") }
            throw IllegalArgumentException("Mod '${descriptor.id}' failed during script initialization: ${failure.message}", failure)
        }
        val result = InstalledMod(descriptor, root, content, dimensions, mixins, host.status(descriptor.id)?.lifecycle ?: NexusModLifecycle.FAILED, loadedScripts)
        loaded[descriptor.id] = result
        result
    }

    fun publishGameEvent(name: String, payloadJson: String = "{}", sequence: Long = 0L): Int =
        host.publish(NexusRuntimeEvent(name, payloadJson, sequence))

    fun statuses(): List<NexusModRuntimeStatus> = host.statuses()

    fun installedMods(): List<InstalledMod> = synchronized(lock) { loaded.values.toList() }

    fun uninstall(modId: String): Boolean = synchronized(lock) {
        val mod = loaded.remove(modId) ?: return@synchronized false
        runCatching { host.disable(modId, "Uninstalled") }
        val removed = mod.directory.deleteRecursively()
        val parent = mod.directory.parentFile
        if (parent != null && parent.isDirectory && parent.list().isNullOrEmpty()) parent.delete()
        removed
    }

    private fun validateStructure(root: File, manifest: JSONObject) {
        require(manifest.optInt("formatVersion", -1) == BdModPackage.FORMAT_VERSION) { "Unsupported BDMod format." }
        val entrypoint = manifest.optString("entrypoint", "").trim()
        if (entrypoint.isNotEmpty()) {
            val file = safeChild(root, entrypoint)
            require(file.isFile && file.length() <= MAX_SCRIPT_BYTES) { "Entrypoint missing or exceeds 512 KB." }
            require(file.extension.lowercase() in setOf("js", "mjs", "cjs")) { "Only JavaScript entrypoints are supported by this engine version." }
        }
        val dataRoot = File(root, "data")
        if (dataRoot.exists()) {
            require(dataRoot.isDirectory) { "data must be a directory." }
            dataRoot.walkTopDown().filter { it.isFile && it.extension.equals("json", true) }.forEach { dataFile ->
                require(dataFile.length() <= MAX_DATA_JSON_BYTES) { "Data JSON exceeds 256 KB: ${dataFile.name}." }
                val relativePath = dataFile.absoluteFile.path
                    .removePrefix(root.absoluteFile.path + File.separator)
                    .replace(File.separatorChar, '/')
                runCatching { JSONObject(dataFile.readText(Charsets.UTF_8)) }.getOrElse { failure ->
                    throw IllegalArgumentException("Invalid data JSON: $relativePath.", failure)
                }
            }
        }
    }

    private fun parseMixins(root: File, modId: String): List<NexusMixinDeclaration> {
        val directory = File(root, "hooks")
        if (!directory.exists()) return emptyList()
        require(directory.isDirectory) { "hooks must be a directory." }
        val registry = NexusStandardMixinPoints.createRegistry()
        val declarations = directory.walkTopDown()
            .filter { it.isFile && it.extension.equals("json", true) }
            .map { file ->
                require(file.length() <= 64 * 1024) { "Hook declaration exceeds 64 KB." }
                val json = JSONObject(file.readText(Charsets.UTF_8))
                NexusMixinDeclaration(
                    id = json.getString("id"),
                    modId = modId,
                    pointId = json.getString("pointId"),
                    priority = json.optInt("priority", 0),
                    requiredApiVersion = json.optInt("requiredApiVersion", NEXUS_MOD_API_VERSION)
                )
            }.toList()
        declarations.forEach(registry::register)
        return registry.all()
    }

    private fun parseDimensions(root: File): List<NexusDimensionDefinition> {
        val directory = File(root, "data/dimensions")
        if (!directory.exists()) return emptyList()
        require(directory.isDirectory) { "data/dimensions must be a directory." }
        val definitions = directory.walkTopDown()
            .filter { it.isFile && it.extension.equals("json", true) }
            .map { NexusDimensionDefinition.fromNexusJson(it.readText(Charsets.UTF_8)) }
            .toList()
        require(definitions.size <= BdModPackage.MAX_DIMENSIONS) { "A mod may declare at most 64 dimensions." }
        require(definitions.map { it.id }.distinct().size == definitions.size) { "Duplicate dimension IDs in mod." }
        return definitions
    }

    private fun parseContent(root: File): NexusContentRegistry {
        val registry = NexusContentRegistry()
        val folders = mapOf(
            "items" to NexusContentKind.ITEM, "blocks" to NexusContentKind.BLOCK,
            "entities" to NexusContentKind.ENTITY, "recipes" to NexusContentKind.RECIPE,
            "effects" to NexusContentKind.EFFECT, "biomes" to NexusContentKind.BIOME,
            "dimensions" to NexusContentKind.DIMENSION, "components" to NexusContentKind.COMPONENT
        )
        folders.forEach { (folder, kind) ->
            val directory = File(root, "data/$folder")
            if (!directory.exists()) return@forEach
            require(directory.isDirectory) { "data/$folder must be a directory." }
            directory.walkTopDown().filter { it.isFile && it.extension.equals("json", true) }.forEach { file ->
                val json = JSONObject(file.readText(Charsets.UTF_8))
                val rawId = json.optString("id", json.optString("identifier", "")).trim()
                require(rawId.isNotEmpty()) { "Content file ${file.relativeTo(root).invariantSeparatorsPath} must declare id." }
                val id = NexusResourceId.parse(rawId)
                val name = json.optString("displayName", json.optString("name", id.path))
                registry.register(NexusContentDefinition(id, kind, name, json.toString()))
            }
        }
        return registry
    }

    private fun safeChild(root: File, relativePath: String): File {
        require(relativePath.isNotBlank() && !relativePath.startsWith("/") && !relativePath.contains('\\')) {
            "Unsafe package path."
        }
        val parts = relativePath.split('/')
        require(parts.none { it.isBlank() || it == "." || it == ".." }) { "Unsafe package path." }
        val file = File(root, relativePath).canonicalFile
        require(file.path.startsWith(root.canonicalPath + File.separator)) { "Package path escapes mod root." }
        return file
    }

    companion object {
        const val MAX_SCRIPT_BYTES = 512 * 1024L
        const val MAX_DATA_JSON_BYTES = 256 * 1024L

        fun defaultCapabilities() = listOf(
            NexusRuntimeCapabilitySpec("events.listen", "Subscribe to Nexus-published game events."),
            NexusRuntimeCapabilitySpec("content.register", "Register validated data-driven content metadata."),
            NexusRuntimeCapabilitySpec("log", "Write bounded diagnostic log messages.")
        )
    }
}

/** Embedded JavaScript runtime with Java interop disabled and bounded instruction execution. */
private object BdModScriptRuntime {
    private const val MAX_INSTRUCTIONS = 1_000_000L

    private class SafeContextFactory : ContextFactory() {
        private val counts = ThreadLocal.withInitial { 0L }

        override fun makeContext(): Context = super.makeContext().apply {
            optimizationLevel = -1
            instructionObserverThreshold = 10_000
            setClassShutter(ClassShutter { false })
        }

        override fun observeInstructionCount(cx: Context, instructionCount: Int) {
            val total = counts.get() + instructionCount
            counts.set(total)
            if (total > MAX_INSTRUCTIONS) throw IllegalStateException("Mod script exceeded its instruction budget.")
        }

        fun resetBudget() { counts.set(0L) }
    }

    private val factory = SafeContextFactory()

    fun execute(
        modId: String,
        filename: String,
        source: String,
        host: NexusModRuntimeHost,
        logger: (String, String) -> Unit
    ) {
        require(source.toByteArray(Charsets.UTF_8).size <= BdModEngine.MAX_SCRIPT_BYTES) { "Script exceeds 512 KB." }
        factory.resetBudget()
        factory.call { cx ->
            val scope = cx.initSafeStandardObjects()
            val api = cx.newObject(scope)
            ScriptableObject.putProperty(scope, "api", api)

            ScriptableObject.putProperty(api, "log", object : BaseFunction() {
                override fun call(cx: Context, scope: Scriptable, thisObj: Scriptable, args: Array<out Any>): Any {
                    val message = args.firstOrNull()?.toString()?.take(512) ?: ""
                    logger(modId, message)
                    return Undefined.instance
                }
            })
            ScriptableObject.putProperty(api, "on", object : BaseFunction() {
                override fun call(cx: Context, scope: Scriptable, thisObj: Scriptable, args: Array<out Any>): Any {
                    require(args.size >= 2 && args[1] is Function) { "api.on(event, handler) expects a function." }
                    val eventName = args[0].toString()
                    val callback = args[1] as Function
                    host.subscribe(modId, eventName) { event ->
                        factory.resetBudget()
                        factory.call { eventCx ->
                            callback.call(eventCx, scope, scope, arrayOf(event.payloadJson))
                            Unit
                        }
                    }
                    return Undefined.instance
                }
            })

            try {
                cx.evaluateString(scope, source, filename, 1, null)
            } catch (failure: Exception) {
                throw IllegalArgumentException("JavaScript entrypoint error: ${failure.message}", failure)
            }
            Unit
        }
    }
}
