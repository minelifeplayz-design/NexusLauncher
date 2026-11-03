package com.nexuslauncher

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * Reader/validator for the Nexus .bdmod distribution container.
 *
 * A .bdmod is a ZIP container, not executable code. It contains one nexus.json
 * index and one or more complete Bedrock behavior/resource pack directories.
 * This class validates the package and its pack manifests; it does not pretend
 * that a validated file has already been installed into a Minecraft world.
 */
object BdModPackage {
    const val INDEX_FILE = "nexus.json"
    const val FORMAT_VERSION = 1
    const val MAX_ARCHIVE_BYTES = 128L * 1024L * 1024L
    const val MAX_EXPANDED_BYTES = 256L * 1024L * 1024L
    const val MAX_ENTRIES = 4096

    enum class PackType { BEHAVIOR, RESOURCE }

    data class Pack(
        val id: String,
        val type: PackType,
        val path: String,
        val name: String,
        val version: List<Int>,
        val uuid: String
    )

    data class Descriptor(
        val id: String,
        val name: String,
        val version: String,
        val description: String,
        val packs: List<Pack>
    )

    fun inspect(file: File): Descriptor {
        require(file.isFile && file.canRead()) { "Choose a readable .bdmod file." }
        require(file.name.endsWith(".bdmod", ignoreCase = true)) { "File extension must be .bdmod." }
        require(file.length() in 1..MAX_ARCHIVE_BYTES) { "Package exceeds the 128 MB archive limit or is empty." }

        ZipFile(file).use { zip ->
            val entries = zip.entries().asSequence().toList()
            require(entries.size <= MAX_ENTRIES) { "Package contains too many files." }
            var expandedBytes = 0L
            entries.forEach { entry ->
                val normalized = normalizeEntryName(entry)
                require(!entry.isDirectory || normalized.isNotEmpty()) { "Invalid directory entry." }
                if (!entry.isDirectory) {
                    val size = entry.size
                    if (size >= 0) {
                        expandedBytes += size
                        require(expandedBytes <= MAX_EXPANDED_BYTES) { "Expanded package exceeds 256 MB." }
                    }
                }
            }

            val indexEntry = zip.getEntry(INDEX_FILE)
                ?: throw IllegalArgumentException("Missing $INDEX_FILE package index.")
            val indexText = zip.getInputStream(indexEntry).bufferedReader(Charsets.UTF_8).use { it.readText() }
            require(indexText.toByteArray(Charsets.UTF_8).size <= 256 * 1024) { "Package index is too large." }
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
            val packArray = root.optJSONArray("packs")
                ?: throw IllegalArgumentException("Package must declare a packs array.")
            require(packArray.length() in 1..16) { "A BDMod must declare between 1 and 16 packs." }

            val packs = mutableListOf<Pack>()
            val seenIds = mutableSetOf<String>()
            for (i in 0 until packArray.length()) {
                val item = packArray.getJSONObject(i)
                val packId = item.getString("id")
                require(packId.matches(Regex("[a-z0-9][a-z0-9._-]{1,63}"))) { "Invalid pack ID." }
                require(seenIds.add(packId)) { "Duplicate pack ID: $packId." }
                val type = when (item.getString("type").lowercase()) {
                    "behavior" -> PackType.BEHAVIOR
                    "resource" -> PackType.RESOURCE
                    else -> throw IllegalArgumentException("Pack type must be behavior or resource.")
                }
                val path = normalizeRelativePath(item.getString("path"))
                require(path.startsWith("packs/") && path.endsWith("/")) {
                    "Pack path must be a directory below packs/ and end with '/'."
                }
                val manifestPath = path + "manifest.json"
                val manifestEntry = zip.getEntry(manifestPath)
                    ?: throw IllegalArgumentException("Missing $manifestPath.")
                val manifestText = zip.getInputStream(manifestEntry).bufferedReader(Charsets.UTF_8).use { it.readText() }
                require(manifestText.toByteArray(Charsets.UTF_8).size <= 256 * 1024) { "Pack manifest is too large." }
                val manifest = JSONObject(manifestText)
                val header = manifest.optJSONObject("header")
                    ?: throw IllegalArgumentException("Pack manifest has no header.")
                val uuid = header.optString("uuid", "")
                val parsedUuid = runCatching { UUID.fromString(uuid) }.getOrNull()
                    ?: throw IllegalArgumentException("Pack header UUID is invalid.")
                val packVersion = intVersion(header.optJSONArray("version"))
                require(packVersion.size == 3) { "Pack header version must contain three integers." }
                val modules = manifest.optJSONArray("modules")
                    ?: throw IllegalArgumentException("Pack manifest has no modules.")
                require(modules.length() > 0) { "Pack manifest must declare at least one module." }
                val expectedModuleType = if (type == PackType.BEHAVIOR) "data" else "resources"
                require((0 until modules.length()).any { modules.getJSONObject(it).optString("type") == expectedModuleType }) {
                    "Pack type does not match its Bedrock manifest modules."
                }
                packs += Pack(packId, type, path, header.optString("name", name), packVersion, parsedUuid.toString())
            }
            return Descriptor(id, name, version, description, packs)
        }
    }

    /**
     * Extracts only after inspect() succeeds. Destination must be a private,
     * version-specific staging directory. Symlinks are not created from ZIPs.
     * The caller should atomically promote staging only after extraction passes.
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

    private fun intVersion(value: JSONArray?): List<Int> {
        require(value != null && value.length() == 3) { "Version must be an array of three integers." }
        return (0..2).map { index ->
            val number = value.getInt(index)
            require(number >= 0) { "Version values cannot be negative." }
            number
        }
    }

    private fun normalizeRelativePath(value: String): String {
        require(value.isNotBlank() && !value.startsWith("/") && !value.startsWith("\\\\")) {
            "Absolute paths are not allowed."
        }
        require(!value.contains('\\')) { "Use forward slashes in package paths." }
        val hasTrailingSlash = value.endsWith("/")
        val parts = value.split('/').let { if (hasTrailingSlash) it.dropLast(1) else it }
        require(parts.isNotEmpty() && parts.none { it == "." || it == ".." || it.isEmpty() }) {
            "Unsafe package path."
        }
        return parts.joinToString("/") + if (hasTrailingSlash) "/" else ""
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
