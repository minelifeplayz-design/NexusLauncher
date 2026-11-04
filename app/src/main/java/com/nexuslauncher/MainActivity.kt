package com.nexuslauncher

import androidx.compose.runtime.key
import androidx.compose.ui.platform.LocalContext
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.provider.Settings
import android.provider.OpenableColumns
import android.os.Build
import android.net.Uri
import android.content.Intent
import android.app.Activity
import android.content.Context
import android.content.ClipData
import androidx.core.content.FileProvider
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.viewinterop.AndroidView
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.DownloadListener
import android.webkit.URLUtil
import android.webkit.CookieManager
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import org.jsoup.Jsoup
import org.levimc.launcher.core.minecraft.MinecraftLauncher
import org.levimc.launcher.core.versions.GameVersion
import org.levimc.launcher.core.versions.VersionManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Bg = Color(0xFF101114)
private val Surface1 = Color(0xFF1A1B20)
private val Surface2 = Color(0xFF24262C)
private val Red = Color(0xFFE54857)
private val Muted = Color(0xFF9B9DA6)
private const val MINECRAFT_PACKAGE = "com.mojang.minecraftpe"
private const val NEXUS_RUNTIME_PACKAGE = "com.nexuslauncher"
private const val NEXUS_IMPORT_ACTION = "com.nexuslauncher.IMPORT_MINECRAFT_APK"
private const val NEXUS_BDMOD_IMPORT_ACTION = "com.nexuslauncher.IMPORT_BDMOD"
private const val NEXUS_RUNTIME_MAIN_ACTIVITY = "org.levimc.launcher.ui.activities.MainActivity"
private const val LEGACY_APK_ARCHIVE_URL = "https://www.apksum.com/app/minecraft/com.mojang.minecraftpe"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { NexusTheme { NexusApp() } }
    }
}

@Composable
private fun NexusTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme(
        primary = Red, onPrimary = Color.White, background = Bg,
        onBackground = Color(0xFFF4F4F5), surface = Surface1,
        onSurface = Color(0xFFF4F4F5), secondary = Muted
    ), content = content)
}

private enum class Tab(val title: String) { Home("Home"), Versions("Versions"), Mods("Mods"), Builder("Build"), Settings("Settings") }

@Composable
private fun NexusApp() {
    val context = LocalContext.current
    val launchMinecraft: () -> Unit = {
        if (!AndroidInstalledMinecraftBridge.launch(context)) {
            Toast.makeText(context, "Minecraft is not installed or its launch activity is unavailable.", Toast.LENGTH_LONG).show()
        }
    }
    var tab by remember { mutableStateOf(Tab.Home) }
    var modTargetVersion by remember { mutableStateOf<String?>(null) }
    var modTargetMode by remember { mutableStateOf("traditional") }
    val viewProfiles: () -> Unit = { tab = Tab.Versions }
    Scaffold(containerColor = Bg, bottomBar = {
        NavigationBar(containerColor = Color(0xFF17181C), tonalElevation = 0.dp) {
            Tab.entries.forEach { item ->
                val icon = when(item) {
                    Tab.Home -> Icons.Default.Home
                    Tab.Versions -> Icons.Default.Layers
                    Tab.Mods -> Icons.Default.Extension
                    Tab.Builder -> Icons.Default.Build
                    Tab.Settings -> Icons.Default.Settings
                }
                NavigationBarItem(selected = tab == item, onClick = { tab = item },
                    icon = { Icon(icon, item.title) }, label = { Text(item.title, fontSize = 11.sp) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Red, selectedTextColor = Color.White,
                        indicatorColor = Red.copy(alpha = .15f),
                        unselectedIconColor = Muted, unselectedTextColor = Muted
                    ))
            }
        }
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when(tab) {
                Tab.Home -> HomeScreen({ tab = Tab.Versions }, { tab = Tab.Mods }, launchMinecraft, viewProfiles)
                Tab.Versions -> VersionsScreen(onOpenModLibrary = { version, mode ->
                    modTargetVersion = version
                    modTargetMode = mode
                    tab = Tab.Mods
                })
                Tab.Mods -> ModsScreen(targetVersion = modTargetVersion, targetMode = modTargetMode, onBack = { tab = Tab.Home })
                Tab.Builder -> BuilderScreen()
                Tab.Settings -> SettingsScreen()
            }
        }
    }
}

@Composable
private fun Page(content: @Composable ColumnScope.() -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        item { Column(verticalArrangement = Arrangement.spacedBy(18.dp), content = content) }
    }
}

@Composable
private fun Header(subtitle: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(Red), contentAlignment = Alignment.Center) {
            Text("N", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black)
        }
        Column(Modifier.weight(1f)) {
            Text("NEXUS", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
            Text(subtitle, color = Muted, fontSize = 12.sp)
        }
        Box(Modifier.size(40.dp).clip(CircleShape).background(Surface2), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Person, contentDescription = "Profile", tint = Muted)
        }
    }
}

@Composable
private fun Title(text: String) { Text(text, fontSize = 28.sp, fontWeight = FontWeight.Bold) }

