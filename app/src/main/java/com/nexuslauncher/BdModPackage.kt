package com.nexuslauncher

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * Reader/validator for Nexus's unified .bdmod distribution container.
 *
 * A BDMod is one mod root with one nexus.json and ordinary assets/data/scripts
 * directories as needed. It is not a pair of Bedrock packs, and this validator
 * does not claim the current game runtime can execute every declared capability.
 */
object BdModPackage {
    const val INDEX_FILE = "nexus.json"
    const val FORMAT_VERSION = 1
    const val MAX_ARCHIVE_BYTES = 128L * 1024L * 1024L
    const val MAX_EXPANDED_BYTES = 256L * 1024L * 1024L
    const val MAX_ENTRIES = 4096
    const val MAX_DIMENSIONS = 64
    private const val MAX_INDEX_BYTES = 256 * 1024
    private const val MAX_DIMENSION_DEFINITION_BYTES = 128 * 1024

    data class Descriptor(
        val id: String,
        val name: String,
        val version: String,
        val description: String,
        val entrypoint: String?,
        val capabilities: List<String>,
        val fileCount: Int,
        val dimensionIds: List<String> = emptyList()
    )

    fun inspect(file: File): Descriptor {
        require(file.isFile && file.canRead()) { "Choose a readable .bdmod file." }
        require(file.name.endsWith(".bdmod", ignoreCase = true)) { "File extension must be .bdmod." }
        require(file.length() in 1..MAX_ARCHIVE_BYTES) { "Package exceeds the 128 MB archive limit or is empty." }

        ZipFile(file).use { zip ->
            val entries = zip.entries().asSequence().toList()
            require(entries.size <= MAX_ENTRIES) { "Package contains too many files." }
            var expandedBytes = 0L
            val names = mutableSetOf<String>()
            val nativeBinaryPaths = linkedSetOf<String>()
            entries.forEach { entry ->
                val normalized = normalizeEntryName(entry)
                if (normalized.isNotEmpty()) require(names.add(normalized)) { "Duplicate archive path: $normalized." }
                require(!normalized.startsWith("packs/")) {
                    "BDMod uses one unified mod root; separate packs/ folders are not supported."
                }
                if (!entry.isDirectory) {
                    val size = entry.size
                    if (size >= 0) {
                        expandedBytes += size
                        require(expandedBytes <= MAX_EXPANDED_BYTES) { "Expanded package exceeds 256 MB." }
                    }
                    val lower = normalized.lowercase()
                    val isNativeLibrary = lower.endsWith(".so") &&
                        normalized.startsWith("native/") &&
                        normalized.split('/').size >= 3
                    if (isNativeLibrary) {
                        require(entry.size == -1L || entry.size in 1L..(64L * 1024L * 1024L)) {
                            "A native library must be between 1 byte and 64 MB."
                        }
                        nativeBinaryPaths += normalized
                    } else {
                        require(!lower.endsWith(".apk") && !lower.endsWith(".dex") &&
                            !lower.endsWith(".so") && !lower.endsWith(".dll") &&
                            !lower.endsWith(".dylib") && !lower.endsWith(".exe")) {
                            "Executable files are only allowed as declared native/<abi>/*.so modules."
                        }
                    }
                }
            }

            // Dimension declarations live in the single unified mod root under data/dimensions/.
            // They are parsed during inspection so malformed or duplicate dimensions never reach staging.
            val dimensionEntries = entries.filter {
                !it.isDirectory && normalizeEntryName(it).startsWith("data/dimensions/")
            }
            require(dimensionEntries.size <= MAX_DIMENSIONS) { "A BDMod can define at most 64 dimensions." }
            val dimensionIds = dimensionEntries.map { entry ->
                val path = normalizeEntryName(entry)
                require(path.endsWith(".json", ignoreCase = true)) {
                    "Files under data/dimensions/ must be JSON definitions."
                }
                require(entry.size == -1L || entry.size in 1L..MAX_DIMENSION_DEFINITION_BYTES.toLong()) {
                    "Dimension definition exceeds 128 KB or is empty."
                }
                val source = zip.getInputStream(entry).use { readLimitedUtf8(it, MAX_DIMENSION_DEFINITION_BYTES) }
                val definition = NexusDimensionDefinition.fromNexusJson(source)
                definition.populationEntrypoint?.let { scriptPath ->
                    val scriptEntry = zip.getEntry(scriptPath)
                    require(scriptEntry != null && !scriptEntry.isDirectory) {
                        "Dimension population script '$scriptPath' is missing from the package."
                    }
                }
                definition.id.toString()
            }
            require(dimensionIds.distinct().size == dimensionIds.size) { "Duplicate dimension IDs in BDMod." }

            val indexEntry = zip.getEntry(INDEX_FILE)
                ?: throw IllegalArgumentException("Missing $INDEX_FILE package index.")
            require(indexEntry.size in 0..MAX_INDEX_BYTES.toLong()) { "Package index is too large." }
            val indexText = zip.getInputStream(indexEntry).bufferedReader(Charsets.UTF_8).use { it.readText() }
            require(indexText.toByteArray(Charsets.UTF_8).size <= MAX_INDEX_BYTES) { "Package index is too large." }
            val root = JSONObject(indexText)
            require(root.optInt("formatVersion", -1) == FORMAT_VERSION) {
                "Unsupported BDMod format version."
            }
            val id = root.getString("id")
            require(id.matches(Regex("[a-z0-9][a-z0-9._-]{1,63}"))) { "Invalid package ID." }
            val name = root.getString("name").trim()
            val version = root.getString("version").trim()
            require(name.isNotEmpty() && name.length <= 100) { "Invalid package name." }
            require(version.matches(Regex("[0-9]+\\.[0-9]+\\.[0-9]+(?:[-+][A-Za-z0-9.-]+)?"))) {
                "Package version must use semantic versioning, for example 1.0.0."
            }
            val description = root.optString("description", "").take(500)
            val entrypoint = root.optString("entrypoint", "").trim().ifEmpty { null }
            if (entrypoint != null) {
                val normalized = normalizeRelativePath(entrypoint)
                require(!zip.getEntry(normalized).let { it == null || it.isDirectory }) {
                    "Declared entrypoint must name a file included in the package."
                }
            }
            val capabilityArray = root.optJSONArray("capabilities") ?: JSONArray()
            require(capabilityArray.length() <= 32) { "Too many declared capabilities." }
            val capabilities = (0 until capabilityArray.length()).map { i ->
                val capability = capabilityArray.getString(i)
                require(capability.matches(Regex("[a-z][a-z0-9._-]{0,63}"))) { "Invalid capability ID." }
                capability
            }.distinct()

            val native = root.optJSONObject("native")
            if (nativeBinaryPaths.isNotEmpty() || "native.code" in capabilities) {
                require("native.code" in capabilities) {
                    "Native modules require the explicit native.code capability."
                }
                require(native != null) { "Native binaries require a native.entries declaration." }
                val declaredEntries = native.getJSONObject("entries")
                require(declaredEntries.length() in 1..4) { "Declare between one and four native ABI entries." }
                val supportedAbis = setOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
                val declaredPaths = linkedSetOf<String>()
                val keys = declaredEntries.keys()
                while (keys.hasNext()) {
                    val abi = keys.next()
                    require(abi in supportedAbis) { "Unsupported native ABI: $abi." }
                    val nativePath = normalizeRelativePath(declaredEntries.getString(abi))
                    require(nativePath.startsWith("native/$abi/") && nativePath.endsWith(".so")) {
                        "Native entry for $abi must be a .so file under native/$abi/."
                    }
                    require(nativePath in nativeBinaryPaths) {
                        "Declared native library is missing from the package: $nativePath."
                    }
                    require(declaredPaths.add(nativePath)) { "A native library cannot be mapped to more than one ABI." }
                }
                require(declaredPaths == nativeBinaryPaths) {
                    "Every native .so must be declared exactly once in nexus.json."
                }
                val minecraftVersions = native.optJSONArray("minecraftVersions") ?: JSONArray()
                require(minecraftVersions.length() <= 64) { "Too many native Minecraft compatibility patterns." }
                for (i in 0 until minecraftVersions.length()) {
                    val pattern = minecraftVersions.getString(i)
                    require(pattern.isNotBlank() && pattern.length <= 64 &&
                        pattern.matches(Regex("[0-9xX*._+-]+"))) {
                        "Invalid native Minecraft compatibility pattern."
                    }
                }
            }
            return Descriptor(id, name, version, description, entrypoint, capabilities, entries.count { !it.isDirectory }, dimensionIds)
        }
    }

