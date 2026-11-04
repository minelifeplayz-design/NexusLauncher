package com.nexuslauncher

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Copies the already-installed Play Store Minecraft APK and its split APKs
 * into a private .apks archive. It never invokes Android's package installer.
 * The runtime's normal importer then creates an isolated profile from it.
 */
internal object InstalledMinecraftProfileSource {
    @Suppress("DEPRECATION")
    suspend fun createPrivateApksBundle(context: Context, version: String): File =
        withContext(Dispatchers.IO) {
            val packageInfo = if (Build.VERSION.SDK_INT >= 33) {
                context.packageManager.getPackageInfo(
                    "com.mojang.minecraftpe",
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_ACTIVITIES.toLong())
                )
            } else {
                context.packageManager.getPackageInfo("com.mojang.minecraftpe", PackageManager.GET_ACTIVITIES)
            }
            val appInfo = packageInfo.applicationInfo
                ?: throw IOException("Android did not expose the installed Minecraft application.")
            val baseApk = File(appInfo.sourceDir)
            if (!baseApk.isFile) throw IOException("Could not read the installed Minecraft base APK.")

            val splitApks = appInfo.splitSourceDirs.orEmpty().map(::File).filter { it.isFile }
            val allApks = listOf(baseApk) + splitApks
            require(allApks.size <= 32) { "Minecraft has an unexpected number of split APKs." }

            val directory = File(context.filesDir, "apk-installs")
            if (!directory.exists() && !directory.mkdirs()) {
                throw IOException("Could not create Nexus's private APK storage.")
            }
            val safeVersion = version.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val target = File(directory, "installed-minecraft-$safeVersion.apks")
            val temporary = File(directory, "installed-minecraft-$safeVersion.apks.part")
            temporary.delete()

            try {
                ZipOutputStream(BufferedOutputStream(FileOutputStream(temporary))).use { zip ->
                    allApks.forEachIndexed { index, apk ->
                        val name = if (index == 0) "base.apk" else "splits/split_$index.apk"
                        zip.putNextEntry(ZipEntry(name))
                        apk.inputStream().buffered().use { input -> input.copyTo(zip, 128 * 1024) }
                        zip.closeEntry()
                    }
                }
                if (temporary.length() < baseApk.length()) {
                    throw IOException("The private Minecraft profile bundle is incomplete.")
                }
                if (target.exists() && !target.delete()) {
                    throw IOException("Could not replace the cached installed Minecraft bundle.")
                }
                if (!temporary.renameTo(target)) {
                    throw IOException("Could not save the installed Minecraft profile bundle.")
                }
                target
            } catch (error: Exception) {
                temporary.delete()
                throw error
            }
        }
}
