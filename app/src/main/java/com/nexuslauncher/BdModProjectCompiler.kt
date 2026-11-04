package com.nexuslauncher

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Mobile-first project compiler. The built-in backend validates source projects and
 * creates the distributable .bdmod archive. Executable compilation is delegated to
 * explicitly installed language toolchains; source is never misreported as bytecode.
 */
object BdModProjectCompiler {
    const val PROJECT_INDEX = BdModPackage.INDEX_FILE
    const val MAX_PROJECT_FILES = 4096
    const val MAX_PROJECT_BYTES = BdModPackage.MAX_EXPANDED_BYTES
    const val COMPILER_VERSION = "0.1.0"

    private val ignoredDirectories = setOf(".git", ".idea", ".gradle", ".nexus-cache", "build", "dist", "node_modules")
    private val forbiddenExtensions = setOf("apk", "dex", "so", "dll", "dylib", "exe")

    enum class Language(val displayName: String, val extensions: Set<String>, val needsCompiler: Boolean) {
        JAVASCRIPT("JavaScript", setOf("js", "mjs", "cjs"), false),
        TYPESCRIPT("TypeScript", setOf("ts", "tsx"), true),
        JAVA("Java", setOf("java"), true),
        KOTLIN("Kotlin", setOf("kt", "kts"), true),
        CPP("C / C++", setOf("c", "cc", "cpp", "cxx", "h", "hh", "hpp", "hxx"), true),
        CSHARP("C#", setOf("cs"), true),
        GLSL("GLSL / shader source", setOf("glsl", "vert", "frag", "geom", "tesc", "tese", "comp"), false),
        RUST("Rust", setOf("rs"), true),
        DATA("Data / configuration", setOf("json", "json5", "yaml", "yml", "toml", "xml"), false),
        OTHER("Other assets / source", emptySet(), false);

        companion object {
            fun fromFile(file: File): Language {
                val ext = file.extension.lowercase(Locale.ROOT)
                return entries.firstOrNull { ext in it.extensions } ?: OTHER
            }
        }
    }

    enum class BuildDisposition { INCLUDED_AS_SOURCE, COMPILER_ADAPTER_USED, TOOLCHAIN_MISSING }
    data class LanguageSummary(val language: Language, val fileCount: Int, val disposition: BuildDisposition)
    data class ToolchainOutput(val packagePath: String, val file: File)

    data class ProjectSummary(
        val id: String, val name: String, val version: String, val description: String,
        val fileCount: Int, val totalBytes: Long, val languages: List<LanguageSummary>
    )

    data class BuildReport(
        val packageId: String, val packageName: String, val packageVersion: String,
        val artifact: File, val fileCount: Int, val expandedBytes: Long,
        val sha256: String, val languages: List<LanguageSummary>, val warnings: List<String>
    )

    /** Extension point for optional compiler packs. Outputs must stay inside outputDirectory. */
    interface LanguageToolchain {
        val id: String
        val language: Language
        fun isAvailable(context: Context? = null): Boolean
        fun compile(projectRoot: File, sources: List<File>, outputDirectory: File): List<ToolchainOutput>
    }

    private val toolchains = java.util.concurrent.CopyOnWriteArrayList<LanguageToolchain>()

    fun registerToolchain(toolchain: LanguageToolchain) {
        require(toolchain.id.matches(Regex("[a-z][a-z0-9._-]{1,63}"))) { "Invalid toolchain ID." }
        require(toolchains.none { it.id == toolchain.id }) { "Toolchain already registered: " + toolchain.id }
        toolchains += toolchain
    }

    fun availableToolchains(context: Context? = null): List<String> =
        toolchains.filter { runCatching { it.isAvailable(context) }.getOrDefault(false) }.map { it.id }

