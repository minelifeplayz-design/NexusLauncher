package com.nexuslauncher

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val Ink = Color(0xFF0B0C10)
private val Panel = Color(0xFF15171D)
private val PanelRaised = Color(0xFF20232B)
private val Crimson = Color(0xFFE5394F)
private val TextMain = Color(0xFFF5F5F7)
private val TextMuted = Color(0xFF969BA8)
private const val GAME_PACKAGE = "com.mojang.minecraftpe"

private enum class Destination(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Default.Home),
    Versions("Versions", Icons.Default.Layers),
    Mods("BDMods", Icons.Default.Extension),
    Settings("Settings", Icons.Default.Settings)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        setContent { NexusTheme { NexusApp() } }
    }
}

@Composable
private fun NexusTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Crimson,
            onPrimary = Color.White,
            background = Ink,
            onBackground = TextMain,
            surface = Panel,
            onSurface = TextMain,
            secondary = TextMuted
        ),
        content = content
    )
}

@Composable
private fun NexusApp() {
    var destination by remember { mutableStateOf(Destination.Home) }
    BoxWithConstraints(Modifier.fillMaxSize().background(Ink)) {
        val wide = maxWidth >= 680.dp
        Scaffold(
            containerColor = Ink,
            bottomBar = {
                if (!wide) {
                    NavigationBar(containerColor = Panel, tonalElevation = 0.dp) {
                        Destination.entries.forEach { item ->
                            NavigationBarItem(
                                selected = destination == item,
                                onClick = { destination = item },
                                icon = { Icon(item.icon, contentDescription = item.label) },
                                label = { Text(item.label, fontSize = 10.sp) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = Crimson,
                                    selectedTextColor = TextMain,
                                    indicatorColor = Crimson.copy(alpha = .13f),
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted
                                )
                            )
                        }
                    }
                }
            }
        ) { inner ->
            Row(Modifier.fillMaxSize().padding(inner)) {
                if (wide) {
                    NavigationRail(
                        containerColor = Panel,
                        contentColor = TextMuted,
                        header = {
                            Box(
                                Modifier.padding(vertical = 18.dp).size(48.dp)
                                    .clip(RoundedCornerShape(15.dp)).background(Crimson),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("N", fontSize = 27.sp, fontWeight = FontWeight.Black, color = Color.White)
                            }
                        }
                    ) {
                        Spacer(Modifier.height(16.dp))
                        Destination.entries.forEach { item ->
                            NavigationRailItem(
                                selected = destination == item,
                                onClick = { destination = item },
                                icon = { Icon(item.icon, contentDescription = item.label) },
                                label = { Text(item.label, fontSize = 10.sp) },
                                alwaysShowLabel = true,
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = Crimson,
                                    selectedTextColor = TextMain,
                                    indicatorColor = Crimson.copy(alpha = .13f),
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted
                                )
                            )
                        }
                    }
                }
                when (destination) {
                    Destination.Home -> HomeScreen(onVersions = { destination = Destination.Versions }, onMods = { destination = Destination.Mods })
                    Destination.Versions -> VersionsScreen()
                    Destination.Mods -> ModsScreen()
                    Destination.Settings -> SettingsScreen()
                }
            }
        }
    }
}

@Composable
private fun AppPage(content: @Composable ColumnScope.() -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { Column(verticalArrangement = Arrangement.spacedBy(16.dp), content = content) }
    }
}

@Composable
private fun PageHeading(kicker: String, title: String, description: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(kicker.uppercase(), color = Crimson, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
        Text(title, color = TextMain, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold)
        if (description != null) Text(description, color = TextMuted, fontSize = 13.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun PanelCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Panel).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp),
        content = content
    )
}

private fun installedGameVersion(context: Context): String? = runCatching {
    @Suppress("DEPRECATION")
    context.packageManager.getPackageInfo(GAME_PACKAGE, 0).versionName ?: "Installed"
}.getOrNull()