@Composable
private fun HomeScreen(
    versions: () -> Unit,
    mods: () -> Unit,
    launchMinecraft: () -> Unit,
    viewProfiles: () -> Unit
) {
    val context = LocalContext.current
    val minecraftInstalled = getInstalledMinecraftVersion(context) != null
    Page {
        Header("Minecraft Bedrock launcher")
        Text("Welcome back.", fontSize = 29.sp, fontWeight = FontWeight.Bold)
        Text("Manage Minecraft versions and community content.", color = Muted, fontSize = 14.sp)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Surface1).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("CURRENT INSTALLATION", color = Muted, fontSize = 10.sp, letterSpacing = 1.3.sp, fontWeight = FontWeight.Bold)
            Text("Version manager", fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Text("Import Minecraft builds into named, isolated game profiles. The Bedrock runtime handles the game files and launch process.", color = Muted, fontSize = 12.sp)
            Button(onClick = versions, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(13.dp), colors = ButtonDefaults.buttonColors(containerColor = Red)) {
                Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("Manage versions", fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = viewProfiles,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(13.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Red)
            ) {
                Icon(Icons.Default.SportsEsports, null); Spacer(Modifier.width(8.dp))
                Text("View isolated profiles", fontWeight = FontWeight.Bold)
            }
            if (minecraftInstalled) {
                OutlinedButton(
                    onClick = launchMinecraft,
                    modifier = Modifier.fillMaxWidth().height(42.dp),
                    shape = RoundedCornerShape(13.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(8.dp)); Text("Launch system Minecraft directly")
                }
            } else {
                Text("Install a licensed Minecraft copy from Google Play to clone it into an isolated profile or use the official app directly.", color = Muted, fontSize = 11.sp)
            }
            Text("Minecraft keeps its normal touch-screen controls.", color = Muted, fontSize = 11.sp)
        }
        Text("Explore Nexus", fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Explore("BDMods", "Community gameplay mods", Icons.Default.Extension, Modifier.weight(1f), mods)
            Explore("BDRes", "Visuals and resources", Icons.Default.Palette, Modifier.weight(1f), mods)
        }
        Text("Quick access", fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Quick(Icons.Default.Layers, "Version manager", "Manage installations", versions)
        Quick(Icons.Default.CloudDownload, "Community library", "Discover BDMods and BDRes", mods)
        Text("NEXUS LAUNCHER  •  EARLY DEVELOPMENT", color = Muted, fontSize = 10.sp, letterSpacing = 1.sp)
    }
}

@Composable
private fun Explore(title: String, desc: String, icon: ImageVector, modifier: Modifier, action: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(Surface1).clickable { action() }.padding(15.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(Red.copy(alpha = .12f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Red)
        }
        Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text(desc, color = Muted, fontSize = 11.sp, minLines = 2)
    }
}

@Composable
private fun Quick(icon: ImageVector, title: String, desc: String, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(Surface1).clickable { action() }.padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Surface2), contentAlignment = Alignment.Center) { Icon(icon, null, tint = Red) }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(desc, color = Muted, fontSize = 12.sp)
        }
        Icon(Icons.Default.ChevronRight, null, tint = Muted)
    }
}

private fun getInstalledMinecraftVersion(context: Context): String? {
    return runCatching {
        context.packageManager.getPackageInfo(MINECRAFT_PACKAGE, 0).versionName ?: "Installed"
    }.getOrNull()
}

private fun getDisplayName(context: Context, uri: Uri): String {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment ?: "selected-file"
}

private data class BedrockVersionEntry(
    val version: String,
    val channel: String,
    val releaseDate: String,
    val note: String,
    val downloadUrl: String = LEGACY_APK_ARCHIVE_URL
)

private suspend fun fetchBedrockVersionCatalogue(): List<BedrockVersionEntry> = withContext(Dispatchers.IO) {
    val document = Jsoup.connect(LEGACY_APK_ARCHIVE_URL)
        .userAgent("Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 Chrome/125 Mobile Safari/537.36")
        .timeout(15_000)
        .get()
    val result = linkedMapOf<String, BedrockVersionEntry>()
    val pattern = Regex("""/download/com\.mojang\.minecraftpe_([0-9][A-Za-z0-9._-]*)_free(?:[?#].*)?$""")
    for (link in document.select("a[href*=\"/download/com.mojang.minecraftpe_\"]")) {
        val href = link.absUrl("href")
        val match = pattern.find(href) ?: continue
        val version = match.groupValues[1]
        // APKSum's main Minecraft history is the release channel. Do not infer
        // Preview from the last numeric component; retail releases also end in .20 or .28.
        val preview = false
        result.putIfAbsent(
            version,
            BedrockVersionEntry(
                version = version,
                channel = if (preview) "Preview" else "Release",
                releaseDate = "APKSum archive",
                note = if (preview) "Preview build" else "Version download page",
                downloadUrl = href
            )
        )
    }
    result.values.sortedWith { left, right -> compareBedrockVersions(right.version, left.version) }
}

private fun compareBedrockVersions(left: String, right: String): Int {
    val a = left.split('.').map { it.toIntOrNull() ?: 0 }
    val b = right.split('.').map { it.toIntOrNull() ?: 0 }
    for (i in 0 until maxOf(a.size, b.size)) {
        val av = a.getOrElse(i) { 0 }
        val bv = b.getOrElse(i) { 0 }
        if (av != bv) return av.compareTo(bv)
    }
    return 0
}