    fun createStarterProject(parent: File, folderName: String = "my-first-mod"): File {
        val safeFolder = folderName.replace(Regex("[^A-Za-z0-9._-]"), "-").trim('-').ifBlank { "my-first-mod" }
        val project = File(parent, safeFolder).canonicalFile
        require(project.path.startsWith(parent.canonicalFile.path + File.separator)) { "Unsafe project destination." }
        require(!project.exists() || project.deleteRecursively()) { "Could not replace starter project." }
        check(project.mkdirs()) { "Could not create project folder." }

        val manifest = JSONObject()
            .put("formatVersion", BdModPackage.FORMAT_VERSION)
            .put("id", "example.my-first-mod")
            .put("name", "My First Nexus Mod")
            .put("version", "1.0.0")
            .put("description", "A starter project created on an Android device.")
            .put("entrypoint", "scripts/main.js")
            .put("capabilities", JSONArray().put("content.register").put("events.listen"))

        writeText(File(project, PROJECT_INDEX), manifest.toString(2) + "\n")
        writeText(
            File(project, "scripts/main.js"),
            """// Nexus BDMod starter script.
// Runs inside the Nexus sandbox. Events are published by a compatible game adapter.

api.log("My First Nexus Mod loaded");
api.on("player.join", function (event) {
    api.log("Player joined: " + event.name);
});
"""
        )
        writeText(File(project, "data/README.md"), "# Data definitions\n\nPlace data-driven content definitions here.\n")
        writeText(
            File(project, "rendering/shaders/portal.frag"),
            """// Shader source only. A compatible Nexus renderer/compiler is required.
// This does not enable a global shader pack.
void main() {
    // Add a backend-compatible fragment effect here.
}
"""
        )
        writeText(
            File(project, "rendering/effects/portal-ripple.json"),
            """{
  "formatVersion": 1,
  "id": "example.portal-ripple",
  "target": "portal_surface",
  "scope": "mod_local",
  "shader": "rendering/shaders/portal.frag",
  "enabledByDefault": false,
  "uniforms": {
    "uTime": { "type": "float", "default": 0.0 }
  }
}
"""
        )
        writeText(
            File(project, ".bdmodignore"),
            "# One relative path or directory prefix per line\n.git/\n.idea/\n.gradle/\nbuild/\ndist/\n.nexus-cache/\n"
        )
        return project
    }

    /** Copies a selected Android SAF folder into the app's private project workspace. */
    @Throws(IOException::class)
    fun importProjectTree(context: Context, treeUri: Uri, destination: File): File {
        val rootDocument = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IllegalArgumentException("Android could not open that project folder.")
        require(rootDocument.isDirectory) { "Choose a project folder, not a single file." }

        val targetRoot = destination.canonicalFile
        require(!targetRoot.exists() || targetRoot.deleteRecursively()) { "Could not prepare import folder." }
        check(targetRoot.mkdirs()) { "Could not create private project workspace." }
        var copiedFiles = 0
        var copiedBytes = 0L

        fun copyDirectory(document: DocumentFile, targetDirectory: File, depth: Int) {
            require(depth <= 32) { "Project folder nesting is too deep." }
            for (child in document.listFiles()) {
                val name = safeSegment(child.name ?: throw IllegalArgumentException("A project entry has no name."))
                if (name in ignoredDirectories) continue
                val target = File(targetDirectory, name).canonicalFile
                require(target.path.startsWith(targetRoot.path + File.separator)) { "Unsafe project path." }
                if (child.isDirectory) {
                    check(target.isDirectory || target.mkdirs()) { "Could not create project directory." }
                    copyDirectory(child, target, depth + 1)
                } else if (child.isFile) {
                    copiedFiles++
                    require(copiedFiles <= MAX_PROJECT_FILES) { "Project contains too many files." }
                    target.parentFile?.let { check(it.isDirectory || it.mkdirs()) }
                    val input = context.contentResolver.openInputStream(child.uri)
                        ?: throw IOException("Could not read project file: " + name)
                    input.use { source ->
                        target.outputStream().buffered().use { output ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            while (true) {
                                val count = source.read(buffer)
                                if (count < 0) break
                                copiedBytes += count
                                require(copiedBytes <= MAX_PROJECT_BYTES) { "Project exceeds 256 MB." }
                                output.write(buffer, 0, count)
                            }
                        }
                    }
                }
            }
        }

        copyDirectory(rootDocument, targetRoot, 0)
        require(File(targetRoot, PROJECT_INDEX).isFile) {
            "This folder is not a Nexus project: nexus.json is missing at its root."
        }
        validateManifest(File(targetRoot, PROJECT_INDEX))
        return targetRoot
    }