@Composable
private fun HomeScreen(onVersions: () -> Unit, onMods: () -> Unit) {
    val context = LocalContext.current
    var gameVersion by remember { mutableStateOf(installedGameVersion(context)) }
    var message by remember { mutableStateOf<String?>(null) }

    AppPage {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("NEXUS", color = TextMain, fontSize = 19.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
                Text("BEDROCK LAUNCHER", color = TextMuted, fontSize = 10.sp, letterSpacing = 1.5.sp)
            }
            Surface(color = PanelRaised, shape = CircleShape) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(if (gameVersion != null) Color(0xFF5ED69A) else TextMuted))
                    Spacer(Modifier.width(8.dp))
                    Text(if (gameVersion != null) "Minecraft detected" else "Minecraft not detected", color = TextMuted, fontSize = 11.sp)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1.2f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Your game.\nYour versions.\nYour mods.", color = TextMain, fontSize = 31.sp, lineHeight = 35.sp, fontWeight = FontWeight.ExtraBold)
                Text("A clean home for your Minecraft Bedrock setup.", color = TextMuted, fontSize = 13.sp)
                Button(
                    onClick = {
                        val launch = context.packageManager.getLaunchIntentForPackage(GAME_PACKAGE)
                        if (launch != null) {
                            runCatching { context.startActivity(launch) }.onFailure { message = "Could not open Minecraft: ${it.message}" }
                        } else message = "Minecraft is not installed as an Android app on this device."
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Crimson),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 13.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, null)
                    Spacer(Modifier.width(8.dp))
                    Text("PLAY INSTALLED MINECRAFT", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                Text("This opens the official installed app. Imported APKs are stored separately and are not launchable yet.", color = TextMuted, fontSize = 10.sp, lineHeight = 14.sp)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PanelCard {
                    Text("CURRENT INSTALLATION", color = Crimson, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Text(gameVersion?.let { "Minecraft $it" } ?: "No installation found", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text(if (gameVersion != null) "Detected on this device" else "Install Minecraft from Google Play, then refresh.", color = TextMuted, fontSize = 11.sp)
                    OutlinedButton(onClick = { gameVersion = installedGameVersion(context) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(7.dp)); Text("Refresh status")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DashboardTile("Versions", "Import APK files", Icons.Default.Layers, Modifier.weight(1f), onVersions)
                    DashboardTile("BDMods", "Manage mod files", Icons.Default.Extension, Modifier.weight(1f), onMods)
                }
            }
        }
        message?.let { Text(it, color = Crimson, fontSize = 12.sp) }
        Text("NEXUS FOUNDATION  •  VERSION 0.2.0", color = TextMuted, fontSize = 9.sp, letterSpacing = 1.2.sp)
    }
}

@Composable
private fun DashboardTile(title: String, subtitle: String, icon: ImageVector, modifier: Modifier, action: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(15.dp)).background(Panel).clickable(onClick = action).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, null, tint = Crimson, modifier = Modifier.size(22.dp))
        Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text(subtitle, color = TextMuted, fontSize = 10.sp)
    }
}

private fun displayName(context: Context, uri: Uri): String {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment ?: "imported-file"
}

