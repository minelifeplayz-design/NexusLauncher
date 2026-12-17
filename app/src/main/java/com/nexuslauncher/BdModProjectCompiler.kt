package com.nexuslauncher

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class BdModBuildResult(
    val output: File,
    val packageName: String,
    val nativeLibraries: Int,
    val jsonDefinitions: Int,
    val sourceFiles: Int
)

/**
 * Validates and packages a BDMod project ZIP.
 *
 * This first on-device compiler stage can package precompiled Android .so files and
 * JSON definitions. C/C++ sources are detected and reported, but are NOT compiled:
 * shipping a complete Android NDK toolchain inside the APK is a separate task.
 */
object BdModProjectCompiler {
    private const val MAX_ARCHIVE_BYTES = 256L * 1024L * 1024L
    private const val MAX_ENTRIES = 5000
    private const val MAX_ENTRY_BYTES = 64L * 1024L * 1024L

    fun build(context: Context, uri: Uri, displayName: String): BdModBuildResult {
        val root = File(context.cacheDir, "bdmod-build-${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            val files = linkedMapOf<String, ByteArray>()
            var total = 0L
            var count = 0
            context.contentResolver.openInputStream(uri)?.use { raw ->
                ZipInputStream(raw).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        count++
                        require(count <= MAX_ENTRIES) { "Project contains too many files." }
                        val path = entry.name.replace('\\', '/')
                        require(!path.startsWith("/") && !path.split('/').any { it == ".." }) {
                            "Unsafe ZIP path detected: $path"
                        }
                        if (!entry.isDirectory) {
                            val buffer = java.io.ByteArrayOutputStream()
                            val chunk = ByteArray(8192)
                            var entryBytes = 0L
                            while (true) {
                                val read = zip.read(chunk)
                                if (read < 0) break
                                entryBytes += read
                                total += read
                                require(entryBytes <= MAX_ENTRY_BYTES && total <= MAX_ARCHIVE_BYTES) {
                                    "Project exceeds the 256 MB safety limit."
                                }
                                buffer.write(chunk, 0, read)
                            }
                            files[path] = buffer.toByteArray()
                        }
                        zip.closeEntry()
                    }
                }
            } ?: error("Android could not open the selected ZIP.")

            val manifestPath = "manifest.json"
            require(files.containsKey(manifestPath)) { "manifest.json must be at the ZIP root." }
            val manifestBytes = files[manifestPath] ?: error("Manifest could not be read.")
            val manifest = JSONObject(manifestBytes.toString(Charsets.UTF_8))
            val id = manifest.optString("id").trim()
            val name = manifest.optString("name").trim()
            val version = manifest.optString("version").trim()
            require(id.matches(Regex("[a-z0-9][a-z0-9._-]{2,127}"))) {
                "Manifest 'id' must be a namespaced lowercase identifier (3–128 characters)."
            }
            require(manifest.optString("format") == "nexus-bdmod") { "Unsupported manifest format. Expected nexus-bdmod." }
            require(manifest.optInt("format_version", -1) == 1) { "Unsupported BDMod format_version. Expected 1." }
            require(name.isNotBlank()) { "Manifest 'name' is required." }
            require(version.isNotBlank()) { "Manifest 'version' is required." }
            val declaredLibraries = mutableSetOf<String>()
            val modules = manifest.optJSONObject("entrypoints")?.optJSONArray("modules")
            if (modules != null) {
                for (i in 0 until modules.length()) {
                    val module = modules.optJSONObject(i) ?: error("Invalid module at index $i.")
                    val libraries = module.optJSONObject("libraries") ?: continue
                    val arm64 = libraries.optString("arm64-v8a")
                    if (arm64.isNotBlank()) declaredLibraries += arm64
                }
            }

            val jsonFiles = files.filterKeys { it.endsWith(".json", true) }
            jsonFiles.forEach { (path, bytes) ->
                try { JSONObject(bytes.toString(Charsets.UTF_8)) }
                catch (_: Exception) {
                    try { org.json.JSONArray(bytes.toString(Charsets.UTF_8)) }
                    catch (_: Exception) { error("Invalid JSON in $path") }
                }
            }

            val native = files.keys.filter { it.endsWith(".so", true) }
            val sources = files.keys.filter {
                it.endsWith(".c", true) || it.endsWith(".cc", true) ||
                    it.endsWith(".cpp", true) || it.endsWith(".cxx", true)
            }
            native.forEach { path ->
                require(path.contains("arm64-v8a")) { "Only arm64-v8a Android libraries are supported: $path" }
                if (declaredLibraries.isNotEmpty()) {
                    require(path in declaredLibraries) { "Native library is not declared by manifest modules: $path" }
                }
            }
            declaredLibraries.forEach { path ->
                require(path in files) { "Manifest references a missing native library: $path" }
            }
            val outputDir = File(context.filesDir, "bdmod-builds").apply { mkdirs() }
            val safeName = displayName.substringBeforeLast(".").replace(Regex("[^A-Za-z0-9._-]"), "_")
                .ifBlank { id.replace('.', '_') }
            val output = File(outputDir, "$safeName.bdmod")
            ZipOutputStream(output.outputStream().buffered()).use { out ->
                files.forEach { (path, bytes) ->
                    out.putNextEntry(ZipEntry(path))
                    out.write(bytes)
                    out.closeEntry()
                }
                val report = JSONObject()
                    .put("compiler", "Nexus BDMod Packager 1")
                    .put("package_id", id)
                    .put("manifest", manifestPath)
                    .put("native_libraries_packaged", native.size)
                    .put("json_files_validated", jsonFiles.size)
                    .put("native_sources_detected", sources.size)
                    .put("native_sources_compiled", false)
                    .put("note", "Prebuilt .so files are packaged as-is. C/C++ source requires an Android NDK build stage.")
                out.putNextEntry(ZipEntry("META-INF/nexus-build-report.json"))
                out.write(report.toString(2).toByteArray(Charsets.UTF_8))
                out.closeEntry()
            }
            return BdModBuildResult(output, name, native.size, jsonFiles.size, sources.size)
        } finally {
            root.deleteRecursively()
        }
    }
}
