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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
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

private enum class Tab(val title: String) { Home("Home"), Versions("Versions"), Mods("Mods"), Settings("Settings") }

@Composable
private fun NexusApp() {
    var tab by remember { mutableStateOf(Tab.Home) }
    Scaffold(containerColor = Bg, bottomBar = {
        NavigationBar(containerColor = Color(0xFF17181C), tonalElevation = 0.dp) {
            Tab.entries.forEach { item ->
                val icon = when(item) {
                    Tab.Home -> Icons.Default.Home
                    Tab.Versions -> Icons.Default.Layers
                    Tab.Mods -> Icons.Default.Extension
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
                Tab.Home -> HomeScreen({ tab = Tab.Versions }, { tab = Tab.Mods })
                Tab.Versions -> VersionsScreen()
                Tab.Mods -> ModsScreen()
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
private fun HomeScreen(versions: () -> Unit, mods: () -> Unit) {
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

private fun installApkIntent(uri: Uri): Intent =
    Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

@Composable
private fun VersionsScreen() {
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences("nexus_version_settings", Context.MODE_PRIVATE) }
    var installedVersion by remember { mutableStateOf(getInstalledMinecraftVersion(context)) }
    var selectedApk by remember { mutableStateOf<Uri?>(null) }
    var selectedApkName by remember { mutableStateOf<String?>(null) }
    var installMessage by remember { mutableStateOf<String?>(null) }
    var pendingInstallUri by remember { mutableStateOf<Uri?>(null) }

    val installLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        installedVersion = getInstalledMinecraftVersion(context)
        installMessage = if (installedVersion != null) {
            "Minecraft detected: version $installedVersion."
        } else {
            "Returned from Android installer. Check whether installation completed."
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val uri = pendingInstallUri
        if (uri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && context.packageManager.canRequestPackageInstalls()) {
            installLauncher.launch(installApkIntent(uri))
        } else if (uri != null) {
            installMessage = "Allow Nexus Launcher to install APKs, then tap Install APK again."
        }
    }

    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val name = getDisplayName(context, uri)
            if (name.endsWith(".apk", ignoreCase = true)) {
                selectedApk = uri
                selectedApkName = name
                installMessage = "APK selected. Android will show its own installation confirmation."
            } else {
                selectedApk = null
                selectedApkName = null
                installMessage = "Choose a single .apk file. XAPK and split APK bundles are not supported yet."
            }
        }
    }

    val requestInstall: (Uri) -> Unit = { uri ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            pendingInstallUri = uri
            permissionLauncher.launch(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:\${context.packageName}"))
            )
        } else {
            installLauncher.launch(installApkIntent(uri))
        }
    }

    var bedLoaderEnabled by remember(installedVersion) {
        mutableStateOf(installedVersion?.let { preferences.getBoolean("bed_loader_$it", false) } ?: false)
    }

    Page {
        Header("Minecraft Pocket Edition")
        Title("Version manager")
        Text("Import a Minecraft Android APK and use the native Android installer.", color = Muted, fontSize = 14.sp)

        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Surface1).padding(17.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.PhoneAndroid, null, tint = Red)
                Spacer(Modifier.width(9.dp))
                Text("CURRENT INSTALLATION", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            }
            if (installedVersion != null) {
                Text("Minecraft $installedVersion", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFF66D19E)))
                    Spacer(Modifier.width(7.dp))
                    Text("Installed on this device", color = Color(0xFF66D19E), fontSize = 12.sp)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = {
                        val launchIntent = context.packageManager.getLaunchIntentForPackage(MINECRAFT_PACKAGE)
                        if (launchIntent != null) context.startActivity(launchIntent)
                        else installMessage = "Minecraft's launch activity was not found."
                    }) { Icon(Icons.Default.PlayArrow, null); Text("Launch") }
                }
                HorizontalDivider(color = Surface2)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Bed Loader for this version", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(if (bedLoaderEnabled) "Nexus mod mode selected" else "Traditional Bedrock add-on mode", color = Muted, fontSize = 11.sp)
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
                Text("Saved per detected Minecraft version. Bed Loader runtime switching is not connected yet.", color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
            } else {
                Text("Minecraft was not detected", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Install a Minecraft APK below. Nexus does not include Minecraft game files.", color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
            }
            OutlinedButton(
                onClick = { installedVersion = getInstalledMinecraftVersion(context) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(7.dp)); Text("Refresh installed status")
            }
        }

        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Surface1).padding(17.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("INSTALL A VERSION", fontSize = 11.sp, color = Red, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            Text("Choose an APK from your device", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text("Select a Minecraft Pocket Edition .apk file from Downloads or local storage. Nexus passes it to Android Package Installer for final confirmation.", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
            OutlinedButton(
                onClick = { apkPicker.launch(arrayOf("*/*")) },
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.FolderOpen, null); Spacer(Modifier.width(8.dp)); Text("Choose APK file")
            }
            if (selectedApk != null && selectedApkName != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.InsertDriveFile, null, tint = Red)
                    Text(selectedApkName!!, modifier = Modifier.weight(1f).padding(start = 8.dp), fontSize = 12.sp, maxLines = 2)
                }
                Button(
                    onClick = { requestInstall(selectedApk!!) },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Red)
                ) {
                    Icon(Icons.Default.SystemUpdateAlt, null); Spacer(Modifier.width(8.dp)); Text("Install APK", fontWeight = FontWeight.Bold)
                }
            }
            installMessage?.let { Text(it, color = Muted, fontSize = 11.sp, lineHeight = 16.sp) }
        }

        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Surface2.copy(alpha = .65f)).padding(15.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Info, null, tint = Red)
                Spacer(Modifier.width(8.dp))
                Text("Important Android limitation", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            Text("Official Minecraft APK versions normally share the same Android package identity. Android generally keeps one signed copy installed, so installing another version replaces the current one rather than creating a separate side-by-side instance. Back up your worlds before changing versions. Nexus does not modify or re-sign the game.", color = Muted, fontSize = 11.sp, lineHeight = 17.sp)
            Text("Single APK import is supported in this stage. XAPK, split APK bundles, in-app archive downloads, and automatic world backup are not connected yet.", color = Muted, fontSize = 11.sp, lineHeight = 17.sp)
        }
    }
}

@Composable
private fun ModsScreen() {
    var source by remember { mutableStateOf("Nexus Website") }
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
private fun SettingsScreen() {
    Page {
        Header("Personalize your launcher")
        Title("Settings")
        Text("Configure how Nexus will work.", color = Muted, fontSize = 14.sp)
        Text("GENERAL", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
        Quick(Icons.Default.DarkMode, "Appearance", "Dark charcoal theme") {}
        Text("ACCOUNT", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
        Quick(Icons.Default.Person, "Nexus account", "Cloud account connection coming later") {}
        Text("ABOUT", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
        Quick(Icons.Default.Info, "Version", "0.1.0 • Development build") {}
        Text("Settings shown here are a UI foundation. Controls are not connected to the Minecraft runtime.", color = Muted, fontSize = 11.sp)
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
