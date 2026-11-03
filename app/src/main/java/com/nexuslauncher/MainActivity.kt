package com.nexuslauncher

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
        Header("Your Minecraft, your way")
        Text("Welcome back.", fontSize = 29.sp, fontWeight = FontWeight.Bold)
        Text("Your launcher space is ready.", color = Muted, fontSize = 14.sp)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Surface1).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("CURRENT INSTALLATION", color = Muted, fontSize = 10.sp, letterSpacing = 1.3.sp, fontWeight = FontWeight.Bold)
            Text("No installation selected", fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Text("Add or select a Minecraft version to begin.", color = Muted, fontSize = 12.sp)
            Button(onClick = versions, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(13.dp), colors = ButtonDefaults.buttonColors(containerColor = Red)) {
                Icon(Icons.Default.Add, null); Spacer(Modifier.width(8.dp)); Text("Manage versions", fontWeight = FontWeight.Bold)
            }
            Text("Minecraft integration is not connected yet.", color = Muted, fontSize = 11.sp)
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

private data class VersionEntry(val version: String, val channel: String, val note: String)

private val demoVersions = listOf(
    VersionEntry("1.21.80", "Release", "Stable release · example entry"),
    VersionEntry("1.20.80", "Release", "Older release · example entry"),
    VersionEntry("1.19.60", "Release", "Legacy release · example entry"),
    VersionEntry("26.50", "Preview", "Preview channel · example entry")
)

@Composable
private fun VersionsScreen() {
    val states = remember { mutableStateMapOf("1.21.80" to "Installed") }
    val launchMessages = remember { mutableStateMapOf<String, String>() }
    val bedLoaderByVersion = remember { mutableStateMapOf<String, Boolean>() }
    var selectedSettingsVersion by remember { mutableStateOf<String?>(null) }
    var channel by remember { mutableStateOf("All") }

    Page {
        Header("Installation management")
        Title("Versions")
        Text("Separate installs, clear status, and quick actions.", color = Muted, fontSize = 14.sp)

        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Surface1).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Info, null, tint = Red)
                Spacer(Modifier.width(8.dp))
                Text("Prototype preview", fontWeight = FontWeight.Bold)
            }
            Text(
                "These are sample version cards. Install progress and launch actions are simulated; Nexus is not downloading or launching Minecraft yet.",
                color = Muted, fontSize = 12.sp, lineHeight = 18.sp
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("All", "Release", "Preview").forEach { item ->
                FilterChip(
                    selected = channel == item,
                    onClick = { channel = item },
                    label = { Text(item) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Red.copy(alpha = .15f))
                )
            }
        }

        demoVersions.filter { channel == "All" || it.channel == channel }.forEach { version ->
            val status = states[version.version] ?: "Available"
            VersionCard(
                version = version,
                status = status,
                launchMessage = launchMessages[version.version],
                bedLoaderEnabled = bedLoaderByVersion[version.version] ?: false,
                onSettings = { selectedSettingsVersion = version.version },
                onInstallStep = {
                    states[version.version] = when (status) {
                        "Available" -> "Downloading"
                        "Downloading" -> "Installing"
                        "Installing" -> "Installed"
                        else -> status
                    }
                    launchMessages.remove(version.version)
                },
                onLaunch = {
                    launchMessages[version.version] = "Launch requested · preview only"
                }
            )
        }

        Text("INSTALLATION TOOLS", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
        Quick(Icons.Default.History, "Version history", "Installed and available versions") {}
        selectedSettingsVersion?.let { versionName ->
            AlertDialog(
                onDismissRequest = { selectedSettingsVersion = null },
                title = { Text("Minecraft $versionName") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Choose the mod mode for this installation. Other versions keep their own settings.", color = Muted)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Bed Loader mode", fontWeight = FontWeight.SemiBold)
                                Text(if (bedLoaderByVersion[versionName] == true) "Nexus BDMods and BDRes" else "Traditional Bedrock add-ons", color = Muted, fontSize = 12.sp)
                            }
                            Switch(checked = bedLoaderByVersion[versionName] ?: false, onCheckedChange = { bedLoaderByVersion[versionName] = it }, colors = SwitchDefaults.colors(checkedTrackColor = Red))
                        }
                        Text("Prototype setting: mode selection is UI-only and is not yet applied to Minecraft.", color = Muted, fontSize = 11.sp)
                    }
                },
                confirmButton = { TextButton(onClick = { selectedSettingsVersion = null }) { Text("Done", color = Red) } },
                containerColor = Surface1
            )
        }
    }
}

