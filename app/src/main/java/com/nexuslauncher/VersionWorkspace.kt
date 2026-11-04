package com.nexuslauncher

import android.content.Context
import android.content.Intent
import android.app.ActivityManager
import android.os.Build
import android.os.PowerManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun VersionWorkspace(version: String, onBack: () -> Unit, onOpenLibrary: (String) -> Unit) {
    val context = LocalContext.current
    val activityManager = remember { context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager }
    val memoryInfo = remember { ActivityManager.MemoryInfo().also { activityManager.getMemoryInfo(it) } }
    val availableRamGb = memoryInfo.availMem / (1024.0 * 1024.0 * 1024.0)
    val totalRamGb = memoryInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
    val thermalStatus = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            when (power.currentThermalStatus) {
                PowerManager.THERMAL_STATUS_NONE -> "Normal"
                PowerManager.THERMAL_STATUS_LIGHT -> "Slightly warm"
                PowerManager.THERMAL_STATUS_MODERATE -> "Warm · reduce load"
                PowerManager.THERMAL_STATUS_SEVERE -> "Hot · lower load and cool down"
                PowerManager.THERMAL_STATUS_CRITICAL,
                PowerManager.THERMAL_STATUS_EMERGENCY,
                PowerManager.THERMAL_STATUS_SHUTDOWN -> "Critical heat · stop and cool down"
                else -> "Unknown"
            }
        } else "Unavailable on this Android version"
    }
    val recommendedPreset = when {
        thermalStatus.contains("Critical") || thermalStatus.contains("Hot") -> "Battery saver"
        availableRamGb < 1.5 -> "Performance"
        availableRamGb < 3.0 -> "Balanced"
        else -> "Quality"
    }
    val prefs = remember(version) { context.getSharedPreferences("nexus_profile_$version", Context.MODE_PRIVATE) }
    var mode by remember(version) { mutableStateOf(prefs.getString("mode", "traditional") ?: "traditional") }
    var preset by remember(version) { mutableStateOf(prefs.getString("preset", "Balanced") ?: "Balanced") }
    var distance by remember(version) { mutableIntStateOf(prefs.getInt("distance", 8)) }
    var fancy by remember(version) { mutableStateOf(prefs.getBoolean("fancy", true)) }
    var lighting by remember(version) { mutableStateOf(prefs.getBoolean("lighting", true)) }
    var clouds by remember(version) { mutableStateOf(prefs.getBoolean("clouds", true)) }
    var particles by remember(version) { mutableStateOf(prefs.getString("particles", "All") ?: "All") }
    var message by remember(version) { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val folderName = if (mode == "traditional") "traditional-addons" else "bedloader"
    val folder = remember(version, folderName) { File(context.filesDir, "instances/$version/mods/$folderName") }
    var files by remember(version, folderName) { mutableStateOf<List<String>>(folder.listFiles()?.filter { it.isFile }?.map { it.name } ?: emptyList()) }
    val scope = rememberCoroutineScope()
    fun save() {
        prefs.edit().putString("mode", mode).putString("preset", preset).putInt("distance", distance)
            .putBoolean("fancy", fancy).putBoolean("lighting", lighting).putBoolean("clouds", clouds)
            .putString("particles", particles).apply()
    }
    fun applyPreset(value: String) {
        preset = value
        when (value) {
            "Quality" -> { distance = 12; fancy = true; lighting = true; clouds = true; particles = "All" }
            "Balanced" -> { distance = 8; fancy = true; lighting = true; clouds = true; particles = "All" }
            "Performance" -> { distance = 6; fancy = false; lighting = false; clouds = false; particles = "Decreased" }
            "Battery saver" -> { distance = 4; fancy = false; lighting = false; clouds = false; particles = "Minimal" }
        }
        save()
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            message = "Copying into this version's mod folder…"
            scope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        val name = workspaceDisplayName(context, uri)
                        val lower = name.lowercase()
                        val extensions = if (mode == "traditional") listOf(".mcpack", ".mcaddon", ".mcworld", ".zip") else listOf(".bdmod", ".bdres")
                        require(extensions.any { lower.endsWith(it) }) {
                            if (mode == "traditional") "Choose .mcpack, .mcaddon, .mcworld, or .zip." else "Choose .bdmod or .bdres."
                        }
                        check(folder.exists() || folder.mkdirs()) { "Could not create the version mod folder." }
                        val safeName = name.substringAfterLast('/').substringAfterLast('\\')
                        val target = File(folder, safeName)
                        val input = context.contentResolver.openInputStream(uri) ?: error("Cannot read selected file.")
                        input.use { src -> target.outputStream().use { dst -> src.copyTo(dst) } }
                        target.name to target.length()
                    }
                }
                busy = false
                result.onSuccess { (name, byteCount) ->
                    files = folder.listFiles()?.filter { it.isFile }?.map { it.name } ?: emptyList<String>()
                    message = "Stored $name ($byteCount bytes). Files are not automatically activated in Minecraft."
                }.onFailure { message = "Import failed: ${it.message ?: "unknown error"}" }
            }
        }
    }
    val bg = Color(0xFF101114)
    val card = Color(0xFF1A1B20)
    val red = Color(0xFFE54857)
    val muted = Color(0xFF9B9DA6)
    LazyColumn(Modifier.fillMaxSize().background(bg), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "Back") }
                Column {
                    Text("MINECRAFT $version", color = red, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text("Version settings", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
            Text("Independent profile for this version only.", color = muted, fontSize = 13.sp)
        }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(card).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("MOD INSTALLATION", color = red, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                listOf("traditional" to "Traditional Bedrock add-ons", "bedloader" to "Nexus BDMods / BDRes").forEach { option ->
                    Row(Modifier.fillMaxWidth().clickable { mode = option.first; prefs.edit().putString("mode", mode).apply() }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(mode == option.first, onClick = { mode = option.first; prefs.edit().putString("mode", mode).apply() })
                        Text(option.second, color = Color.White, modifier = Modifier.weight(1f))
                    }
                }
                Text("Version-specific path", color = muted, fontSize = 11.sp)
                Text(folder.absolutePath, color = Color.White, fontSize = 11.sp)
                Button(onClick = { onOpenLibrary(mode) }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = red)) {
                    Icon(Icons.Default.Extension, null); Spacer(Modifier.width(8.dp)); Text("Install mods · open library")
                }
                OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth(), enabled = !busy) {
                    Icon(Icons.Default.FolderOpen, null); Spacer(Modifier.width(8.dp)); Text("Import from phone storage")
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = red)
                message?.let { Text(it, color = muted, fontSize = 11.sp) }
                Text("Stored files: ${files.size}", color = muted, fontSize = 12.sp)
                files.take(8).forEach { Text("• $it", color = Color(0xFF66D19E), fontSize = 11.sp) }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(card).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("DEVICE-AWARE OPTIMIZATION", color = red, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                Text("Available RAM: ${String.format(java.util.Locale.US, "%.1f", availableRamGb)} GB of ${String.format(java.util.Locale.US, "%.1f", totalRamGb)} GB", color = Color.White, fontSize = 13.sp)
                Text("Thermal status: $thermalStatus", color = if (thermalStatus.contains("Critical") || thermalStatus.contains("Hot")) Color(0xFFFF8A65) else muted, fontSize = 12.sp)
                Text("Suggested profile: $recommendedPreset", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                OutlinedButton(onClick = { applyPreset(recommendedPreset) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Extension, null); Spacer(Modifier.width(6.dp)); Text("Apply recommended profile")
                }
                Text("This reads Android device memory and thermal status. It does not measure Minecraft FPS or force the game to change settings.", color = muted, fontSize = 11.sp)
            }
        }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(card).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("PERFORMANCE & VISUAL QUALITY", color = red, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                Text("Profiles save per version. They are not applied in-game until a compatible Minecraft runtime/settings bridge exists.", color = muted, fontSize = 12.sp)
                listOf("Quality", "Balanced", "Performance", "Battery saver").forEach { value ->
                    Row(Modifier.fillMaxWidth().clickable { applyPreset(value) }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(preset == value, onClick = { applyPreset(value) })
                        Column(Modifier.weight(1f)) {
                            Text(value, color = Color.White, fontWeight = FontWeight.SemiBold)
                            Text(when(value) {
                                "Quality" -> "More visual detail and longer view distance"
                                "Balanced" -> "Visual quality with moderate load"
                                "Performance" -> "Lower effects and shorter view distance"
                                else -> "Lowest recommended load and battery use"
                            }, color = muted, fontSize = 11.sp)
                        }
                    }
                }
                HorizontalDivider()
                Text("Render distance: $distance chunks", color = Color.White)
                Slider(value = distance.toFloat(), onValueChange = { distance = it.toInt(); preset = "Custom"; save() }, valueRange = 4f..16f, steps = 11)
                WorkspaceSwitch("Fancy graphics", fancy) { fancy = it; preset = "Custom"; save() }
                WorkspaceSwitch("Smooth lighting", lighting) { lighting = it; preset = "Custom"; save() }
                WorkspaceSwitch("Clouds", clouds) { clouds = it; preset = "Custom"; save() }
                Text("Particles", color = Color.White, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("All", "Decreased", "Minimal").forEach { value ->
                        FilterChip(selected = particles == value, onClick = { particles = value; preset = "Custom"; save() }, label = { Text(value) })
                    }
                }
                OutlinedButton(onClick = { applyPreset("Balanced") }, modifier = Modifier.fillMaxWidth()) { Text("Reset to balanced") }
                Button(
                    onClick = {
                        val intent = Intent().apply {
                            setClassName("com.nexuslauncher.client", "org.levimc.launcher.ui.activities.MainActivity")
                            action = "com.nexuslauncher.client.APPLY_OPTIMIZATION_PROFILE"
                            putExtra("minecraftVersion", version)
                            putExtra("viewDistance", distance)
                            putExtra("fancyGraphics", fancy)
                            putExtra("smoothLighting", lighting)
                            putExtra("clouds", clouds)
                            putExtra("particles", particles)
                        }
                        runCatching {
                            context.startActivity(intent)
                            message = "Settings sent to Nexus Bedrock Client. They will be written to the matching Minecraft profile."
                        }.onFailure {
                            message = "Could not open Nexus Bedrock Client. Install the client APK and import this Minecraft version first."
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Apply settings to Minecraft") }
            }
        }
    }
}

@Composable
private fun WorkspaceSwitch(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked, onCheckedChange = change)
    }
}

private fun workspaceDisplayName(context: Context, uri: android.net.Uri): String {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment ?: "selected-file"
}