    /**
     * Imports a project ZIP into Nexus-private storage. Rejects path traversal,
     * excessive nesting, oversized archives and archive entries outside the target root.
     */
    fun importProjectZip(context: Context, zipUri: Uri, destination: File): File {
        val targetRoot = destination.canonicalFile
        require(!targetRoot.exists() || targetRoot.deleteRecursively()) { "Could not prepare import folder." }
        check(targetRoot.mkdirs()) { "Could not create private project workspace." }
        var copiedFiles = 0
        var copiedBytes = 0L
        val input = context.contentResolver.openInputStream(zipUri)
            ?: throw IOException("Could not read the selected project ZIP.")
        input.use { raw ->
            java.util.zip.ZipInputStream(raw.buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val rawName = entry.name.replace('\\', '/')
                    require(rawName.isNotBlank() && !rawName.startsWith("/") &&
                        !Regex("^[A-Za-z]:").containsMatchIn(rawName)) { "ZIP contains an absolute path." }
                    val segments = rawName.split('/').filter { it.isNotBlank() }
                    require(segments.isNotEmpty() && segments.none { it == "." || it == ".." }) {
                        "ZIP contains an unsafe path: " + rawName
                    }
                    require(segments.size <= 33) { "Project folder nesting is too deep." }
                    if (segments.any { it in ignoredDirectories }) {
                        zip.closeEntry()
                        continue
                    }
                    val safeParts = segments.map { safeSegment(it) }
                    val output = File(targetRoot, safeParts.joinToString(File.separator)).canonicalFile
                    require(output.path.startsWith(targetRoot.path + File.separator)) { "ZIP entry escapes the project folder." }
                    if (entry.isDirectory || rawName.endsWith("/")) {
                        check(output.isDirectory || output.mkdirs()) { "Could not create project directory." }
                    } else {
                        copiedFiles++
                        require(copiedFiles <= MAX_PROJECT_FILES) { "Project contains too many files." }
                        output.parentFile?.let { check(it.isDirectory || it.mkdirs()) { "Could not create project directory." } }
                        output.outputStream().buffered().use { destinationStream ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            while (true) {
                                val count = zip.read(buffer)
                                if (count < 0) break
                                copiedBytes += count
                                require(copiedBytes <= MAX_PROJECT_BYTES) { "Project exceeds 256 MB expanded size." }
                                destinationStream.write(buffer, 0, count)
                            }
                        }
                    }
                    zip.closeEntry()
                }
            }
        }

