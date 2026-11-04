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
private const val NEXUS_RUNTIME_PACKAGE = "com.nexuslauncher.client"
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
    val launchBedrockClient: () -> Unit = {
        val intent = context.packageManager.getLaunchIntentForPackage(NEXUS_RUNTIME_PACKAGE)
        if (intent != null) {
            runCatching { context.startActivity(intent) }
                .onFailure { Toast.makeText(context, "Could not open the Nexus Bedrock Client.", Toast.LENGTH_LONG).show() }
        } else {
            Toast.makeText(
                context,
                "Install the separate Nexus Bedrock Client APK to use managed Minecraft versions.",
                Toast.LENGTH_LONG
            ).show()
        }
    }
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
                Tab.Home -> HomeScreen({ tab = Tab.Versions }, { tab = Tab.Mods }, launchMinecraft, launchBedrockClient)
                Tab.Versions -> VersionsScreen(onOpenModLibrary = { version, mode ->
                    modTargetVersion = version
                    modTargetMode = mode
                    tab = Tab.Mods
                })
                Tab.Mods -> ModsScreen(targetVersion = modTargetVersion, targetMode = modTargetMode)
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
    launchBedrockClient: () -> Unit
) {
    val context = LocalContext.current
    val minecraftInstalled = getInstalledMinecraftVersion(context) != null
    val runtimeInstalled = remember {
        runCatching { context.packageManager.getPackageInfo(NEXUS_RUNTIME_PACKAGE, 0) }.isSuccess
    }
    Page {
        Header("Minecraft Bedrock companion")
        Text("Welcome back.", fontSize = 29.sp, fontWeight = FontWeight.Bold)
        Text("Manage Minecraft versions and community content.", color = Muted, fontSize = 14.sp)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Surface1).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("CURRENT INSTALLATION", color = Muted, fontSize = 10.sp, letterSpacing = 1.3.sp, fontWeight = FontWeight.Bold)
            Text("Version manager", fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Text("Import a Minecraft APK and let Android handle installation.", color = Muted, fontSize = 12.sp)
            Button(onClick = versions, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(13.dp), colors = ButtonDefaults.buttonColors(containerColor = Red)) {
                Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("Manage versions", fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = launchBedrockClient,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(13.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Red)
            ) {
                Icon(Icons.Default.SportsEsports, null); Spacer(Modifier.width(8.dp))
                Text(if (runtimeInstalled) "Open Nexus Bedrock Client" else "Install Bedrock Client APK", fontWeight = FontWeight.Bold)
            }
            if (!runtimeInstalled) {
                Text("The Bedrock Client is a separate APK containing the real multi-version game runtime. Install it once, then open it here.", color = Muted, fontSize = 11.sp)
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
                Text("Install a licensed Minecraft copy from Google Play to enable the Bedrock Client runtime.", color = Muted, fontSize = 11.sp)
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

private const val MAX_IMPORTED_APK_BYTES = 500L * 1024L * 1024L

/**
 * Hands an imported APK to Android's package installer. Nexus never attempts to
 * execute an APK from its private files directory.
 */
private fun installImportedApk(context: Context, version: String): String {
    val source = java.io.File(context.filesDir, "instances/$version/base.apk")
    require(source.isFile && source.length() > 0L) { "No imported APK exists for Minecraft $version." }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        !context.packageManager.canRequestPackageInstalls()
    ) {
        val settingsIntent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        )
        context.startActivity(settingsIntent)
        return "Allow Nexus to install apps on the next screen, return here, then tap Install APK again."
    }

    val installDirectory = java.io.File(context.cacheDir, "apk-installs")
    check(installDirectory.exists() || installDirectory.mkdirs()) {
        "Could not prepare the Android installer handoff."
    }
    val safeVersion = version.replace(Regex("[^A-Za-z0-9._-]"), "_")
    val installerCopy = java.io.File(installDirectory, "minecraft-$safeVersion.apk")
    source.inputStream().use { input ->
        installerCopy.outputStream().use { output ->
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                require(total <= MAX_IMPORTED_APK_BYTES) { "APK exceeds the 500 MB safety limit." }
                output.write(buffer, 0, count)
            }
        }
    }

    val contentUri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        installerCopy
    )
    val installIntent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(contentUri, "application/vnd.android.package-archive")
        clipData = ClipData.newUri(context.contentResolver, "Minecraft APK", contentUri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(installIntent)
    return "Android's package installer has opened. Review the package and confirm installation there. Installing the same package may replace/update the existing Minecraft app; it does not create a second side-by-side copy."
}


private data class BedrockVersionEntry(
    val version: String,
    val channel: String,
    val releaseDate: String,
    val note: String
)

private val bedrockVersionCatalogue = listOf(
    BedrockVersionEntry("26.60", "Release", "23 Oct 2026", "Latest stable listing"),
    BedrockVersionEntry("26.70.21", "Preview", "20 Oct 2026", "Preview build"),
    BedrockVersionEntry("26.70.20", "Preview", "13 Oct 2026", "Preview build"),
    BedrockVersionEntry("26.52", "Release", "25 Sep 2026", "Stable release"),
    BedrockVersionEntry("26.51", "Release", "15 Sep 2026", "Stable release"),
    BedrockVersionEntry("26.50", "Release", "15 Sep 2026", "Stable release"),
    BedrockVersionEntry("26.40", "Release", "4 Aug 2026", "Stable release"),
    BedrockVersionEntry("26.30", "Release", "16 Jun 2026", "Stable release"),
    BedrockVersionEntry("26.20", "Release", "5 May 2026", "Stable release"),
    BedrockVersionEntry("26.10", "Release", "24 Mar 2026", "Stable release"),
    BedrockVersionEntry("26.0", "Release", "10 Feb 2026", "Stable release"),
    BedrockVersionEntry("1.21.130", "Release", "Dec 2025", "Older release branch"),
    BedrockVersionEntry("1.21.124", "Release", "Nov 2025", "Older release branch"),
    BedrockVersionEntry("1.21.120", "Release", "Oct 2025", "Older release branch"),
    BedrockVersionEntry("1.21.114", "Release", "Oct 2025", "Older release branch"),
    BedrockVersionEntry("1.21.100", "Release", "Sep 2025", "Older release branch"),
    BedrockVersionEntry("1.21.93", "Release", "Jun 2025", "Older release branch"),
    BedrockVersionEntry("1.21.90", "Release", "Jun 2025", "Older release branch"),
    BedrockVersionEntry("1.21.80", "Release", "May 2025", "Older release branch"),
    BedrockVersionEntry("1.20.80", "Release", "Apr 2024", "Legacy release"),
    BedrockVersionEntry("1.19.60", "Release", "Feb 2023", "Legacy release"),
    BedrockVersionEntry("1.18.32", "Release", "Legacy", "Legacy release"),
    BedrockVersionEntry("1.17.41", "Release", "Legacy", "Legacy release"),
    BedrockVersionEntry("1.16.221", "Release", "Legacy", "Legacy release"),
    BedrockVersionEntry("1.16.201", "Release", "Legacy", "Legacy release"),
    BedrockVersionEntry("1.16.40", "Release", "Legacy", "Legacy release"),
    BedrockVersionEntry("1.14.60", "Release", "Legacy", "Legacy release"),
    BedrockVersionEntry("1.12.1", "Release", "Legacy", "Legacy release"),
    BedrockVersionEntry("1.11.4", "Release", "Legacy", "Legacy release"),
    BedrockVersionEntry("1.10.0", "Release", "Legacy", "Legacy release"),
    BedrockVersionEntry("1.9.0", "Release", "Legacy", "Legacy release"),
    BedrockVersionEntry("1.8.0", "Release", "Legacy", "Legacy release"),
    BedrockVersionEntry("1.7.0", "Release", "Legacy", "Legacy release"),
    BedrockVersionEntry("1.2.0", "Release", "Legacy", "Legacy release"),
    BedrockVersionEntry("1.0.0", "Release", "Legacy", "Legacy release")
)

private const val VERSION_ARCHIVE_URL = "https://play.google.com/store/apps/details?id=com.mojang.minecraftpe"
private const val OFFICIAL_RELEASE_NOTES_URL = "https://feedback.minecraft.net/hc/en-us/sections/360001186971"

private fun sha256Of(file: java.io.File): String {
    val digest = java.security.MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

@Composable
private fun VersionsScreen(onOpenModLibrary: (String, String) -> Unit) {
    val context = LocalContext.current
    var settingsVersion by remember { mutableStateOf<String?>(null) }
    val preferences = remember { context.getSharedPreferences("nexus_version_settings", Context.MODE_PRIVATE) }
    var installedVersion by remember { mutableStateOf(getInstalledMinecraftVersion(context)) }
    var channel by remember { mutableStateOf("Release") }
    var selectedVersion by remember { mutableStateOf(bedrockVersionCatalogue.first()) }
    var importMessage by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    var launchInfo by remember { mutableStateOf<String?>(null) }
    var importedVersions by remember {
        mutableStateOf(
            bedrockVersionCatalogue.mapNotNull { entry ->
                val file = java.io.File(context.filesDir, "instances/${entry.version}/base.apk")
                if (file.exists()) entry.version else null
            }.toSet()
        )
    }
    val scope = rememberCoroutineScope()

    var bedLoaderEnabled by remember(installedVersion) {
        mutableStateOf(installedVersion?.let { preferences.getBoolean("bed_loader_$it", false) } ?: false)
    }

    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val target = selectedVersion
            importing = true
            importMessage = "Copying APK into Nexus private storage…"
            scope.launch {
                val result = runCatching {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val displayName = getDisplayName(context, uri)
                        require(displayName.endsWith(".apk", ignoreCase = true)) {
                            "Select one .apk file. Split APK bundles and XAPK files are not supported yet."
                        }
                        val directory = java.io.File(context.filesDir, "instances/${target.version}")
                        check(directory.exists() || directory.mkdirs()) { "Could not create the version folder." }
                        val temporary = java.io.File(directory, "base.apk.part")
                        val destination = java.io.File(directory, "base.apk")
                        try {
                            val input = context.contentResolver.openInputStream(uri)
                                ?: error("Android could not open the selected file.")
                            input.use { source ->
                                temporary.outputStream().use { output ->
                                    val buffer = ByteArray(64 * 1024)
                                    var total = 0L
                                    while (true) {
                                        val count = source.read(buffer)
                                        if (count < 0) break
                                        total += count
                                        require(total <= MAX_IMPORTED_APK_BYTES) { "APK exceeds the 500 MB safety limit." }
                                        output.write(buffer, 0, count)
                                    }
                                }
                            }
                            require(temporary.length() > 0L) { "The selected APK is empty." }
                            val packageInfo = requireNotNull(
                                context.packageManager.getPackageArchiveInfo(temporary.absolutePath, 0)
                            ) { "Android could not read the APK manifest." }
                            require(packageInfo.packageName == MINECRAFT_PACKAGE) {
                                "That APK does not identify itself as Minecraft Bedrock (com.mojang.minecraftpe)."
                            }
                            if (destination.exists() && !destination.delete()) {
                                error("Could not replace the previous APK copy.")
                            }
                            check(temporary.renameTo(destination)) {
                                "Could not finalize the imported APK in this version profile."
                            }
                            val fingerprint = sha256Of(destination)
                            Triple(destination.length(), fingerprint, packageInfo.versionName ?: target.version)
                        } catch (error: Exception) {
                            temporary.delete()
                            throw error
                        }
                    }
                }
                importing = false
                result.onSuccess { (bytes, fingerprint, packageVersion) ->
                    importedVersions = importedVersions + target.version
                    importMessage = "Stored in profile ${target.version}. APK manifest reports version $packageVersion · ${bytes / (1024 * 1024)} MB · SHA-256 ${fingerprint.take(16)}…"
                }.onFailure { error ->
                    importMessage = "Import failed: ${error.message ?: "unknown error"}"
                }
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
        "Release" -> bedrockVersionCatalogue.filter { it.channel == "Release" }
        "Preview" -> bedrockVersionCatalogue.filter { it.channel == "Preview" }
        else -> bedrockVersionCatalogue
    }

    Page {
        Header("Minecraft Pocket Edition")
        Title("Version manager")
        Text("Use the Nexus Bedrock Client for imported versions, isolated game data and native mod loading. The companion app keeps Nexus community and version-source shortcuts.", color = Muted, fontSize = 14.sp, lineHeight = 19.sp)
        OutlinedButton(
            onClick = {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(LEGACY_APK_ARCHIVE_URL))) }
                    .onFailure { importMessage = "Could not open the third-party APK archive." }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.History, null); Spacer(Modifier.width(7.dp)); Text("Browse Minecraft version archive")
        }
        Text(
            "Third-party archive; Nexus cannot certify its files. Import inside Nexus Bedrock Client to check the APK signing certificate against your installed Play Store Minecraft copy. Builds before 1.21.80 are experimental.",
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Bed Loader for this system version", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text(if (bedLoaderEnabled) "Selected for this version" else "Traditional add-on mode selected", color = Muted, fontSize = 11.sp)
                    }
                    Switch(
                        checked = bedLoaderEnabled,
                        onCheckedChange = { enabled ->
                            bedLoaderEnabled = enabled
                            preferences.edit().putBoolean("bed_loader_$installedVersion", enabled).apply()
                        },
                        colors = SwitchDefaults.colors(checkedTrackColor = Red)
                    )
                }
            } else {
                Text("No system installation detected", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text("Nexus can still hold imported APK files in its own private storage.", color = Muted, fontSize = 12.sp)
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
            Text("Curated version index, not a complete build database. Exact APK availability and Android compatibility must be checked for each release.", color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
        }

        entries.forEach { entry ->
            val hasCopy = entry.version in importedVersions
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp)).background(Surface1).padding(15.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Minecraft ${entry.version}", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("${entry.channel} · ${entry.releaseDate}", color = Muted, fontSize = 11.sp)
                    }
                    if (hasCopy) {
                        Text("IN NEXUS", color = Color(0xFF66D19E), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    } else {
                        Text(entry.note.uppercase(), color = Muted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { settingsVersion = entry.version },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(11.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Surface2)
                    ) {
                        Icon(Icons.Default.Tune, null); Spacer(Modifier.width(5.dp)); Text("Version settings")
                    }
                    OutlinedButton(
                        onClick = {
                            val mode = context.getSharedPreferences("nexus_profile_" + entry.version, Context.MODE_PRIVATE).getString("mode", "traditional") ?: "traditional"
                            onOpenModLibrary(entry.version, mode)
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(11.dp)
                    ) {
                        Icon(Icons.Default.Extension, null); Spacer(Modifier.width(5.dp)); Text("Install mods")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(VERSION_ARCHIVE_URL))) }
                                .onFailure { importMessage = "Could not open Google Play. Open the Play Store app and search for Minecraft." }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(11.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Red)
                    ) {
                        Icon(Icons.Default.CloudDownload, null); Spacer(Modifier.width(5.dp)); Text("Official store")
                    }
                    OutlinedButton(
                        onClick = {
                            selectedVersion = entry
                            apkPicker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream", "*/*"))
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(11.dp),
                        enabled = !importing
                    ) {
                        Icon(Icons.Default.FolderOpen, null); Spacer(Modifier.width(5.dp)); Text(if (hasCopy) "Replace import" else "Import APK")
                    }
                }
                if (hasCopy) {
                    Text("A copy is stored under Nexus private app storage for this version.", color = Color(0xFF66D19E), fontSize = 11.sp)
                    Text(
                        "This is an imported APK copy, not a separate runnable instance. Android installs apps by package ID, so installing it may update or replace the Minecraft app already on this device.",
                        color = Muted, fontSize = 11.sp, lineHeight = 16.sp
                    )
                    OutlinedButton(
                        onClick = {
                            launchInfo = runCatching { installImportedApk(context, entry.version) }
                                .getOrElse { "Could not start installation: ${it.message ?: "unknown error"}" }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.CloudDownload, null); Spacer(Modifier.width(6.dp)); Text("Install imported APK")
                    }
                }
            }
        }

        if (importing) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Red)
        }
        importMessage?.let {
            Text(it, color = Muted, fontSize = 11.sp, lineHeight = 17.sp)
        }
        launchInfo?.let {
            Text(it, color = Muted, fontSize = 11.sp, lineHeight = 17.sp)
            TextButton(onClick = { launchInfo = null }) { Text("Dismiss") }
        }

        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Surface2.copy(alpha = .65f)).padding(15.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text("ABOUT THE DOWNLOAD SOURCE", fontSize = 10.sp, color = Red, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text("Best provider: Google Play is the official source for the current Android release. It does not provide a public version-by-version APK archive. For older versions, import an APK from your own licensed installation or another source you are authorized to use. Nexus does not host Minecraft game files.", color = Muted, fontSize = 11.sp, lineHeight = 17.sp)
            TextButton(onClick = {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(OFFICIAL_RELEASE_NOTES_URL))) }
            }) { Text("View official Minecraft release notes") }
            Text("The SHA-256 shown after import is a file fingerprint, not proof that the APK is authentic or safe. Split APKs and XAPK bundles are not supported in this prototype.", color = Muted, fontSize = 11.sp, lineHeight = 17.sp)
        }
    }
}

@Composable
private fun ModsScreen(targetVersion: String?, targetMode: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val bdmodEngine = remember(context) { BdModEngine(File(context.filesDir, "bdmods")) }
    var installedMods by remember { mutableStateOf(bdmodEngine.installedMods().map { it.descriptor.name + " " + it.descriptor.version }) }
    var engineMessage by remember { mutableStateOf("BDMod engine ready") }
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
            Column(Modifier.weight(1f)) {
                Text("MOD LIBRARY", color = Red, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                Text("Choose a source", fontSize = 19.sp, fontWeight = FontWeight.Bold)
            }
            Icon(Icons.Default.Extension, null, tint = Muted)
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
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(12.dp)).background(Surface1).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("BDMOD ENGINE", color = Red, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Text(if (installedMods.isEmpty()) "No installed BDMods" else installedMods.joinToString(", "), color = Color.White, fontSize = 12.sp, maxLines = 2)
                }
                Button(onClick = { importBdModPicker.launch(arrayOf("*/*")) }) {
                    Text("Import .bdmod")
                }
            }
            Text(engineMessage, color = Muted, fontSize = 10.sp, lineHeight = 14.sp)
        }
        key(source) {
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f),
                factory = { viewContext ->
                    WebView(viewContext).apply {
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
            "Compiled native extensions are not yet executable through the Bedrock runtime. The current package validator intentionally blocks native binary payloads until a trusted, ABI-aware runtime loader is implemented.",
            color = Muted, fontSize = 11.sp, lineHeight = 16.sp
        )
    }
}

@Composable
private fun SettingsScreen() {
    val context = LocalContext.current
    val capabilities = remember { AndroidInstalledMinecraftBridge.capabilities(context) }
    val modules = remember { NexusFeatureRegistry.all() }
    Page {
        Header("Personalize your launcher")
        Title("Settings")
        Text("Configure how Nexus will work.", color = Muted, fontSize = 14.sp)
        Text("GENERAL", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
        Quick(Icons.Default.DarkMode, "Appearance", "Dark charcoal theme") {}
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
        Quick(Icons.Default.Person, "Nexus account", "Cloud account connection coming later") {}
        Text("ABOUT", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
        Quick(Icons.Default.Info, "Version", "0.1.0 • Development build") {}
        Text("Saved optimization profiles are not yet applied inside Minecraft. A runtime/settings adapter is required.", color = Muted, fontSize = 11.sp)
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