private val bedrockVersionCatalogue = listOf(
    BedrockVersionEntry("1.26.60.30", "Release", "APKSum archive", "Latest listed release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.26.60.30_free"),
    BedrockVersionEntry("1.26.60.28", "Release", "APKSum archive", "Recent release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.26.60.28_free"),
    BedrockVersionEntry("1.26.60.24", "Release", "APKSum archive", "Recent release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.26.60.24_free"),
    BedrockVersionEntry("1.26.52.3", "Release", "APKSum archive", "Older release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.26.52.3_free"),
    BedrockVersionEntry("1.26.45.1", "Release", "APKSum archive", "Older release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.26.45.1_free"),
    BedrockVersionEntry("1.26.44.3", "Release", "APKSum archive", "Older release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.26.44.3_free"),
    BedrockVersionEntry("1.26.40.5", "Release", "APKSum archive", "Older release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.26.40.5_free"),
    BedrockVersionEntry("1.26.33.1", "Release", "APKSum archive", "Older release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.26.33.1_free"),
    BedrockVersionEntry("1.26.32.2", "Release", "APKSum archive", "Older release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.26.32.2_free"),
    BedrockVersionEntry("1.26.31.1", "Release", "APKSum archive", "Older release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.26.31.1_free"),
    BedrockVersionEntry("1.26.30.5", "Release", "APKSum archive", "Older release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.26.30.5_free"),
    BedrockVersionEntry("1.26.23.1", "Release", "APKSum archive", "Older release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.26.23.1_free"),
    BedrockVersionEntry("1.26.22.1", "Release", "APKSum archive", "Older release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.26.22.1_free"),
    BedrockVersionEntry("1.26.21.1", "Release", "APKSum archive", "Older release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.26.21.1_free"),
    BedrockVersionEntry("1.26.20.4", "Release", "APKSum archive", "Older release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.26.20.4_free"),
    BedrockVersionEntry("1.26.10.4", "Release", "APKSum archive", "Older release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.26.10.4_free"),
    BedrockVersionEntry("1.26.2.1", "Release", "APKSum archive", "Older release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.26.2.1_free"),
    BedrockVersionEntry("1.26.1.1", "Release", "APKSum archive", "Older release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.26.1.1_free"),
    BedrockVersionEntry("1.26.0.2", "Release", "APKSum archive", "Older release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.26.0.2_free"),
    BedrockVersionEntry("1.21.132.1", "Release", "APKSum archive", "Legacy release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.21.132.1_free"),
    BedrockVersionEntry("1.21.131.1", "Release", "APKSum archive", "Legacy release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.21.131.1_free"),
    BedrockVersionEntry("1.21.130.3", "Release", "APKSum archive", "Legacy release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.21.130.3_free"),
    BedrockVersionEntry("1.21.124.2", "Release", "APKSum archive", "Legacy release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.21.124.2_free"),
    BedrockVersionEntry("1.21.121.1", "Release", "APKSum archive", "Legacy release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.21.121.1_free"),
    BedrockVersionEntry("1.21.120.4", "Release", "APKSum archive", "Legacy release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.21.120.4_free"),
    BedrockVersionEntry("1.21.114.1", "Release", "APKSum archive", "Legacy release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.21.114.1_free"),
    BedrockVersionEntry("1.21.100.21", "Preview", "APKSum archive", "Preview build", "https://www.apksum.com/download/com.mojang.minecraftpe_1.21.100.21_free"),
    BedrockVersionEntry("1.21.90.28", "Preview", "APKSum archive", "Preview build", "https://www.apksum.com/download/com.mojang.minecraftpe_1.21.90.28_free"),
    BedrockVersionEntry("1.21.90.21", "Preview", "APKSum archive", "Preview build", "https://www.apksum.com/download/com.mojang.minecraftpe_1.21.90.21_free"),
    BedrockVersionEntry("1.21.80.27", "Preview", "APKSum archive", "Preview build", "https://www.apksum.com/download/com.mojang.minecraftpe_1.21.80.27_free"),
    BedrockVersionEntry("1.21.80.21", "Preview", "APKSum archive", "Preview build", "https://www.apksum.com/download/com.mojang.minecraftpe_1.21.80.21_free"),
    BedrockVersionEntry("1.21.80.3", "Release", "APKSum archive", "Legacy release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.21.80.3_free"),
    BedrockVersionEntry("1.21.71.01", "Release", "APKSum archive", "Legacy release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.21.71.01_free"),
    BedrockVersionEntry("1.21.0.26", "Preview", "APKSum archive", "Preview build", "https://www.apksum.com/download/com.mojang.minecraftpe_1.21.0.26_free"),
    BedrockVersionEntry("1.21.0.21", "Preview", "APKSum archive", "Preview build", "https://www.apksum.com/download/com.mojang.minecraftpe_1.21.0.21_free"),
    BedrockVersionEntry("1.18.32.02", "Release", "APKSum archive", "Legacy release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.18.32.02_free"),
    BedrockVersionEntry("1.17.41.01", "Release", "APKSum archive", "Legacy release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.17.41.01_free"),
    BedrockVersionEntry("1.16.221.01", "Release", "APKSum archive", "Legacy release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.16.221.01_free"),
    BedrockVersionEntry("1.16.210.05", "Release", "APKSum archive", "Legacy release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.16.210.05_free"),
    BedrockVersionEntry("1.16.201.02", "Release", "APKSum archive", "Legacy release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.16.201.02_free"),
    BedrockVersionEntry("1.16.100.04", "Release", "APKSum archive", "Legacy release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.16.100.04_free"),
    BedrockVersionEntry("1.16.40.02", "Release", "APKSum archive", "Legacy release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.16.40.02_free"),
    BedrockVersionEntry("1.16.20.03", "Release", "APKSum archive", "Legacy release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.16.20.03_free"),
    BedrockVersionEntry("1.16.0.02", "Release", "APKSum archive", "Legacy release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.16.0.02_free"),
    BedrockVersionEntry("1.14.60.05", "Release", "APKSum archive", "Legacy release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.14.60.05_free"),
    BedrockVersionEntry("1.14.30.02", "Release", "APKSum archive", "Legacy release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.14.30.02_free"),
    BedrockVersionEntry("1.13.0.34", "Release", "APKSum archive", "Legacy release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.13.0.34_free"),
    BedrockVersionEntry("1.12.1.1", "Release", "APKSum archive", "Legacy release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.12.1.1_free"),
    BedrockVersionEntry("1.11.4.2", "Release", "APKSum archive", "Legacy release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.11.4.2_free"),
    BedrockVersionEntry("1.10.0.7", "Release", "APKSum archive", "Legacy release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.10.0.7_free"),
    BedrockVersionEntry("1.9.0.15", "Release", "APKSum archive", "Legacy release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.9.0.15_free"),
    BedrockVersionEntry("1.8.0.24", "Release", "APKSum archive", "Legacy release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.8.0.24_free"),
    BedrockVersionEntry("1.7.0.13", "Release", "APKSum archive", "Legacy release", "https://www.apksum.com/download/com.mojang.minecraftpe_1.7.0.13_free")
)

private const val VERSION_ARCHIVE_URL = "https://play.google.com/store/apps/details?id=com.mojang.minecraftpe"
private const val OFFICIAL_RELEASE_NOTES_URL = "https://feedback.minecraft.net/hc/en-us/sections/360001186971"