@Composable
private fun VersionCard(
    version: VersionEntry,
    status: String,
    launchMessage: String?,
    bedLoaderEnabled: Boolean,
    onSettings: () -> Unit,
    onInstallStep: () -> Unit,
    onLaunch: () -> Unit
) {
    val installed = status == "Installed"
    val downloading = status == "Downloading"
    val installing = status == "Installing"
    val progress = when (status) {
        "Downloading" -> .42f
        "Installing" -> .82f
        "Installed" -> 1f
        else -> 0f
    }
    val statusColor = if (installed) Color(0xFF66D19E) else if (downloading || installing) Red else Muted

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Surface1).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(46.dp).clip(RoundedCornerShape(13.dp)).background(Red.copy(alpha = .13f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Layers, null, tint = Red, modifier = Modifier.size(25.dp))
            }
            Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Minecraft ${version.version}", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(version.note, color = Muted, fontSize = 11.sp)
                Text(
                    if (bedLoaderEnabled) "Bed Loader mode" else "Traditional Bedrock mode",
                    color = if (bedLoaderEnabled) Red else Muted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Surface(color = Surface2, shape = RoundedCornerShape(8.dp)) {
                Text(version.channel, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp), color = Muted, fontSize = 10.sp)
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(statusColor))
            Spacer(Modifier.width(7.dp))
            Text(status, color = statusColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            if (downloading) Text("42%", color = Muted, fontSize = 11.sp)
            if (installing) Text("82%", color = Muted, fontSize = 11.sp)
        }

        if (downloading || installing || installed) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                color = if (installed) Color(0xFF66D19E) else Red,
                trackColor = Surface2
            )
        }

        if (launchMessage != null) {
            Text(launchMessage, color = Muted, fontSize = 11.sp)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (installed) {
                Button(
                    onClick = onLaunch,
                    modifier = Modifier.weight(1f).height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Red)
                ) {
                    Icon(Icons.Default.PlayArrow, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Launch")
                }
                OutlinedButton(onClick = onSettings, modifier = Modifier.height(44.dp), shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Default.Settings, null)
                }
            } else {
                Button(
                    onClick = onInstallStep,
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Red)
                ) {
                    Icon(
                        when (status) {
                            "Downloading" -> Icons.Default.Download
                            "Installing" -> Icons.Default.CheckCircle
                            else -> Icons.Default.CloudDownload
                        }, null
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(when (status) {
                        "Downloading" -> "Continue download (demo)"
                        "Installing" -> "Finish install (demo)"
                        else -> "Install version"
                    }, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ModsScreen() {
    var source by remember { mutableStateOf("Nexus Website") }
    var filter by remember { mutableStateOf("All") }
    val pageUrl = if (source == "CurseForge") "https://www.curseforge.com/minecraft-bedrock" else "https://green-mode-8e0a.nexus-launcher.workers.dev"
    Page {
        Header("Community content")
        Title("Mod library")
        Text("Choose where to discover content. Each source has its own catalogue.", color = Muted, fontSize = 14.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("CurseForge", "Nexus Website").forEach { item ->
                FilterChip(selected = source == item, onClick = { source = item }, label = { Text(item) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Red.copy(alpha = .18f)))
            }
        }
        if (source == "Nexus Website") {
            Text("NEXUS LIBRARY", color = Red, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.3.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("All", "BDMods", "BDRes").forEach { item ->
                    FilterChip(selected = filter == item, onClick = { filter = item }, label = { Text(item) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Red.copy(alpha = .15f)))
                }
            }
            Text(when (filter) { "BDMods" -> "Browse Nexus gameplay and mechanics mods."; "BDRes" -> "Browse Nexus visual resource packs."; else -> "Browse BDMods and BDRes from the Nexus community." }, color = Muted, fontSize = 12.sp)
        } else {
            Text("CURSEFORGE · TRADITIONAL BEDROCK CONTENT", color = Red, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp)
            Text("Browse CurseForge's Bedrock catalogue. Direct in-launcher importing and install routing will be added after official API integration is configured.", color = Muted, fontSize = 12.sp)
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Surface1).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (source == "CurseForge") Icons.Default.Public else Icons.Default.Language, null, tint = Red)
                Text(if (source == "CurseForge") "CurseForge catalogue" else "Nexus Launcher website", modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            }
            AndroidView(
                modifier = Modifier.fillMaxWidth().height(560.dp).clip(RoundedCornerShape(12.dp)),
                factory = { context -> WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = WebViewClient()
                    tag = pageUrl
                    loadUrl(pageUrl)
                } },
                update = { webView -> if (webView.tag != pageUrl) { webView.tag = pageUrl; webView.loadUrl(pageUrl) } }
            )
        }
        Text("Current stage: websites are embedded for browsing. Download-to-install handling, CurseForge API access, and Nexus catalogue API filters are not connected yet.", color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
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
        Text("MODDING", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
        Quick(Icons.Default.Extension, "Per-version mod mode", "Configure Bed Loader inside each version card") { }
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
