package com.nexuslauncher

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.levimc.launcher.core.minecraft.MinecraftLauncher
import org.levimc.launcher.core.versions.GameVersion
import org.levimc.launcher.core.versions.VersionManager
import org.levimc.launcher.util.LauncherStorage
import java.io.File
import java.util.UUID
import java.util.zip.ZipFile

@Composable
internal fun RuntimeVersionsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Import a single ARM64 Minecraft Bedrock APK.") }
    val activeProfileId = LauncherProfileStore.active(context).id
    fun activeVersions() = VersionManager.get(context).customVersions.filter { it.directoryName.startsWith("nexus_${activeProfileId}_") }
    var versions by remember { mutableStateOf(activeVersions()) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            status = "Validating APK…"
            scope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        val temp = File(context.cacheDir, "nexus-import-${UUID.randomUUID()}.apk")
                        try {
                            context.contentResolver.openInputStream(uri)?.use { input ->
                                temp.outputStream().use { output -> input.copyTo(output) }
                            } ?: error("Android could not read the selected APK.")
                            @Suppress("DEPRECATION")
                            val info = context.packageManager.getPackageArchiveInfo(temp.absolutePath, 0)
                                ?: error("The selected file is not a valid APK.")
                            require(info.packageName == "com.mojang.minecraftpe") {
                                "The selected APK is not Minecraft Bedrock."
                            }
                            require(ZipFile(temp).use {
                                it.getEntry("lib/arm64-v8a/libminecraftpe.so") != null
                            }) {
                                "This APK does not contain the ARM64 Minecraft library. Split APK sets are not supported yet."
                            }
                            val profileId = LauncherProfileStore.active(context).id
                            val versionId = "nexus_${profileId}_${UUID.randomUUID().toString().replace("-", "").take(8)}"
                            val versionDir = LauncherStorage.getVersionDir(context, versionId)
                            check(versionDir.mkdirs() || versionDir.isDirectory) {
                                "Could not create the isolated version directory."
                            }
                            val apk = File(versionDir, "base.apk.levi")
                            try {
                                temp.inputStream().use { input ->
                                    apk.outputStream().use { output -> input.copyTo(output) }
                                }
                            } catch (error: Exception) {
                                versionDir.deleteRecursively()
                                throw error
                            }
                            GameVersion(
                                versionId,
                                "Minecraft Bedrock",
                                info.versionName ?: "unknown",
                                versionDir,
                                false,
                                "com.mojang.minecraftpe",
                                "arm64-v8a"
                            )
                        } finally {
                            temp.delete()
                        }
                    }
                }
                result.onSuccess { version ->
                    status = "Extracting native libraries…"
                    VersionManager.get(context).repairLibsAsync(
                        version,
                        object : VersionManager.LibsRepairCallback {
                            override fun onRepairStarted() {}
                            override fun onRepairProgress(progress: Int) {
                                Handler(Looper.getMainLooper()).post {
                                    status = "Preparing game files: $progress%"
                                }
                            }
                            override fun onRepairCompleted(success: Boolean) {
                                Handler(Looper.getMainLooper()).post {
                                    busy = false
                                    versions = activeVersions()
                                    if (!success) discardImportedVersion(context, version)
                                    versions = activeVersions()
                                    status = if (success) {
                                        "${version.versionCode} is prepared and ready to launch."
                                    } else {
                                        "Minecraft version preparation failed; incomplete files were removed."
                                    }
                                }
                            }
                            override fun onRepairFailed(e: Exception) {
                                discardImportedVersion(context, version)
                                Handler(Looper.getMainLooper()).post {
                                    busy = false
                                    versions = activeVersions()
                                    status = "Preparation failed: ${e.message ?: e.javaClass.simpleName}"
                                }
                            }
                        }
                    )
                }.onFailure {
                    busy = false
                    status = "Import failed: ${it.message ?: it.javaClass.simpleName}"
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(Color(0xFF0B0C10)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("GAME LIBRARY", color = Color(0xFFE5394F))
            Text("Versions", color = Color.White)
            Text("Import a single compatible ARM64 Minecraft Bedrock APK.", color = Color.LightGray)
            Button(
                onClick = { picker.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
                enabled = !busy
            ) { Text("Import Minecraft APK") }
            if (busy) LinearProgressIndicator()
            Text(status, color = Color.LightGray)
        }
        items(versions, key = { it.directoryName }) { version ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text(version.displayName, color = Color.White)
                    Text(version.versionCode, color = Color.LightGray)
                }
                Button(
                    onClick = { VersionManager.get(context).selectVersion(version); MinecraftLauncher(context as Activity).launch(Intent(), version) },
                    enabled = !busy
                ) { Text("PLAY") }
            }
        }
    }
}


private fun discardImportedVersion(context: Context, version: GameVersion) {
    version.versionDir?.deleteRecursively()
    MinecraftLauncher.getRuntimeLibDir(context, version.directoryName).deleteRecursively()
    VersionManager.get(context).reload()
}