@Composable
private fun VersionsScreen(onOpenModLibrary: (String, String) -> Unit) {
    val context = LocalContext.current
    var settingsVersion by remember { mutableStateOf<String?>(null) }
    var installedVersion by remember { mutableStateOf(getInstalledMinecraftVersion(context)) }
    var channel by remember { mutableStateOf("Release") }
    var catalogue by remember { mutableStateOf(bedrockVersionCatalogue) }
    var providerStatus by remember { mutableStateOf("Loading live version sources…") }
    var profiles by remember { mutableStateOf<List<GameVersion>>(emptyList()) }
    val lifecycleOwner = LocalLifecycleOwner.current

    fun refreshProfiles() {
        VersionManager.initializeAsync(context) { manager ->
            Handler(Looper.getMainLooper()).post {
                profiles = manager.getCustomVersions().toList()
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshProfiles()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        refreshProfiles()
        runCatching { fetchBedrockVersionCatalogue() }
            .onSuccess { live ->
                if (live.isNotEmpty()) {
                    catalogue = live
                    providerStatus = "Live catalogue · ${live.size} version download pages from APKSum"
                } else {
                    providerStatus = "Showing cached versions; provider returned no compatible entries."
                }
            }
            .onFailure {
                providerStatus = "Offline: showing cached versions. Open the archive to check availability."
            }
    }
    val scope = rememberCoroutineScope()
    var importMessage by remember { mutableStateOf<String?>(null) }
    var launchInfo by remember { mutableStateOf<String?>(null) }
    var downloadingVersion by remember { mutableStateOf<String?>(null) }
    var downloadProgress by remember { mutableIntStateOf(0) }

    fun importDownloadedApk(version: String, apk: File, isApks: Boolean = false) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        val intent = Intent(NEXUS_IMPORT_ACTION).apply {
            setClassName(context.packageName, NEXUS_RUNTIME_MAIN_ACTIVITY)
            setDataAndType(uri, if (isApks) "application/octet-stream" else "application/vnd.android.package-archive")
            putExtra("nexusRequestedVersion", version)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        context.startActivity(intent)
        importMessage = "Minecraft $version is stored privately in Nexus. Choose a profile name in the runtime importer; it will not be installed as a separate Android app."
    }

    fun cloneInstalledMinecraft() {
        val version = installedVersion ?: run {
            importMessage = "No installed Minecraft copy was found to clone."
            return
        }
        if (downloadingVersion != null) return
        scope.launch {
            downloadingVersion = "installed:$version"
            importMessage = "Copying the installed Minecraft APK and split files into Nexus storage…"
            try {
                val bundle = InstalledMinecraftProfileSource.createPrivateApksBundle(context, version)
                importDownloadedApk(version, bundle, isApks = true)
            } catch (error: Exception) {
                importMessage = "Could not clone installed Minecraft: ${error.message ?: "unknown error"}"
            } finally {
                downloadingVersion = null
            }
        }
    }

    fun installVersion(entry: BedrockVersionEntry) {
        if (downloadingVersion != null) return
        scope.launch {
            downloadingVersion = entry.version
            downloadProgress = 0
            importMessage = "Preparing Minecraft ${entry.version}…"
            try {
                val downloaded = ApkSumVersionDownloader.download(
                    context = context,
                    version = entry.version,
                    pageUrl = entry.downloadUrl,
                    onProgress = { progress ->
                        Handler(Looper.getMainLooper()).post { downloadProgress = progress }
                    }
                )
                importMessage = "Download complete (${downloaded.bytes / (1024 * 1024)} MB). Opening the isolated-profile importer…"
                importDownloadedApk(entry.version, downloaded.file)
            } catch (error: Exception) {
                val reason = error.message ?: "provider error"
                importMessage = "Could not auto-download Minecraft ${entry.version}: $reason. If the provider requires browser verification, download it from the page that opens and use the single Import APK option above."
                if (reason.contains("direct APK link", ignoreCase = true) ||
                    reason.contains("verification", ignoreCase = true) ||
                    reason.contains("webpage instead of the APK", ignoreCase = true)) {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(entry.downloadUrl)))
                    }
                }
            } finally {
                downloadingVersion = null
                downloadProgress = 0
            }
        }
    }

    fun playProfile(profile: GameVersion) {
        val activity = context as? Activity
        if (activity == null) {
            launchInfo = "Could not access the Android activity to launch Minecraft."
            return
        }
        val manager = VersionManager.get(context)
        val selected = manager.getCustomVersions().firstOrNull { it.directoryName == profile.directoryName }
        if (selected == null) {
            launchInfo = "That profile is no longer available. Refreshing the profile list…"
            refreshProfiles()
            return
        }
        manager.selectVersion(selected)
        launchInfo = "Starting Minecraft ${selected.versionCode}…"
        MinecraftLauncher(activity).launch(Intent(), selected, object : MinecraftLauncher.LaunchCallback {
            override fun onLaunchStarted() {
                Handler(Looper.getMainLooper()).post {
                    launchInfo = "Launching Minecraft ${selected.versionCode} in its isolated profile."
                }
            }

            override fun onLaunchFailed(error: Exception) {
                Handler(Looper.getMainLooper()).post {
                    launchInfo = "Could not launch Minecraft ${selected.versionCode}: ${error.message ?: error.javaClass.simpleName}"
                }
            }
        })
    }

    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                val displayName = getDisplayName(context, uri)
                require(displayName.endsWith(".apk", true) || displayName.endsWith(".apks", true)) {
                    "Choose a Minecraft .apk or .apks package."
                }
                val importIntent = Intent(NEXUS_IMPORT_ACTION).apply {
                    setClassName(NEXUS_RUNTIME_PACKAGE, NEXUS_RUNTIME_MAIN_ACTIVITY)
                    setDataAndType(
                        uri,
                        if (displayName.endsWith(".apks", true)) "application/octet-stream"
                        else "application/vnd.android.package-archive"
                    )
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                context.startActivity(importIntent)
                importMessage = "Sent $displayName to Nexus runtime. In the runtime importer, choose a unique profile ID. Import the same build again with a different ID to keep another isolated copy."
            }.onFailure { error ->
                importMessage = "Could not open the Bedrock runtime import flow: ${error.message ?: "unknown error"}. Check that the embedded runtime is available in this Nexus build."
            }
        }
    }

    if (settingsVersion != null) {
        VersionWorkspace(
            version = settingsVersion!!,
            onBack = { settingsVersion = null },
            onOpenLibrary = { mode -> onOpenModLibrary(settingsVersion!!, mode) }
        )
        return
    }

    val entries = when (channel) {
        "Release" -> catalogue.filter { it.channel == "Release" }
        "Preview" -> catalogue.filter { it.channel == "Preview" }
        else -> catalogue
    }

    Page {
        Header("Minecraft Pocket Edition")
        Title("Version manager")
        Text("Use Nexus for version sources, isolated game profiles, BedLoader mods, and launching the embedded Bedrock runtime.", color = Muted, fontSize = 14.sp, lineHeight = 19.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    apkPicker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream", "*/*"))
                },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.FolderOpen, null); Spacer(Modifier.width(6.dp)); Text("Import APK")
            }
            OutlinedButton(
                onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(LEGACY_APK_ARCHIVE_URL))) }
                        .onFailure { importMessage = "Could not open the third-party APK archive." }
                },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.History, null); Spacer(Modifier.width(6.dp)); Text("Version archive")
            }
        }
        if (installedVersion != null) {
            OutlinedButton(
                onClick = { cloneInstalledMinecraft() },
                enabled = downloadingVersion == null,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (downloadingVersion == "installed:$installedVersion") {
                    CircularProgressIndicator(modifier = Modifier.size(17.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(7.dp))
                    Text("Copying installed Minecraft…")
                } else {
                    Icon(Icons.Default.ContentCopy, null)
                    Spacer(Modifier.width(7.dp))
                    Text("Create isolated profile from installed Minecraft")
                }
            }
        }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Surface1).padding(15.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("YOUR ISOLATED PROFILES", color = Red, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                    Text("${profiles.size} profile(s) stored inside Nexus", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
                IconButton(onClick = { refreshProfiles() }) { Icon(Icons.Default.Refresh, "Refresh profiles", tint = Muted) }
            }
            if (profiles.isEmpty()) {
                Text("No profiles yet. Tap Install version, clone your installed Minecraft, or use the one Import APK option above.", color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
            } else {
                profiles.forEach { profile ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Surface2).padding(11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(profile.displayName?.takeIf { it.isNotBlank() } ?: "Minecraft ${profile.versionCode}", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text("Version ${profile.versionCode} · ID ${profile.directoryName}", color = Muted, fontSize = 10.sp)
                            if (profile.needsRepair) Text("Needs repair", color = Red, fontSize = 10.sp)
                        }
                        Button(onClick = {
                            if (profile.needsRepair) {
                                (context as? Activity)?.let { VersionManager.attemptRepairLibs(it, profile) }
                            } else {
                                playProfile(profile)
                            }
                        }) {
                            Icon(if (profile.needsRepair) Icons.Default.Build else Icons.Default.PlayArrow, null)
                            Spacer(Modifier.width(4.dp))
                            Text(if (profile.needsRepair) "Repair" else "Play")
                        }
                    }
                }
            }
        }
        Text(
            "Third-party archive; Nexus cannot certify its files. Imported builds are checked by the embedded runtime against the installed Play Store Minecraft signing-certificate lineage. Builds before 1.21.80 are experimental.",
            color = Muted, fontSize = 11.sp, lineHeight = 16.sp
        )

        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Surface1).padding(17.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("CURRENT SYSTEM INSTALLATION", fontSize = 10.sp, color = Red, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            if (installedVersion != null) {
                Text("Minecraft $installedVersion", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFF66D19E)))
                    Spacer(Modifier.width(7.dp))
                    Text("Installed separately by Android", color = Color(0xFF66D19E), fontSize = 12.sp)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = {
                        val intent = context.packageManager.getLaunchIntentForPackage(MINECRAFT_PACKAGE)
                        if (intent != null) context.startActivity(intent) else launchInfo = "Minecraft's system launch activity was not found."
                    }) { Icon(Icons.Default.PlayArrow, null); Text("Launch") }
                }
                HorizontalDivider(color = Surface2)
                Text("This system-installed copy is separate from Nexus managed profiles. Use Nexus runtime for named instances, isolated worlds, settings, and native mod loading.", color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
            } else {
                Text("No system installation detected", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text("Import APK or APKS files through Nexus runtime to create runnable named profiles.", color = Muted, fontSize = 12.sp)
            }
            OutlinedButton(onClick = { installedVersion = getInstalledMinecraftVersion(context) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(7.dp)); Text("Refresh system status")
            }
        }

        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Surface1).padding(15.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Text("VERSION CATALOGUE", color = Red, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
            Text("${entries.size} catalogue entries", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(providerStatus, color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                listOf("Release", "Preview", "All").forEach { filter ->
                    FilterChip(
                        selected = channel == filter,
                        onClick = { channel = filter },
                        label = { Text(filter) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Red.copy(alpha = .18f), selectedLabelColor = Color.White)
                    )
                }
            }
            Text("Tap Install version to download into Nexus storage and create an isolated runtime profile. Use the single Import APK option for builds that are missing from this catalogue. Provider availability and compatibility vary by build.", color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
        }

        entries.forEach { entry ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Surface1).padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(entry.version, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Button(
                    onClick = { installVersion(entry) },
                    enabled = downloadingVersion == null,
                    shape = RoundedCornerShape(9.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Red)
                ) {
                    if (downloadingVersion == entry.version) {
                        CircularProgressIndicator(
                            progress = downloadProgress / 100f,
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (downloadProgress > 0) "$"+"{downloadProgress}%" else "…")
                    } else {
                        Text("DOWNLOAD", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ModsScreen(targetVersion: String?, targetMode: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val bdmodEngine = remember(context) { BdModEngine(File(context.filesDir, "bdmods")) }
    var installedMods by remember { mutableStateOf(bdmodEngine.installedMods().map { it.descriptor.name + " " + it.descriptor.version }) }
    var engineMessage by remember { mutableStateOf("BDMod engine ready") }
    var showEngineTools by remember { mutableStateOf(false) }
    var activeWebView by remember { mutableStateOf<WebView?>(null) }
    val installBdModPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                val displayName = getDisplayName(context, uri)
                require(displayName.endsWith(".bdmod", ignoreCase = true)) {
                    "Choose a Nexus .bdmod package."
                }
                val intent = Intent(NEXUS_BDMOD_IMPORT_ACTION).apply {
                    setClassName(NEXUS_RUNTIME_PACKAGE, NEXUS_RUNTIME_MAIN_ACTIVITY)
                    setDataAndType(uri, "application/octet-stream")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                context.startActivity(intent)
                engineMessage = "Sent $displayName to the Bedrock runtime. Select the target Minecraft profile there and approve the native-code permission. The installed native module loads at the next game launch."
            }.onFailure { error ->
                engineMessage = "Could not open the Bedrock runtime mod installer: ${error.message ?: "unknown error"}"
            }
        }
    }
    val importBdModPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val outcome = runCatching {
                    withContext(Dispatchers.IO) {
                        val temp = File.createTempFile("nexus-import-", ".bdmod", context.cacheDir)
                        try {
                            val input = context.contentResolver.openInputStream(uri)
                                ?: throw IllegalArgumentException("Cannot read selected file.")
                            input.use { stream -> temp.outputStream().buffered().use { output -> stream.copyTo(output) } }
                            bdmodEngine.install(temp)
                        } finally {
                            temp.delete()
                        }
                    }
                }
                outcome.onSuccess { mod ->
                    installedMods = bdmodEngine.installedMods().map { it.descriptor.name + " " + it.descriptor.version }
                    engineMessage = "Loaded " + mod.descriptor.id + ": " + mod.loadedScripts.size + " script(s), " +
                        mod.content.all().size + " content definition(s), " + mod.dimensions.size + " dimension(s)."
                }.onFailure { error ->
                    engineMessage = "Import failed: " + (error.message ?: "invalid BDMod")
                }
            }
        }
    }
    var source by remember(targetVersion, targetMode) { mutableStateOf(if (targetVersion != null && targetMode == "traditional") "CurseForge" else "Nexus Website") }
    val pageUrl = if (source == "CurseForge") {
        "https://www.curseforge.com/minecraft-bedrock"
    } else {
        "https://green-mode-8e0a.nexus-launcher.workers.dev"
    }

    Column(Modifier.fillMaxSize().background(Bg)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                val webView = activeWebView
                if (webView?.canGoBack() == true) webView.goBack() else onBack()
            }) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") }
            Column(Modifier.weight(1f)) {
                Text("MOD LIBRARY", color = Red, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                Text("Choose a source", fontSize = 19.sp, fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = { showEngineTools = !showEngineTools }) {
                Icon(Icons.Default.Extension, contentDescription = "BDMod tools", tint = Muted)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("CurseForge", "Nexus Website").forEach { item ->
                FilterChip(
                    selected = source == item,
                    onClick = { source = item },
                    modifier = Modifier.weight(1f),
                    label = { Text(item, maxLines = 1) },
                    leadingIcon = {
                        Icon(if (item == "CurseForge") Icons.Default.Public else Icons.Default.Language, null, modifier = Modifier.size(17.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Red.copy(alpha = .18f),
                        selectedLabelColor = Color.White,
                        selectedLeadingIconColor = Red
                    )
                )
            }
        }
        Text(
            if (source == "CurseForge") "Traditional Bedrock add-ons" else "Nexus BDMods and BDRes",
            color = Muted,
            fontSize = 11.sp,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 8.dp)
        )
        if (targetVersion != null) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp)).background(Surface1).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("INSTALL TARGET · MINECRAFT $targetVersion", color = Red, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text("The version workspace keeps traditional add-ons and Bed Loader packages in separate folders. Import downloaded files from that version's settings screen.", color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
            }
        }
        if (showEngineTools) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(12.dp)).background(Surface1).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("BDMOD ENGINE", color = Red, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        Text(if (installedMods.isEmpty()) "No local inspection installs" else installedMods.joinToString(", "), color = Color.White, fontSize = 12.sp, maxLines = 2)
                    }
                    Button(onClick = { importBdModPicker.launch(arrayOf("*/*")) }) {
                        Text("Inspect locally")
                    }
                }
                OutlinedButton(
                    onClick = { installBdModPicker.launch(arrayOf("application/octet-stream", "*/*")) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Extension, null); Spacer(Modifier.width(7.dp)); Text("Install native gameplay module in Bedrock runtime")
                }
                Text(
                    "Live gameplay loading currently requires a compiled native module for the device ABI and Minecraft version. The client asks for permission before loading native code. Script-only, data-only and shader declarations are not yet live gameplay features.",
                    color = Muted, fontSize = 10.sp, lineHeight = 14.sp
                )
                Text(engineMessage, color = Muted, fontSize = 10.sp, lineHeight = 14.sp)
            }
            }
        key(source) {
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f),
                factory = { viewContext ->
                    WebView(viewContext).apply {
                        activeWebView = this
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        webViewClient = WebViewClient()
                        setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                            val version = targetVersion
                            if (version == null) {
                                Toast.makeText(viewContext, "Open a version's settings first so Nexus knows where to store this mod.", Toast.LENGTH_LONG).show()
                            } else if (!url.startsWith("https://", ignoreCase = true)) {
                                Toast.makeText(viewContext, "Only secure HTTPS downloads are allowed.", Toast.LENGTH_LONG).show()
                            } else {
                                val traditional = source == "CurseForge"
                                val folderName = if (traditional) "traditional-addons" else "bedloader"
                                val allowedExtensions = if (traditional) listOf(".mcpack", ".mcaddon", ".mcworld", ".zip") else listOf(".bdmod", ".bdres")
                                val guessedName = URLUtil.guessFileName(url, contentDisposition, mimeType)
                                if (allowedExtensions.none { guessedName.lowercase().endsWith(it) }) {
                                    Toast.makeText(viewContext, "Unsupported file type for this library.", Toast.LENGTH_LONG).show()
                                } else {
                                    Thread {
                                        val result = runCatching {
                                            val connection = java.net.URL(url).openConnection()
                                            connection.connectTimeout = 15000
                                            connection.readTimeout = 30000
                                            connection.setRequestProperty("User-Agent", userAgent)
                                            CookieManager.getInstance().getCookie(url)?.let { connection.setRequestProperty("Cookie", it) }
                                            connection.connect()
                                            require(connection.url.protocol.equals("https", ignoreCase = true)) { "Download redirected away from HTTPS." }
                                            val maxBytes = 250L * 1024L * 1024L
                                            require(connection.contentLengthLong <= maxBytes || connection.contentLengthLong < 0) { "File exceeds the 250 MB safety limit." }
                                            val directory = java.io.File(viewContext.filesDir, "instances/$version/mods/$folderName")
                                            check(directory.exists() || directory.mkdirs()) { "Could not create the version mod folder." }
                                            val safeName = guessedName.substringAfterLast('/').substringAfterLast('\\').replace(Regex("[^A-Za-z0-9._ -]"), "_")
                                            require(allowedExtensions.any { safeName.lowercase().endsWith(it) }) { "Unsupported filename." }
                                            val destination = java.io.File(directory, safeName)
                                            var total = 0L
                                            connection.getInputStream().use { input ->
                                                destination.outputStream().use { output ->
                                                    val buffer = ByteArray(64 * 1024)
                                                    while (true) {
                                                        val count = input.read(buffer)
                                                        if (count < 0) break
                                                        total += count
                                                        require(total <= maxBytes) { "File exceeds the 250 MB safety limit." }
                                                        output.write(buffer, 0, count)
                                                    }
                                                }
                                            }
                                            destination.name
                                        }
                                        Handler(Looper.getMainLooper()).post {
                                            result.onSuccess { name ->
                                                Toast.makeText(viewContext, "Saved $name to Minecraft $version's $folderName folder.", Toast.LENGTH_LONG).show()
                                            }.onFailure { error ->
                                                val failure = error.message ?: "unknown error"
                                                Toast.makeText(viewContext, "Download failed: $failure", Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    }.start()
                                }
                            }
                        }
                        tag = pageUrl
                        loadUrl(pageUrl)
                    }
                },
                update = { webView ->
                    if (webView.tag != pageUrl) {
                        webView.tag = pageUrl
                        webView.loadUrl(pageUrl)
                    }
                }
            )
        }
    }
}




