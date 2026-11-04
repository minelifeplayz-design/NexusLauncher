package com.nexuslauncher

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.StatFs
import org.jsoup.Jsoup
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.regex.Pattern

/**
 * Resolves and downloads a version APK into Nexus app-private storage.
 *
 * APKSum's download pages can change their download-link markup. This resolver
 * deliberately fails closed when it cannot find a direct HTTPS APK URL instead
 * of saving an HTML landing page as an APK.
 */
internal object ApkSumVersionDownloader {
    private const val MAX_APK_BYTES = 1_500L * 1024L * 1024L
    private const val BUFFER_BYTES = 64 * 1024

    data class DownloadedApk(
        val file: File,
        val version: String,
        val bytes: Long,
        val sha256: String
    )

    fun pageUrlFor(version: String): String {
        require(version.matches(Regex("[0-9][A-Za-z0-9._-]{1,40}"))) { "Invalid Minecraft version." }
        return "https://www.apksum.com/download/com.mojang.minecraftpe_${version}_free"
    }

    suspend fun download(
        context: Context,
        version: String,
        pageUrl: String,
        onProgress: (Int) -> Unit
    ): DownloadedApk = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        requireAllowedProviderPage(pageUrl, version)
        val directUrl = resolveDirectApkUrl(pageUrl)
            ?: throw IOException(
                "APKSum did not expose a direct APK link for $version. The provider may require a browser verification step; no file was installed."
            )

