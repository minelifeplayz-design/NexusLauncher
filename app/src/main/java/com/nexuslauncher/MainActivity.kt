package com.nexuslauncher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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

@Composable
private fun VersionsScreen() {
    Page {
        Header("Installation management")
        Title("Versions")
        Text("Keep Minecraft installations organized.", color = Muted, fontSize = 14.sp)
        Placeholder(Icons.Default.Layers, "No versions installed", "The version manager interface is ready. Downloading, installing, switching and launching Minecraft versions are later development stages.")
        Quick(Icons.Default.Inventory2, "Separate installations", "Organize supported versions") {}
        Quick(Icons.Default.Tune, "Per-version settings", "Choose Bed Loader independently") {}
        Quick(Icons.Default.History, "Version history", "Installed and available versions") {}
    }
}

@Composable
private fun ModsScreen() {
    var filter by remember { mutableStateOf("All") }
    Page {
        Header("Community content")
        Title("Mod library")
        Text("Discover content built for the Bed Loader ecosystem.", color = Muted, fontSize = 14.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("All", "BDMods", "BDRes").forEach { item ->
                FilterChip(selected = filter == item, onClick = { filter = item }, label = { Text(item) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Red.copy(alpha = .15f)))
            }
        }
        Placeholder(if (filter == "BDRes") Icons.Default.Palette else Icons.Default.Extension,
            if (filter == "BDRes") "BDRes library" else "BDMods library",
            "The library will connect to the Nexus website API when the backend and publishing system are ready.")
        Text("Normal Bedrock content will be discovered through CurseForge in the launcher. Nexus is reserved for BDMods and BDRes.", color = Muted, fontSize = 12.sp)
    }
}

@Composable
private fun SettingsScreen() {
    var bedLoader by remember { mutableStateOf(false) }
    Page {
        Header("Personalize your launcher")
        Title("Settings")
        Text("Configure how Nexus will work.", color = Muted, fontSize = 14.sp)
        Text("GENERAL", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
        Quick(Icons.Default.DarkMode, "Appearance", "Dark charcoal theme") {}
        Text("MODDING", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(Surface1).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Extension, null, tint = Red)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text("Bed Loader", fontWeight = FontWeight.SemiBold)
                Text("UI preview only; runtime not connected", color = Muted, fontSize = 11.sp)
            }
            Switch(checked = bedLoader, onCheckedChange = { bedLoader = it }, colors = SwitchDefaults.colors(checkedTrackColor = Red))
        }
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