@Composable
private fun BuilderScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var projectRoot by remember { mutableStateOf<File?>(null) }
    var sourceProjectUri by remember { mutableStateOf<Uri?>(null) }
    var projectSummary by remember { mutableStateOf<BdModProjectCompiler.ProjectSummary?>(null) }
    var buildReport by remember { mutableStateOf<BdModProjectCompiler.BuildReport?>(null) }
    var pendingExport by remember { mutableStateOf<File?>(null) }
    var pendingSourceExport by remember { mutableStateOf<File?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Create a starter project or import a folder from your file manager.") }

    val importProject = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                status = "Importing project folder…"
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        val target = File(context.filesDir, "bdmod-projects/import-" + System.currentTimeMillis())
                        BdModProjectCompiler.importProjectTree(context, uri, target)
                        target to BdModProjectCompiler.inspectProject(target)
                    }
                }
                result.onSuccess { (root, summary) ->
                    runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                    sourceProjectUri = uri
                    projectRoot = root
                    projectSummary = summary
                    buildReport = null
                    status = "Project imported into Nexus's private workspace."
                }.onFailure { error ->
                    status = error.message ?: "Project import failed."
                }
                busy = false
            }
        }
    }

    val exportPackage = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.nexus.bdmod")
    ) { uri ->
        val artifact = pendingExport
        if (uri != null && artifact != null && artifact.isFile) {
            scope.launch {
                busy = true
                status = "Exporting .bdmod package…"
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        val output = context.contentResolver.openOutputStream(uri, "w")
                            ?: error("Android could not open the selected export destination.")
                        output.use { destination ->
                            artifact.inputStream().use { source -> source.copyTo(destination) }
                        }
                    }
                }
                status = if (result.isSuccess) "Export complete: " + artifact.name
                    else result.exceptionOrNull()?.message ?: "Export failed."
                busy = false
            }
        }
    }

    val exportSourceProject = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        val archive = pendingSourceExport
        if (uri != null && archive != null && archive.isFile) {
            scope.launch {
                busy = true
                status = "Exporting editable project source…"
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        val output = context.contentResolver.openOutputStream(uri, "w")
                            ?: error("Android could not open the selected export destination.")
                        output.use { destination ->
                            archive.inputStream().use { source -> source.copyTo(destination) }
                        }
                    }
                }
                status = if (result.isSuccess) "Editable source ZIP exported."
                    else result.exceptionOrNull()?.message ?: "Source export failed."
                busy = false
            }
        }
    }

    Page {
        Header("Create mods anywhere")
        Title("Mod Builder")
        Text(
            "Build a unified .bdmod directly on your phone. Projects are ordinary folders: export a starter source ZIP or import an existing folder, edit with any file manager or code editor, then build here.",
            color = Muted, fontSize = 13.sp, lineHeight = 19.sp
        )
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Surface1).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("PROJECT WORKSPACE", color = Red, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            Button(
                onClick = {
                    scope.launch {
                        busy = true
                        status = "Creating starter project…"
                        val result = runCatching {
                            withContext(Dispatchers.IO) {
                                val parent = File(context.filesDir, "bdmod-projects")
                                check(parent.isDirectory || parent.mkdirs()) { "Could not create project workspace." }
                                val root = BdModProjectCompiler.createStarterProject(parent)
                                root to BdModProjectCompiler.inspectProject(root)
                            }
                        }
                        result.onSuccess { (root, summary) ->
                            sourceProjectUri = null
                            projectRoot = root
                            projectSummary = summary
                            buildReport = null
                            status = "Starter project created. Export its editable ZIP to move it into shared storage and edit it with your file manager or code editor."
                        }.onFailure { error -> status = error.message ?: "Could not create project." }
                        busy = false
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Red)
            ) {
                Icon(Icons.Default.CreateNewFolder, null); Spacer(Modifier.width(8.dp)); Text("Create starter project")
            }
            OutlinedButton(
                onClick = { importProject.launch(null) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.FolderOpen, null); Spacer(Modifier.width(8.dp)); Text("Import project folder")
            }
            Text(
                "Import copies the selected folder into Nexus's private workspace. Nexus refreshes from that same folder each time you build, so edits made with your phone's file manager or code editor are included.",
                color = Muted, fontSize = 11.sp, lineHeight = 16.sp
            )
        }

        projectSummary?.let { summary ->
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Surface1).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("CURRENT PROJECT", color = Red, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text(summary.name, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text(summary.id + "  •  v" + summary.version, color = Muted, fontSize = 11.sp)
                Text(summary.description, color = Muted, fontSize = 12.sp)
                Text(summary.fileCount.toString() + " files  •  " + (summary.totalBytes / 1024L) + " KB", color = Muted, fontSize = 11.sp)
                Text("Detected languages", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                summary.languages.forEach { language ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(language.language.displayName + "  ·  " + language.fileCount + " file(s)", modifier = Modifier.weight(1f), fontSize = 12.sp)
                        Text(
                            when (language.disposition) {
                                BdModProjectCompiler.BuildDisposition.INCLUDED_AS_SOURCE -> "SOURCE"
                                BdModProjectCompiler.BuildDisposition.COMPILER_ADAPTER_USED -> "TOOLCHAIN"
                                BdModProjectCompiler.BuildDisposition.TOOLCHAIN_MISSING -> "NEEDS TOOLCHAIN"
                            },
                            color = if (language.disposition == BdModProjectCompiler.BuildDisposition.TOOLCHAIN_MISSING) Red else Muted,
                            fontSize = 9.sp, fontWeight = FontWeight.Bold
                        )
                    }
                }
                OutlinedButton(
                    onClick = {
                        val root = projectRoot
                        if (root != null) {
                            val selectedTree = sourceProjectUri
                            scope.launch {
                                busy = true
                                status = "Preparing editable source ZIP…"
                                val result = runCatching {
                                    withContext(Dispatchers.IO) {
                                        val sourceRoot = if (selectedTree != null) {
                                            BdModProjectCompiler.importProjectTree(context, selectedTree, root)
                                        } else root
                                        val archive = File(context.filesDir, "bdmod-builds/" + summary.id + "-source.zip")
                                        BdModProjectCompiler.exportSourceProject(sourceRoot, archive)
                                    }
                                }
                                result.onSuccess { archive ->
                                    pendingSourceExport = archive
                                    status = "Editable project archive is ready to export."
                                    exportSourceProject.launch(summary.name.replace(Regex("[^A-Za-z0-9._-]"), "_") + "-source.zip")
                                }.onFailure { error ->
                                    status = error.message ?: "Could not export source project."
                                }
                                busy = false
                            }
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.FolderOpen, null); Spacer(Modifier.width(8.dp)); Text("Export editable project ZIP")
                }

                Button(
                    onClick = {
                        val root = projectRoot
                        if (root != null) {
                        scope.launch {
                            busy = true
                            status = "Building and validating .bdmod…"
                            val selectedTree = sourceProjectUri
                            val result = runCatching {
                                withContext(Dispatchers.IO) {
                                    val buildRoot = if (selectedTree != null) {
                                        BdModProjectCompiler.importProjectTree(context, selectedTree, root)
                                    } else root
                                    val freshSummary = BdModProjectCompiler.inspectProject(buildRoot)
                                    val outputDirectory = File(context.filesDir, "bdmod-builds")
                                    check(outputDirectory.isDirectory || outputDirectory.mkdirs())
                                    val safeId = freshSummary.id.replace(Regex("[^A-Za-z0-9._-]"), "_")
                                    val safeVersion = freshSummary.version.replace(Regex("[^A-Za-z0-9._-]"), "_")
                                    val report = BdModProjectCompiler.build(
                                        buildRoot,
                                        File(outputDirectory, safeId + "-" + safeVersion + ".bdmod"),
                                        context
                                    )
                                    freshSummary to report
                                }
                            }
                            result.onSuccess { (freshSummary, report) ->
                                projectSummary = freshSummary
                                buildReport = report
                                status = "Build succeeded. The .bdmod archive passed package validation."
                            }.onFailure { error ->
                                status = error.message ?: "Build failed."
                                buildReport = null
                            }
                            busy = false
                        }
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Red)
                ) {
                    Icon(Icons.Default.Build, null); Spacer(Modifier.width(8.dp)); Text("Build and validate .bdmod")
                }
            }
        }

        buildReport?.let { report ->
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Surface1).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("BUILD OUTPUT", color = Color(0xFF66D19E), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Text(report.artifact.name, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(
                    report.fileCount.toString() + " packaged files  •  " +
                        (report.artifact.length() / 1024L) + " KB  •  SHA-256 " + report.sha256.take(16) + "…",
                    color = Muted, fontSize = 10.sp
                )
                report.languages.forEach { language ->
                    val state = when (language.disposition) {
                        BdModProjectCompiler.BuildDisposition.INCLUDED_AS_SOURCE -> "Included as source"
                        BdModProjectCompiler.BuildDisposition.COMPILER_ADAPTER_USED -> "Compiler adapter used"
                        BdModProjectCompiler.BuildDisposition.TOOLCHAIN_MISSING -> "Compiler not installed"
                    }
                    Text(language.language.displayName + ": " + state, color = Muted, fontSize = 11.sp)
                }
                report.warnings.forEach { warning ->
                    Text("⚠ " + warning, color = Red, fontSize = 11.sp, lineHeight = 16.sp)
                }
                OutlinedButton(
                    onClick = {
                        pendingExport = report.artifact
                        exportPackage.launch(report.artifact.name)
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.FileDownload, null); Spacer(Modifier.width(8.dp)); Text("Export .bdmod")
                }
            }
        }

        Text(
            status,
            color = if (status.contains("failed", true) || status.contains("missing", true)) Red else Muted,
            fontSize = 12.sp, lineHeight = 17.sp
        )
        Text("LANGUAGE TOOLCHAINS", color = Red, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
        Text(
            "The package builder can bundle JavaScript, GLSL, JSON and other project sources. TypeScript, Java, Kotlin, C/C++, C# and Rust require compatible compiler adapters. No native compiler is claimed as bundled in this launcher build; missing toolchains are reported instead of pretending source was compiled.",
            color = Muted, fontSize = 11.sp, lineHeight = 16.sp
        )
        Text(
            "Precompiled native modules can be packaged when nexus.json declares native.code and maps each shared library to a supported ABI. The Nexus runtime asks for permission and installs the selected module into a game profile; compatible modules load on the next launch. This builder does not include an on-device NDK/Clang compiler, so native source must be compiled separately with the pinned client SDK. JavaScript game-event bridging, live data registries and shader rendering remain separate runtime integrations.",
            color = Muted, fontSize = 11.sp, lineHeight = 16.sp
        )
    }
}

@Composable
private fun SettingsScreen() {
    val context = LocalContext.current
    val appVersion = remember(context) {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            .getOrNull() ?: "unknown"
    }
    val capabilities = remember { AndroidInstalledMinecraftBridge.capabilities(context) }
    val modules = remember { NexusFeatureRegistry.all() }
    Page {
        Header("Personalize your launcher")
        Title("Settings")
        Text("Configure how Nexus will work.", color = Muted, fontSize = 14.sp)
        Text("GENERAL", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
        SettingInfo(Icons.Default.DarkMode, "Appearance", "Dark charcoal theme is active in this build.")
        Text("GAME EXTENSION API  ·  v$NEXUS_GAME_EXTENSION_API", color = Red, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
        Text(
            "Feature modules can be added through NexusFeatureRegistry. Each module declares the game capabilities it needs; Nexus keeps it unavailable until a compatible runtime actually supplies them.",
            color = Muted, fontSize = 12.sp, lineHeight = 17.sp
        )
        modules.forEach { module ->
            val missing = module.descriptor.requiredCapabilities - capabilities
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Surface1).padding(15.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(module.descriptor.name, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    Text(
                        if (missing.isEmpty()) "READY" else "WAITING FOR RUNTIME",
                        color = if (missing.isEmpty()) Color(0xFF66D19E) else Muted,
                        fontSize = 9.sp, fontWeight = FontWeight.Bold
                    )
                }
                Text(module.descriptor.description, color = Muted, fontSize = 12.sp, lineHeight = 16.sp)
                if (missing.isNotEmpty()) {
                    Text("Needs: ${missing.joinToString { it.name.lowercase().replace('_', ' ') }}", color = Red, fontSize = 10.sp)
                }
            }
        }
        Text(
            "Nexus BDMods can define custom dimensions and advanced danger profiles. In-game activation, environment changes and hazards remain unavailable until a compatible runtime adapter reports support.",
            color = Muted, fontSize = 11.sp, lineHeight = 16.sp
        )
        Text("ACCOUNT", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
        SettingInfo(Icons.Default.Person, "Nexus account", "No account is connected in this offline launcher build.")
        Text("ABOUT", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
        SettingInfo(Icons.Default.Info, "Version", "$appVersion · Android companion build")
        Text("Graphics presets can be applied to the matching imported profile through Nexus runtime. Minecraft may need a restart to pick up changed options.", color = Muted, fontSize = 11.sp)
    }
}

@Composable
private fun SettingInfo(icon: ImageVector, title: String, description: String) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(Surface1).padding(15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Surface2),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = Red)
        }
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(description, color = Muted, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}

@Composable
private fun Placeholder(icon: ImageVector, title: String, body: String) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Surface1).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, tint = Red, modifier = Modifier.size(30.dp))
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(body, color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
        Text("NOT CONNECTED YET", color = Red, fontSize = 10.sp, letterSpacing = 1.1.sp, fontWeight = FontWeight.Bold)
    }
}