    /**
     * Extracts only after inspect() succeeds. Destination must be a private,
     * version-specific staging directory. The caller should promote staging only
     * after extraction and any runtime-specific validation pass.
     */
    @Throws(IOException::class)
    fun extractValidated(file: File, destination: File): Descriptor {
        val descriptor = inspect(file)
        val canonicalDestination = destination.canonicalFile
        require(!canonicalDestination.exists() || canonicalDestination.isDirectory) {
            "Extraction destination must be a directory."
        }
        if (!canonicalDestination.exists()) {
            check(canonicalDestination.mkdirs()) { "Could not create staging directory." }
        }
        val canonicalRoot = canonicalDestination.canonicalPath + File.separator
        ZipFile(file).use { zip ->
            val entries = zip.entries()
            var written = 0L
            var count = 0
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                count++
                require(count <= MAX_ENTRIES) { "Package contains too many files." }
                val name = normalizeEntryName(entry)
                if (name.isEmpty()) continue
                val target = File(canonicalDestination, name).canonicalFile
                require(target.path.startsWith(canonicalRoot)) { "Unsafe archive path." }
                if (entry.isDirectory) {
                    check(target.isDirectory || target.mkdirs()) { "Could not create package directory." }
                    continue
                }
                target.parentFile?.let { parent ->
                    check(parent.isDirectory || parent.mkdirs()) { "Could not create package directory." }
                }
                zip.getInputStream(entry).use { input ->
                    target.outputStream().buffered().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            written += read
                            require(written <= MAX_EXPANDED_BYTES) { "Expanded package exceeds 256 MB." }
                            output.write(buffer, 0, read)
                        }
                    }
                }
            }
        }
        return descriptor
    }

    private fun readLimitedUtf8(input: InputStream, maxBytes: Int): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            require(total <= maxBytes) { "Dimension definition exceeds 128 KB." }
            output.write(buffer, 0, read)
        }
        return String(output.toByteArray(), Charsets.UTF_8)
    }

    private fun normalizeRelativePath(value: String): String {
        require(value.isNotBlank() && !value.startsWith("/") && !value.startsWith("\\\\")) {
            "Absolute paths are not allowed."
        }
        require(!value.contains('\\')) { "Use forward slashes in package paths." }
        val parts = value.split('/')
        require(parts.none { it == "." || it == ".." || it.isEmpty() }) { "Unsafe package path." }
        return parts.joinToString("/")
    }

    private fun normalizeEntryName(entry: ZipEntry): String {
        val raw = entry.name
        require(raw.isNotBlank() && !raw.startsWith("/") && !raw.startsWith("\\\\")) {
            "Unsafe archive path."
        }
        require(!raw.contains('\\')) { "Archive paths must use forward slashes." }
        val parts = raw.split('/').filter { it.isNotEmpty() }
        require(parts.none { it == "." || it == ".." }) { "Archive path traversal is not allowed." }
        return parts.joinToString("/") + if (entry.isDirectory && parts.isNotEmpty()) "/" else ""
    }
}
