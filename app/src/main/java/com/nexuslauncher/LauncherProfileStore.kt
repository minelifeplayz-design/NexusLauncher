package com.nexuslauncher

import android.content.Context
import org.levimc.launcher.util.LauncherStorage
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class LauncherProfile(
    val id: String,
    val name: String,
    val root: File,
    val createdAt: Long,
    val isActive: Boolean
)

object LauncherProfileStore {
    private fun base(context: Context) = File(LauncherStorage.getMinecraftRoot(context), "profiles").apply { mkdirs() }
    private fun index(context: Context) = File(base(context), "profiles.json")

    @Synchronized
    fun list(context: Context): List<LauncherProfile> {
        val file = index(context)
        if (!file.exists()) create(context, "Default")
        val active = JSONObject(file.readText()).optString("active")
        val array = JSONObject(file.readText()).optJSONArray("profiles") ?: JSONArray()
        return (0 until array.length()).mapNotNull { i ->
            val item = array.optJSONObject(i) ?: return@mapNotNull null
            val id = item.optString("id")
            val root = File(base(context), id)
            LauncherProfile(id, item.optString("name"), root, item.optLong("createdAt"), id == active)
        }
    }

    @Synchronized
    fun active(context: Context): LauncherProfile = list(context).firstOrNull { it.isActive }
        ?: error("No active launcher profile.")

    @Synchronized
    fun create(context: Context, name: String): LauncherProfile {
        val safeName = name.trim()
        require(safeName.isNotBlank() && safeName.length <= 40) { "Profile name must be 1–40 characters." }
        val file = index(context)
        val data = if (file.exists()) JSONObject(file.readText()) else JSONObject()
        val array = data.optJSONArray("profiles") ?: JSONArray()
        val id = UUID.randomUUID().toString()
        val root = File(base(context), id).apply { mkdirs() }
        listOf("files", "internal", "external", "data", "cache", "databases", "mods", "versions", "worlds", "config").forEach {
            File(root, it).mkdirs()
        }
        array.put(JSONObject().put("id", id).put("name", safeName).put("createdAt", System.currentTimeMillis()))
        data.put("profiles", array).put("active", id)
        file.writeText(data.toString(2))
        return LauncherProfile(id, safeName, root, System.currentTimeMillis(), true)
    }

    @Synchronized
    fun activate(context: Context, id: String) {
        val file = index(context)
        require(file.exists()) { "No profiles found." }
        val data = JSONObject(file.readText())
        val array = data.optJSONArray("profiles") ?: JSONArray()
        require((0 until array.length()).any { array.optJSONObject(it)?.optString("id") == id }) {
            "Profile does not exist."
        }
        data.put("active", id)
        file.writeText(data.toString(2))
    }
}