        var projectRoot = targetRoot
        if (!File(projectRoot, PROJECT_INDEX).isFile) {
            val children = projectRoot.listFiles().orEmpty().filter { it.isDirectory }
            val wrappedRoot = children.singleOrNull { File(it, PROJECT_INDEX).isFile }
            if (wrappedRoot != null) projectRoot = wrappedRoot
        }
        require(File(projectRoot, PROJECT_INDEX).isFile) {
            "This ZIP is not a Nexus BDMod project: nexus.json was not found at the project root."
        }
        validateManifest(File(projectRoot, PROJECT_INDEX))
        return projectRoot
    }

    fun inspectProject(projectRoot: File): ProjectSummary {
        val root = projectRoot.canonicalFile
        require(root.isDirectory) { "Choose a project folder." }
        val manifest = validateManifest(File(root, PROJECT_INDEX))
        val nativePaths = validateNativeModuleManifest(root, manifest)
        val files = collectProjectFiles(root, nativePaths)
        validateDataJsonFiles(root, files)
        validateRenderingEffects(root, files)
        val totalBytes = files.sumOf { it.length() }
        require(totalBytes <= MAX_PROJECT_BYTES) { "Project exceeds 256 MB." }
        val languages = files.groupBy { Language.fromFile(it) }.map { (language, languageFiles) ->
            LanguageSummary(language, languageFiles.size, dispositionFor(language, null))
        }.sortedBy { it.language.displayName }
        return ProjectSummary(
            manifest.getString("id"), manifest.getString("name"), manifest.getString("version"),
            manifest.optString("description", ""), files.size, totalBytes, languages
        )
    }

    /**
     * Builds and validates one .bdmod archive. Languages without an installed compiler
     * adapter remain as source and are explicitly reported as not compiled.
     */
    @Throws(IOException::class)
    fun build(projectRoot: File, outputFile: File, context: Context? = null): BuildReport {
        val root = projectRoot.canonicalFile
        require(root.isDirectory) { "Choose a project folder." }
        val manifest = validateManifest(File(root, PROJECT_INDEX))
        val nativePaths = validateNativeModuleManifest(root, manifest)
        val sourceFiles = collectProjectFiles(root, nativePaths)
        validateDataJsonFiles(root, sourceFiles)
        validateRenderingEffects(root, sourceFiles)
        require(sourceFiles.isNotEmpty()) { "Project contains no files." }

        val generatedRoot = File(root, ".nexus-cache/compiler-output").canonicalFile
        require(generatedRoot.path.startsWith(root.path + File.separator))
        if (generatedRoot.exists()) check(generatedRoot.deleteRecursively())
        check(generatedRoot.mkdirs()) { "Could not create compiler workspace." }

        val outputs = mutableListOf<ToolchainOutput>()
        val warnings = mutableListOf<String>()
        val summaries = mutableListOf<LanguageSummary>()

        try {
            sourceFiles.groupBy { Language.fromFile(it) }.toSortedMap(compareBy { it.name })
                .forEach { (language, files) ->
                    val adapter = toolchains.firstOrNull {
                        it.language == language && runCatching { it.isAvailable(context) }.getOrDefault(false)
                    }
                    when {
                        adapter != null -> {
                            val languageOutput = File(generatedRoot, language.name.lowercase(Locale.ROOT))
                            check(languageOutput.mkdirs() || languageOutput.isDirectory)
                            adapter.compile(root, files, languageOutput).forEach { output ->
                                val safePath = normalizePackagePath(output.packagePath)
                                val outputFile = output.file.canonicalFile
                                require(outputFile.isFile) { "Toolchain " + adapter.id + " reported a missing output." }
                                require(outputFile.path.startsWith(languageOutput.canonicalPath + File.separator)) {
                                    "Toolchain " + adapter.id + " wrote outside its output directory."
                                }
                                require(outputFile.extension.lowercase(Locale.ROOT) !in forbiddenExtensions) {
                                    "Toolchain " + adapter.id + " produced a native executable that this runtime cannot safely load yet."
                                }
                                outputs += ToolchainOutput("compiled/" + language.name.lowercase(Locale.ROOT) + "/" + safePath, outputFile)
                            }
                            summaries += LanguageSummary(language, files.size, BuildDisposition.COMPILER_ADAPTER_USED)
                        }
                        language.needsCompiler -> {
                            summaries += LanguageSummary(language, files.size, BuildDisposition.TOOLCHAIN_MISSING)
                            warnings += language.displayName + ": source files are included, but no compatible compiler toolchain is installed. This does not produce executable bytecode."
                        }
                        else -> {
                            summaries += LanguageSummary(language, files.size, BuildDisposition.INCLUDED_AS_SOURCE)
                            when (language) {
                                Language.JAVASCRIPT -> warnings += "JavaScript: source is bundled; the current Bedrock runtime does not yet execute Nexus mod scripts."
                                Language.GLSL -> warnings += "GLSL: shader source is bundled; the current Bedrock runtime does not yet compile or apply mod-local shaders."
                                else -> Unit
                            }
                        }
                    }
                }

            val finalEntries = linkedMapOf<String, File>()
            sourceFiles.forEach { file ->
                val relative = root.toPath().relativize(file.toPath()).toString().replace(File.separatorChar, '/')
                finalEntries[normalizePackagePath(relative)] = file
            }
            outputs.forEach { output ->
                require(!finalEntries.containsKey(output.packagePath)) { "Duplicate generated path: " + output.packagePath }
                finalEntries[output.packagePath] = output.file
            }

            val metadata = JSONObject()
                .put("compilerVersion", COMPILER_VERSION)
                .put("packageId", manifest.getString("id"))
                .put("sourceFileCount", sourceFiles.size)
                .put("languages", JSONArray().apply {
                    summaries.forEach { summary ->
                        put(JSONObject()
                            .put("id", summary.language.name.lowercase(Locale.ROOT))
                            .put("files", summary.fileCount)
                            .put("status", summary.disposition.name.lowercase(Locale.ROOT)))
                    }
                })
            val metadataFile = File(generatedRoot, "nexus-build.json")
            metadataFile.writeText(metadata.toString(2), Charsets.UTF_8)
            require(!finalEntries.containsKey("META-INF/nexus-build.json")) {
                "META-INF/nexus-build.json is reserved for compiler-generated metadata."
            }
            finalEntries["META-INF/nexus-build.json"] = metadataFile

            require(finalEntries.size <= BdModPackage.MAX_ENTRIES) { "Package contains too many files." }
            val expandedSize = finalEntries.values.sumOf { it.length() }
            require(expandedSize <= BdModPackage.MAX_EXPANDED_BYTES) { "Package exceeds 256 MB expanded size." }

            val destination = outputFile.canonicalFile
            destination.parentFile?.let { check(it.isDirectory || it.mkdirs()) { "Could not create build output directory." } }
            val temporary = File(destination.parentFile, destination.nameWithoutExtension + ".tmp.bdmod")
            if (temporary.exists()) temporary.delete()

            try {
                ZipOutputStream(FileOutputStream(temporary)).use { zip ->
                    zip.setLevel(9)
                    finalEntries.toSortedMap().forEach { (path, source) ->
                        zip.putNextEntry(ZipEntry(path).apply { time = 0L })
                        FileInputStream(source).use { input ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                zip.write(buffer, 0, count)
                            }
                        }
                        zip.closeEntry()
                    }
                }
                require(temporary.length() in 1..BdModPackage.MAX_ARCHIVE_BYTES) {
                    "Built package exceeds the 128 MB compressed archive limit."
                }
                val validated = BdModPackage.inspect(temporary)
                require(validated.id == manifest.getString("id")) { "Built package identity changed during validation." }
                if (destination.exists() && !destination.delete()) throw IOException("Could not replace previous build artifact.")
                if (!temporary.renameTo(destination)) {
                    temporary.copyTo(destination, overwrite = true)
                    temporary.delete()
                }
                return BuildReport(
                    validated.id, validated.name, validated.version, destination,
                    validated.fileCount, expandedSize, sha256(destination), summaries, warnings
                )
            } finally {
                temporary.delete()
            }
        } finally {
            generatedRoot.deleteRecursively()
        }
    }

    /** Exports an editable source project ZIP for use with ordinary Android file managers/editors. */
    @Throws(IOException::class)
    fun exportSourceProject(projectRoot: File, outputFile: File): File {
        val root = projectRoot.canonicalFile
        require(root.isDirectory) { "Choose a project folder." }
        val manifest = validateManifest(File(root, PROJECT_INDEX))
        val nativePaths = validateNativeModuleManifest(root, manifest)
        val files = collectProjectFiles(root, nativePaths).toMutableList()
        val ignoreFile = File(root, ".bdmodignore")
        if (ignoreFile.isFile) files += ignoreFile
        require(files.size <= MAX_PROJECT_FILES) { "Project contains too many files." }
        require(files.sumOf { it.length() } <= MAX_PROJECT_BYTES) { "Project exceeds 256 MB." }

        val destination = outputFile.canonicalFile
        destination.parentFile?.let { check(it.isDirectory || it.mkdirs()) }
        val temporary = File(destination.parentFile, destination.name + ".tmp")
        try {
            ZipOutputStream(FileOutputStream(temporary)).use { zip ->
                zip.setLevel(9)
                files.distinctBy { it.canonicalPath }.sortedBy { root.toPath().relativize(it.toPath()).toString() }
                    .forEach { source ->
                        val path = root.toPath().relativize(source.toPath()).toString().replace(File.separatorChar, '/')
                        zip.putNextEntry(ZipEntry(normalizePackagePath(path)).apply { time = 0L })
                        FileInputStream(source).use { input ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                zip.write(buffer, 0, count)
                            }
                        }
                        zip.closeEntry()
                    }
            }
            require(temporary.length() in 1..BdModPackage.MAX_ARCHIVE_BYTES) {
                "Source archive exceeds the 128 MB compressed size limit."
            }
            if (destination.exists() && !destination.delete()) throw IOException("Could not replace previous source archive.")
            if (!temporary.renameTo(destination)) {
                temporary.copyTo(destination, overwrite = true)
                temporary.delete()
            }
            return destination
        } finally {
            temporary.delete()
        }
    }

    private fun dispositionFor(language: Language, context: Context?): BuildDisposition = when {
        toolchains.any { it.language == language && runCatching { it.isAvailable(context) }.getOrDefault(false) } ->
            BuildDisposition.COMPILER_ADAPTER_USED
        language.needsCompiler -> BuildDisposition.TOOLCHAIN_MISSING
        else -> BuildDisposition.INCLUDED_AS_SOURCE
    }

    private fun validateManifest(file: File): JSONObject {
        require(file.isFile && file.length() in 2..(256 * 1024).toLong()) {
            "Project must contain a readable nexus.json between 2 bytes and 256 KB."
        }
        val root = runCatching { JSONObject(file.readText(Charsets.UTF_8)) }
            .getOrElse { throw IllegalArgumentException("nexus.json is not valid JSON: " + it.message) }
        require(root.optInt("formatVersion", -1) == BdModPackage.FORMAT_VERSION) { "Unsupported BDMod format version." }
        val id = root.optString("id", "")
        require(id.matches(Regex("[a-z0-9][a-z0-9._-]{1,63}"))) { "Invalid package ID in nexus.json." }
        val name = root.optString("name", "").trim()
        require(name.isNotEmpty() && name.length <= 100) { "Package name must contain 1–100 characters." }
        val version = root.optString("version", "").trim()
        require(version.matches(Regex("[0-9]+\\.[0-9]+\\.[0-9]+(?:[-+][A-Za-z0-9.-]+)?"))) {
            "Package version must use semantic versioning, for example 1.0.0."
        }
        val entrypoint = root.optString("entrypoint", "").trim()
        if (entrypoint.isNotEmpty()) {
            val path = normalizePackagePath(entrypoint)
            require(File(file.parentFile, path).isFile) { "Declared entrypoint does not exist: " + path }
        }
        val capabilities = root.optJSONArray("capabilities") ?: JSONArray()
        require(capabilities.length() <= 32) { "Too many package capabilities." }
        return root
    }

    /**
     * Native modules are opt-in executable code. Only ABI-scoped libraries explicitly
     * declared in nexus.json are eligible for packaging; the runtime asks for consent
     * again before loading them into the Bedrock process.
     */
    private fun validateNativeModuleManifest(root: File, manifest: JSONObject): Set<String> {
        val capabilities = manifest.optJSONArray("capabilities") ?: JSONArray()
        val nativeCapability = (0 until capabilities.length()).any {
            capabilities.optString(it) == "native.code"
        }
        val native = manifest.optJSONObject("native")
        if (native == null) {
            require(!nativeCapability) { "native.code requires a native.entries ABI map." }
            return emptySet()
        }
        require(nativeCapability) { "A native module requires the explicit native.code capability." }
        val entries = native.optJSONObject("entries")
            ?: throw IllegalArgumentException("native.entries must map Android ABIs to library paths.")
        require(entries.length() in 1..4) { "Declare one to four native ABI entries." }
        val allowedAbis = setOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
        val paths = linkedSetOf<String>()
        val keys = entries.keys()
        while (keys.hasNext()) {
            val abi = keys.next()
            require(abi in allowedAbis) { "Unsupported native ABI: " + abi }
            val packagePath = normalizePackagePath(entries.getString(abi))
            require(packagePath.startsWith("native/" + abi + "/") && packagePath.endsWith(".so")) {
                "Native entry for " + abi + " must be a .so file under native/" + abi + "/."
            }
            require(paths.add(packagePath)) { "Native library paths must be unique." }
            val library = File(root, packagePath).canonicalFile
            require(library.path.startsWith(root.canonicalPath + File.separator)) { "Native module path escapes the project." }
            require(library.isFile && library.length() in 1..(64L * 1024L * 1024L)) {
                "Native library is missing or exceeds 64 MB: " + packagePath
            }
        }
        require(paths.isNotEmpty()) { "No native module entries were declared." }
        val patterns = native.optJSONArray("minecraftVersions") ?: JSONArray()
        require(patterns.length() <= 64) { "Too many native Minecraft compatibility patterns." }
        for (i in 0 until patterns.length()) {
            val pattern = patterns.getString(i)
            require(pattern.isNotBlank() && pattern.length <= 64 && pattern.matches(Regex("[0-9xX*._+-]+"))) {
                "Invalid native Minecraft compatibility pattern."
            }
        }
        return paths
    }

    /**
     * Validates mod-local rendering effects. This is declarative metadata only:
     * it never activates a global shader pack or claims that the game renderer
     * currently compiles or executes the referenced shader.
     */
    private fun validateRenderingEffects(root: File, files: List<File>) {
        val relativeFiles = files.associateBy { file ->
            root.toPath().relativize(file.canonicalFile.toPath()).toString().replace(File.separatorChar, '/')
        }
        files.filter { file ->
            val path = root.toPath().relativize(file.toPath()).toString().replace(File.separatorChar, '/')
            path.startsWith("rendering/effects/") && file.extension.equals("json", ignoreCase = true)
        }.forEach { file ->
            require(file.length() in 2..(256 * 1024).toLong()) {
                "Rendering effect manifest must be between 2 bytes and 256 KB: " + file.name
            }
            val effect = runCatching { JSONObject(file.readText(Charsets.UTF_8)) }
                .getOrElse { throw IllegalArgumentException("Invalid rendering effect JSON in " + file.name + ": " + it.message) }
            require(effect.optInt("formatVersion", -1) == 1) {
                "Unsupported rendering effect formatVersion in " + file.name
            }
            require(effect.optString("id", "").matches(Regex("[a-z0-9][a-z0-9._-]{1,63}"))) {
                "Invalid rendering effect ID in " + file.name
            }
            val targets = setOf("portal_surface", "item", "block", "entity", "hud", "dimension_sky", "world_surface")
            require(effect.optString("target", "") in targets) {
                "Unsupported or global rendering target in " + file.name + "; effects must target a local render surface."
            }
            require(effect.optString("scope", "") == "mod_local") {
                "Rendering effects must use scope=mod_local; global shader packs are not enabled by BDMod effects."
            }
            require(!effect.optBoolean("globalShaderPack", false)) {
                "A BDMod rendering effect cannot enable a global shader pack."
            }
            val shaderPath = normalizePackagePath(effect.optString("shader", ""))
            require(shaderPath.startsWith("rendering/shaders/")) {
                "Rendering effect shaders must be stored under rendering/shaders/."
            }
            val shader = relativeFiles[shaderPath]
                ?: throw IllegalArgumentException("Rendering effect shader does not exist in the project: " + shaderPath)
            require(shader.extension.lowercase(Locale.ROOT) in setOf("glsl", "vert", "frag", "geom", "tesc", "tese", "comp")) {
                "Unsupported shader source extension for " + shaderPath
            }
            require(shader.length() <= 1024L * 1024L) { "Shader source exceeds 1 MB: " + shaderPath }
            require(effect.optBoolean("enabledByDefault", false).not()) {
                "Mod-local rendering effects must remain opt-in until the runtime provides a supported renderer capability."
            }
        }
    }

    private fun validateDataJsonFiles(root: File, files: List<File>) {
        files.filter { file ->
            file.extension.equals("json", ignoreCase = true) &&
                root.toPath().relativize(file.toPath()).toString().replace(File.separatorChar, '/').startsWith("data/")
        }.forEach { file ->
            require(file.length() <= 1024L * 1024L) {
                "JSON data definition exceeds the 1 MB source validation limit: " + file.name
            }
            val source = file.readText(Charsets.UTF_8)
            val tokener = JSONTokener(source)
            val value = runCatching { tokener.nextValue() }
                .getOrElse { throw IllegalArgumentException("Invalid JSON in " + file.name + ": " + it.message) }
            require(value is JSONObject || value is JSONArray) {
                "Data JSON must contain an object or array: " + file.name
            }
            require(tokener.nextClean() == '\u0000') {
                "Unexpected trailing content in data JSON: " + file.name
            }
        }
    }

    private fun collectProjectFiles(root: File, allowedNativePaths: Set<String> = emptySet()): List<File> {
        val ignoreFile = File(root, ".bdmodignore")
        val ignoreRules = if (ignoreFile.isFile) ignoreFile.readLines(Charsets.UTF_8)
            .map { it.trim().removeSuffix("/") }
            .filter { it.isNotEmpty() && !it.startsWith("#") } else emptyList()
        val result = mutableListOf<File>()
        var total = 0L

        fun visit(directory: File, relativeDirectory: String) {
            val children = directory.listFiles()?.sortedBy { it.name }
                ?: throw IOException("Could not read project directory: " + relativeDirectory)
            children.forEach { child ->
                require(!java.nio.file.Files.isSymbolicLink(child.toPath())) { "Symbolic links are not allowed in BDMod projects." }
                val segment = safeSegment(child.name)
                val relative = if (relativeDirectory.isEmpty()) segment else relativeDirectory + "/" + segment
                if (segment in ignoredDirectories) return@forEach
                if (ignoreRules.any { relative == it || relative.startsWith(it + "/") }) return@forEach
                if (child.isDirectory) {
                    visit(child, relative)
                } else if (child.isFile) {
                    if (relative == ".bdmodignore") return@forEach
                    val extension = child.extension.lowercase(Locale.ROOT)
                    val isDeclaredNativeLibrary = extension == "so" && relative in allowedNativePaths
                    require(extension !in forbiddenExtensions || isDeclaredNativeLibrary) {
                        "Project contains blocked executable file: " + child.name +
                            ". A .so is allowed only under native/<abi>/ when nexus.json declares native.code and that exact entry."
                    }
                    result += child
                    require(result.size <= MAX_PROJECT_FILES - 1) { "Project contains too many files." }
                    total += child.length()
                    require(total <= MAX_PROJECT_BYTES) { "Project exceeds 256 MB." }
                }
            }
        }

        visit(root, "")
        require(result.any { it.name == PROJECT_INDEX && it.parentFile.canonicalFile == root.canonicalFile }) {
            "Project root must contain nexus.json."
        }
        return result
    }

    private fun normalizePackagePath(value: String): String {
        require(value.isNotBlank() && !value.startsWith("/") && !value.contains('\\')) { "Invalid package path." }
        val parts = value.split('/')
        require(parts.none { it.isBlank() || it == "." || it == ".." }) { "Unsafe package path: " + value }
        return parts.joinToString("/")
    }

    private fun safeSegment(value: String): String {
        require(value.isNotBlank() && value != "." && value != ".." &&
            !value.contains('/') && !value.contains('\\') && value.none { it.code < 32 }) {
            "Unsafe project filename."
        }
        return value
    }

    private fun writeText(file: File, content: String) {
        file.parentFile?.let { check(it.isDirectory || it.mkdirs()) }
        file.writeText(content, Charsets.UTF_8)
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