        val directory = File(context.filesDir, "apk-installs")
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create Nexus's private APK storage.")
        }
        val finalFile = File(directory, "minecraft-$version.apk")
        val partialFile = File(directory, "minecraft-$version.apk.part")
        partialFile.delete()

        var connection: HttpURLConnection? = null
        try {
            var current = URL(directUrl)
            var redirects = 0
            while (true) {
                require(current.protocol.equals("https", ignoreCase = true)) {
                    "APK download attempted to leave HTTPS."
                }
                connection = (current.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 45_000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", "NexusLauncher/1.0 Android")
                    setRequestProperty("Accept", "application/vnd.android.package-archive, application/octet-stream, */*")
                }
                connection.connect()
                val status = connection.responseCode
                if (status in 300..399) {
                    val location = connection.getHeaderField("Location")
                        ?: throw IOException("Provider redirect had no destination.")
                    connection.disconnect()
                    connection = null
                    if (++redirects > 8) throw IOException("Too many redirects while downloading the APK.")
                    current = URL(current, location)
                    continue
                }
                if (status !in 200..299) {
                    throw IOException("Provider download failed with HTTP $status.")
                }
                break
            }

            val contentType = connection!!.contentType.orEmpty().lowercase(Locale.ROOT)
            val contentLength = connection!!.contentLengthLong
            if (contentLength > MAX_APK_BYTES) throw IOException("APK exceeds the 1.5 GB safety limit.")
            if (contentLength > 0L) {
                val available = StatFs(context.filesDir.absolutePath).availableBytes
                if (available < contentLength + 64L * 1024L * 1024L) {
                    throw IOException("Not enough free storage to download this version safely.")
                }
            }
            if (contentType.contains("text/html") || contentType.contains("application/json")) {
                throw IOException("The provider returned a webpage instead of the APK file.")
            }

            var total = 0L
            val digest = MessageDigest.getInstance("SHA-256")
            connection!!.inputStream.use { input ->
                FileOutputStream(partialFile).buffered(BUFFER_BYTES).use { output ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_APK_BYTES) throw IOException("APK exceeds the 1.5 GB safety limit.")
                        digest.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                        if (contentLength > 0L) {
                            onProgress(((total * 100L) / contentLength).toInt().coerceIn(0, 99))
                        }
                    }
                    output.flush()
                }
            }
            if (total < 1024L * 1024L) throw IOException("Downloaded file is too small to be a Minecraft APK.")
            if (contentLength > 0L && total != contentLength) {
                throw IOException("Download was incomplete ($total of $contentLength bytes).")
            }
            if (!isZipFile(partialFile)) {
                throw IOException("Provider response is not an APK archive. No file was installed.")
            }
            val packageName = readPackageName(context, partialFile)
            if (packageName != "com.mojang.minecraftpe") {
                throw IOException("Downloaded package was '$packageName', not Minecraft Pocket Edition.")
            }
            if (finalFile.exists() && !finalFile.delete()) {
                throw IOException("Could not replace the cached APK for version $version.")
            }
            if (!partialFile.renameTo(finalFile)) {
                throw IOException("Could not save the downloaded APK into Nexus storage.")
            }
            onProgress(100)
            DownloadedApk(finalFile, version, total, digest.digest().joinToString("") { "%02x".format(it) })
        } catch (error: Exception) {
            partialFile.delete()
            throw error
        } finally {
            connection?.disconnect()
        }
    }

    private fun requireAllowedProviderPage(pageUrl: String, version: String) {
        val url = URL(pageUrl)
        require(url.protocol.equals("https", ignoreCase = true)) { "Only HTTPS provider pages are supported." }
        val host = url.host.lowercase(Locale.ROOT)
        require(host == "apksum.com" || host.endsWith(".apksum.com")) {
            "This version entry is not from the configured APKSum provider."
        }
        require(url.path == "/download/com.mojang.minecraftpe_${version}_free") {
            "The provider page does not match the selected Minecraft version."
        }
    }

    private fun resolveDirectApkUrl(pageUrl: String): String? {
        val response = Jsoup.connect(pageUrl)
            .userAgent("Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 Chrome/125 Mobile Safari/537.36")
            .timeout(25_000)
            .followRedirects(true)
            .execute()
        val html = response.body()
        val document = Jsoup.parse(html, response.url().toString())
        val candidates = linkedSetOf<String>()

        val elements = document.select("a[href], [data-href], [data-url], [data-download-url], [data-file-url], [onclick]")
        for (element in elements) {
            for (attribute in listOf("href", "data-href", "data-url", "data-download-url", "data-file-url", "onclick")) {
                val value = element.attr(attribute)
                if (value.isBlank()) continue
                extractUrls(value).forEach { candidates.add(it) }
                if (attribute != "onclick" && looksLikeApkUrl(value)) {
                    candidates.add(URL(response.url(), value).toString())
                }
            }
        }
        document.select("script").forEach { script ->
            val source = script.data().ifBlank { script.html() }
            extractUrls(source).forEach { candidates.add(it) }
        }

        // Some archive revisions define the download endpoint in a same-site
        // JavaScript bundle rather than in the HTML. Inspect a bounded number of
        // provider-owned scripts, but never execute remote JavaScript in Nexus.
        document.select("script[src]").take(12).forEach { script ->
            val scriptUrl = script.absUrl("src")
            val scriptHost = runCatching { URL(scriptUrl).host.lowercase(Locale.ROOT) }.getOrNull()
            if (scriptUrl.startsWith("https://") &&
                (scriptHost == "apksum.com" || scriptHost?.endsWith(".apksum.com") == true)) {
                runCatching {
                    Jsoup.connect(scriptUrl)
                        .userAgent("Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 Chrome/125 Mobile Safari/537.36")
                        .timeout(12_000)
                        .ignoreContentType(true)
                        .execute()
                        .body()
                }.getOrNull()?.let { source ->
                    extractUrls(source).forEach { raw ->
                        candidates.add(runCatching { URL(URL(scriptUrl), raw).toString() }.getOrDefault(raw))
                    }
                }
            }
        }

        return candidates.asSequence()
            .mapNotNull { raw -> normalizeCandidate(raw, response.url()) }
            .firstOrNull { candidate ->
                val url = runCatching { URL(candidate) }.getOrNull() ?: return@firstOrNull false
                val host = url.host.lowercase(Locale.ROOT)
                val path = url.path.lowercase(Locale.ROOT)
                val isProviderHost = host == "apksum.com" || host.endsWith(".apksum.com")
                val looksLikeFile = path.endsWith(".apk") || path.endsWith(".apks") ||
                    path.contains("/download") || path.contains("/download-file") || path.contains("/getapk") ||
                    path.contains("/downloadapk") || path.contains("/file/")
                looksLikeFile && !(isProviderHost && path.startsWith("/download/com.mojang.minecraftpe_"))
            }
    }

    private fun extractUrls(value: String): List<String> {
        val decoded = value
            .replace("\\/", "/")
            .replace("&amp;", "&")
            .replace("\\u0026", "&")
            .replace("\\u003d", "=")
        val matcher = Pattern.compile("""(?i)(https://[^\s"'<>\\]+|//[^\s"'<>\\]+|/[^\s"'<>\\]+)""").matcher(decoded)
        val result = ArrayList<String>()
        while (matcher.find()) {
            val candidate = matcher.group().trimEnd(')', ']', '}', ',', ';', '.')
            if (looksLikeApkUrl(candidate) || candidate.contains("download", ignoreCase = true)) {
                result.add(candidate)
            }
        }
        return result
    }

    private fun looksLikeApkUrl(value: String): Boolean {
        val clean = value.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
        return clean.endsWith(".apk") || clean.endsWith(".apks") ||
            clean.contains("downloadapk") || clean.contains("download-file")
    }

    private fun normalizeCandidate(raw: String, base: URL): String? = runCatching {
        val candidate = URL(base, raw)
        if (!candidate.protocol.equals("https", ignoreCase = true)) return null
        candidate.toString()
    }.getOrNull()

    private fun isZipFile(file: File): Boolean = file.inputStream().use { input ->
        val header = ByteArray(4)
        input.read(header) == 4 && header[0] == 0x50.toByte() &&
            header[1] == 0x4b.toByte() && header[2] in byteArrayOf(0x03, 0x05, 0x07) &&
            header[3] in byteArrayOf(0x04, 0x06, 0x08)
    }

    @Suppress("DEPRECATION")
    private fun readPackageName(context: Context, apk: File): String? {
        val flags = if (Build.VERSION.SDK_INT >= 33) PackageManager.PackageInfoFlags.of(0) else null
        val info = if (Build.VERSION.SDK_INT >= 33) {
            context.packageManager.getPackageArchiveInfo(apk.absolutePath, flags!!)
        } else {
            context.packageManager.getPackageArchiveInfo(apk.absolutePath, 0)
        }
        return info?.packageName
    }
}
