package com.nexuslauncher.mods

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipInputStream

/**
 * Safe v1 BDMod archive inspection/extraction.
 *
 * This class deliberately does NOT load native code. Importing a package must
 * never execute it; native loading belongs to the game-process runtime after
 * an explicit user enable action and runtime compatibility checks.
 */
object BdModArchive {
    private const val MANIFEST_NAME = "manifest.json"
    private const val MAX_ENTRIES = 256
    private const val MAX_MANIFEST_BYTES = 64 * 1024L
    private const val MAX_EXPANDED_BYTES = 128L * 1024L * 1024L
    private const val MAX_SINGLE_FILE_BYTES = 64L * 1024L * 1024L

    data class Manifest(
        val id: String,
        val name: String,
        val version: String,
        val author: String?,
        val description: String?,
        val runtimeId: String,
        val runtimeApi: Int,
        val minecraftVersions: List<String>,
        val abis: List<String>,
        val entrypoints: Map<String, String>,
        val selectedAbi: String,
        val selectedEntry: String,
        val entrySha256: String,
        val installedDirectory: File
    )

    /**
     * Extracts a .bdmod ZIP into a private staging directory, validates its
     * manifest and ABI entrypoint, then atomically renames it into modsRoot.
     * The caller owns [input]; this method closes it.
     */
    @JvmStatic
    @Synchronized
    fun install(
        input: InputStream,
        modsRoot: File,
        supportedAbis: List<String>,
        expectedRuntimeId: String = "nexus-preloader",
        expectedRuntimeApi: Int = 1
    ): Manifest {
        require(supportedAbis.isNotEmpty()) { "No supported Android ABI was supplied" }
        if (!modsRoot.exists() && !modsRoot.mkdirs()) {
            throw IllegalStateException("Cannot create the BDMods directory")
        }
        require(modsRoot.isDirectory) { "BDMods destination is not a directory" }

        val stage = File(modsRoot, ".bdmod-staging-${UUID.randomUUID()}")
        if (!stage.mkdirs()) throw IllegalStateException("Cannot create import staging directory")

        try {
            val seen = HashSet<String>()
            var entryCount = 0
            var expandedBytes = 0L

            ZipInputStream(BufferedInputStream(input)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    entryCount++
                    if (entryCount > MAX_ENTRIES) {
                        throw IllegalArgumentException("BDMod contains too many archive entries")
                    }

                    val relative = validateArchivePath(entry.name)
                    if (!seen.add(relative)) {
                        throw IllegalArgumentException("BDMod contains a duplicate path: $relative")
                    }

                    val output = File(stage, relative)
                    val rootPath = stage.canonicalFile.toPath()
                    val outputPath = output.canonicalFile.toPath()
                    require(outputPath.startsWith(rootPath)) { "Archive path escapes staging directory" }

                    if (entry.isDirectory) {
                        if (!output.exists() && !output.mkdirs()) {
                            throw IllegalStateException("Cannot create package directory: $relative")
                        }
                    } else {
                        output.parentFile?.let {
                            if (!it.exists() && !it.mkdirs()) {
                                throw IllegalStateException("Cannot create package directory")
                            }
                        }
                        FileOutputStream(output).use { out ->
                            val buffer = ByteArray(16 * 1024)
                            var fileBytes = 0L
                            while (true) {
                                val count = zip.read(buffer)
                                if (count < 0) break
                                if (count == 0) continue
                                fileBytes += count
                                expandedBytes += count
                                if (fileBytes > MAX_SINGLE_FILE_BYTES ||
                                    expandedBytes > MAX_EXPANDED_BYTES) {
                                    throw IllegalArgumentException("BDMod exceeds the expanded size limit")
                                }
                                out.write(buffer, 0, count)
                            }
                        }
                    }
                    zip.closeEntry()
                }
            }

            val manifestFile = File(stage, MANIFEST_NAME)
            require(manifestFile.isFile) { "BDMod is missing root manifest.json" }
            require(manifestFile.length() in 2L..MAX_MANIFEST_BYTES) {
                "BDMod manifest is empty or too large"
            }

            val json = JSONObject(manifestFile.readText(Charsets.UTF_8))
            val parsed = parseManifest(json, supportedAbis, expectedRuntimeId, expectedRuntimeApi, stage)
            val destination = File(modsRoot, parsed.id)
            require(!destination.exists()) { "A BDMod with id '${parsed.id}' is already installed" }
            require(stage.renameTo(destination)) { "Could not finalize BDMod installation" }

            val installedEntry = File(destination, parsed.selectedEntry)
            return Manifest(
                id = parsed.id,
                name = parsed.name,
                version = parsed.version,
                author = parsed.author,
                description = parsed.description,
                runtimeId = parsed.runtimeId,
                runtimeApi = parsed.runtimeApi,
                minecraftVersions = parsed.minecraftVersions,
                abis = parsed.abis,
                entrypoints = parsed.entrypoints,
                selectedAbi = parsed.selectedAbi,
                selectedEntry = parsed.selectedEntry,
                entrySha256 = sha256(installedEntry),
                installedDirectory = destination
            )
        } catch (error: Exception) {
            deleteRecursively(stage)
            throw error
        }
    }

    private data class ParsedManifest(
        val id: String,
        val name: String,
        val version: String,
        val author: String?,
        val description: String?,
        val runtimeId: String,
        val runtimeApi: Int,
        val minecraftVersions: List<String>,
        val abis: List<String>,
        val entrypoints: Map<String, String>,
        val selectedAbi: String,
        val selectedEntry: String,
        val entrySha256: String = "",
        val installedDirectory: File = File(".")
    )

    private fun parseManifest(
        json: JSONObject,
        supportedAbis: List<String>,
        expectedRuntimeId: String,
        expectedRuntimeApi: Int,
        root: File
    ): ParsedManifest {
        require(json.optString("format") == "nexus-bdmod") { "Unsupported BDMod format" }
        require(json.optInt("format_version", -1) == 1) { "Unsupported BDMod format version" }

        val id = json.optString("id")
        require(id.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]{2,127}"))) { "Invalid BDMod id" }

        val name = json.optString("name").trim()
        val version = json.optString("version").trim()
        require(name.isNotEmpty() && name.length <= 128) { "Invalid BDMod name" }
        require(version.isNotEmpty() && version.length <= 64) { "Invalid BDMod version" }
        require(json.optString("kind") == "native") { "BDMod v1 currently supports native packages only" }

        val runtime = json.optJSONObject("runtime")
            ?: throw IllegalArgumentException("BDMod runtime declaration is missing")
        val runtimeId = runtime.optString("id")
        val runtimeApi = runtime.optInt("api", -1)
        require(runtimeId == expectedRuntimeId) { "BDMod requires runtime '$runtimeId'" }
        require(runtimeApi == expectedRuntimeApi) { "BDMod requires runtime API $runtimeApi" }

        val abis = json.optJSONArray("abis").toStringList()
        require(abis.isNotEmpty()) { "BDMod has no ABI declarations" }
        val entrypointsJson = json.optJSONObject("entrypoints")
            ?: throw IllegalArgumentException("BDMod entrypoints are missing")
        val entrypoints = LinkedHashMap<String, String>()
        val keys = entrypointsJson.keys()
        while (keys.hasNext()) {
            val abi = keys.next()
            val path = validateArchivePath(entrypointsJson.optString(abi))
            require(abi in abis) { "Entrypoint ABI '$abi' is not declared in abis" }
            require(path.endsWith(".so")) { "Native entrypoint must be a .so file" }
            require(path.startsWith("native/$abi/")) { "Native entrypoint must be stored under native/$abi/" }
            val library = File(root, path)
            require(library.isFile && library.length() > 0) { "Missing native entrypoint for $abi" }
            require(library.canonicalFile.toPath().startsWith(root.canonicalFile.toPath())) {
                "Native entrypoint escapes package directory"
            }
            entrypoints[abi] = path
        }

        val selectedAbi = supportedAbis.firstOrNull { it in abis && entrypoints.containsKey(it) }
            ?: throw IllegalArgumentException("BDMod has no native library for this device")
        val versions = json.optJSONArray("minecraft_versions").toStringList()
        return ParsedManifest(
            id = id,
            name = name,
            version = version,
            author = json.optString("author").takeIf { it.isNotBlank() },
            description = json.optString("description").takeIf { it.isNotBlank() },
            runtimeId = runtimeId,
            runtimeApi = runtimeApi,
            minecraftVersions = versions,
            abis = abis,
            entrypoints = entrypoints,
            selectedAbi = selectedAbi,
            selectedEntry = entrypoints.getValue(selectedAbi)
        )
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return buildList(length()) {
            for (index in 0 until length()) {
                val value = optString(index).trim()
                if (value.isNotEmpty()) add(value)
            }
        }
    }

    private fun validateArchivePath(rawPath: String): String {
        require(rawPath.isNotBlank()) { "Archive contains an empty path" }
        require(!rawPath.startsWith("/") && !rawPath.startsWith("\\")) {
            "Absolute archive paths are not allowed"
        }
        require(!rawPath.contains('\\') && !rawPath.contains('\u0000') && !rawPath.contains(':')) {
            "Invalid archive path: $rawPath"
        }
        val normalized = rawPath.removeSuffix("/")
        val parts = normalized.split('/')
        require(parts.isNotEmpty() && parts.none { it.isBlank() || it == "." || it == ".." }) {
            "Invalid archive path: $rawPath"
        }
        require(normalized.length <= 240) { "Archive path is too long" }
        return normalized
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { stream ->
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun deleteRecursively(file: File) {
        if (file.isDirectory) file.listFiles()?.forEach(::deleteRecursively)
        file.delete()
    }
}