@Composable
private fun VersionsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("Choose an APK you are licensed to use. Nexus will copy it into private storage.") }
    var busy by remember { mutableStateOf(false) }
    var imported by remember { mutableStateOf<List<String>>(File(context.filesDir, "versions").listFiles()?.filter { it.isFile }?.map { it.name } ?: emptyList()) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            status = "Importing APK…"
            scope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        val name = displayName(context, uri)
                        require(name.endsWith(".apk", true)) { "Please select a single .apk file." }
                        val folder = File(context.filesDir, "versions").apply { mkdirs() }
                        val target = File(folder, name.substringBeforeLast(".").replace(Regex("[^A-Za-z0-9._-]"), "_") + ".apk")
                        context.contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use { output -> input.copyTo(output) } }
                            ?: error("Android could not open this file.")
                        @Suppress("DEPRECATION")
                        val info = context.packageManager.getPackageArchiveInfo(target.absolutePath, 0)
                        if (info?.packageName != GAME_PACKAGE) {
                            target.delete()
                            error("This APK does not identify as Minecraft Bedrock.")
                        }
                        target.name
                    }
                }
                busy = false
                result.onSuccess { saved ->
                    imported = File(context.filesDir, "versions").listFiles()?.filter { it.isFile }?.map { it.name } ?: emptyList()
                    status = "Imported $saved successfully. It is stored only; the isolated Minecraft runtime is not implemented yet."
                }.onFailure { status = "Import failed: ${it.message}" }
            }
        }
    }

    AppPage {
        PageHeading("Game library", "Versions", "Keep your own Minecraft APK copies organised in Nexus private storage.")
        PanelCard {
            Text("IMPORT A VERSION", color = Crimson, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            Text("Add a Minecraft APK", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("Select a single APK from your device. Split APK sets and XAPK files are not supported.", color = TextMuted, fontSize = 12.sp)
            Button(onClick = { picker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream", "*/*")) }, enabled = !busy, colors = ButtonDefaults.buttonColors(containerColor = Crimson)) {
                Icon(Icons.Default.FileOpen, null); Spacer(Modifier.width(8.dp)); Text("Choose APK")
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Crimson)
            Text(status, color = TextMuted, fontSize = 11.sp, lineHeight = 16.sp)
        }
        Text("IMPORTED FILES  ·  ${imported.size}", color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
        if (imported.isEmpty()) {
            PanelCard {
                Icon(Icons.Default.Inventory2, null, tint = TextMuted, modifier = Modifier.size(28.dp))
                Text("No versions imported", fontWeight = FontWeight.Bold)
                Text("Your imported APKs will appear here.", color = TextMuted, fontSize = 12.sp)
            }
        } else {
            imported.forEach { file ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(Panel).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Android, null, tint = Crimson)
                    Text(file, Modifier.weight(1f).padding(horizontal = 12.dp), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("STORED", color = TextMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Text("Important: importing an APK does not install it or make it playable. The internal game runtime is a separate development task.", color = TextMuted, fontSize = 11.sp, lineHeight = 16.sp)
    }
}

@Composable
private fun ModsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("BDMod files can be collected here. Game injection and activation are not connected yet.") }
    var busy by remember { mutableStateOf(false) }
    var mods by remember { mutableStateOf<List<String>>(File(context.filesDir, "mods").listFiles()?.filter { it.isFile && it.extension.equals("bdmod", true) }?.map { it.name } ?: emptyList()) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        val name = displayName(context, uri)
                        require(name.endsWith(".bdmod", true)) { "Select a .bdmod package." }
                        val folder = File(context.filesDir, "mods").apply { mkdirs() }
                        val target = File(folder, name.substringBeforeLast(".").replace(Regex("[^A-Za-z0-9._-]"), "_") + ".bdmod")
                        context.contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use { output -> input.copyTo(output) } }
                            ?: error("Android could not open this file.")
                        target.name
                    }
                }
                busy = false
                result.onSuccess {
                    mods = File(context.filesDir, "mods").listFiles()?.filter { it.isFile && it.extension.equals("bdmod", true) }?.map { it.name } ?: emptyList()
                    status = "Stored $it. It is not loaded into Minecraft because the BDMod runtime bridge is not implemented."
                }.onFailure { status = "Import failed: ${it.message}" }
            }
        }
    }

    AppPage {
        PageHeading("Nexus mod system", "BDMods", "Your launcher-level collection of proprietary .bdmod packages.")
        PanelCard {
            Text("PACKAGE LIBRARY", color = Crimson, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            Text("Import a BDMod package", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("Packages are copied into Nexus private storage for organisation. They are not executed or injected into the game.", color = TextMuted, fontSize = 12.sp)
            Button(onClick = { picker.launch(arrayOf("application/octet-stream", "*/*")) }, enabled = !busy, colors = ButtonDefaults.buttonColors(containerColor = Crimson)) {
                Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("Import .bdmod")
            }
            Text(status, color = TextMuted, fontSize = 11.sp, lineHeight = 16.sp)
        }
        Text("YOUR PACKAGES  ·  ${mods.size}", color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
        if (mods.isEmpty()) {
            PanelCard {
                Icon(Icons.Default.Extension, null, tint = TextMuted, modifier = Modifier.size(28.dp))
                Text("Your library is empty", fontWeight = FontWeight.Bold)
                Text("Imported .bdmod packages will be listed here.", color = TextMuted, fontSize = 12.sp)
            }
        } else {
            mods.forEach { mod ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp)).background(Panel).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Extension, null, tint = Crimson)
                    Text(mod, Modifier.weight(1f).padding(horizontal = 12.dp), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("STORED", color = TextMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen() {
    AppPage {
        PageHeading("Application", "Settings", "Basic launcher preferences and build information.")
        PanelCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.ScreenRotation, tint = Crimson, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Landscape layout", fontWeight = FontWeight.SemiBold)
                    Text("Optimised for a wide launcher screen.", color = TextMuted, fontSize = 11.sp)
                }
                Spacer(Modifier.weight(1f))
                Text("ON", color = Crimson, fontWeight = FontWeight.Bold, fontSize = 10.sp)
            }
        }
        PanelCard {
            Text("ABOUT NEXUS", color = Crimson, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            Text("NexusLauncher 0.2.0", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("Android launcher foundation. Installed Minecraft can be opened externally. Imported APKs and BDMods can be stored, but the isolated game runtime and native mod injection are not yet implemented.", color = TextMuted, fontSize = 12.sp, lineHeight = 18.sp)
        }
    }
}
