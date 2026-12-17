package com.nexuslauncher.mods

import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets

/** Global launcher-owned BDMod activation storage; it does not load code. */
class BdModProfileStore(private val profilesRoot: File) {
    data class ModuleState(val enabled: Boolean, val required: Boolean, val dependsOn: List<String>)
    data class ModState(val enabled: Boolean, val modules: Map<String, ModuleState>, val configPath: String?)
    data class Profile(val id: String, val name: String, val mods: Map<String, ModState>)

    init {
        require(profilesRoot.exists() || profilesRoot.mkdirs()) { "Cannot create BDMod profiles directory" }
        require(profilesRoot.isDirectory) { "Profiles path is not a directory" }
    }

    @Synchronized
    fun load(profileId: String): Profile {
        validateId(profileId)
        val file = profileFile(profileId)
        if (!file.isFile) return Profile(profileId, profileId, emptyMap())
        require(file.length() <= MAX_PROFILE_BYTES) { "BDMod profile is too large" }
        val root = JSONObject(file.readText(StandardCharsets.UTF_8))
        require(root.optInt("profile_version", -1) == PROFILE_VERSION) { "Unsupported BDMod profile version" }
        val modsJson = root.optJSONObject("mods") ?: JSONObject()
        val mods = LinkedHashMap<String, ModState>()
        val modKeys = modsJson.keys()
        while (modKeys.hasNext()) {
            val modId = modKeys.next()
            val value = modsJson.optJSONObject(modId) ?: continue
            val modulesJson = value.optJSONObject("modules") ?: JSONObject()
            val modules = LinkedHashMap<String, ModuleState>()
            val moduleKeys = modulesJson.keys()
            while (moduleKeys.hasNext()) {
                val moduleId = moduleKeys.next()
                modules[moduleId] = ModuleState(modulesJson.optBoolean(moduleId, false), false, emptyList())
            }
            mods[modId] = ModState(
                value.optBoolean("enabled", false),
                modules,
                value.optString("config").takeIf { it.isNotBlank() }
            )
        }
        return Profile(root.optString("id", profileId), root.optString("name", profileId), mods)
    }

    @Synchronized
    fun save(profile: Profile) {
        validateId(profile.id)
        val mods = JSONObject()
        profile.mods.toSortedMap().forEach { (modId, mod) ->
            val moduleStates = JSONObject()
            mod.modules.toSortedMap().forEach { (moduleId, state) -> moduleStates.put(moduleId, state.enabled) }
            val item = JSONObject().put("enabled", mod.enabled).put("modules", moduleStates)
            mod.configPath?.let { item.put("config", it) }
            mods.put(modId, item)
        }
        val json = JSONObject().put("profile_version", PROFILE_VERSION)
            .put("id", profile.id).put("name", profile.name).put("mods", mods)
        writeAtomically(profileFile(profile.id), json.toString(2))
    }

    @Synchronized
    fun setModEnabled(profileId: String, modId: String, enabled: Boolean) {
        require(modId.matches(MOD_ID)) { "Invalid BDMod id" }
        val current = load(profileId)
        val old = current.mods[modId] ?: ModState(false, emptyMap(), null)
        val modules = old.modules.mapValues { (_, state) ->
            state.copy(enabled = enabled && (state.enabled || state.required))
        }
        save(current.copy(mods = current.mods + (modId to old.copy(enabled = enabled, modules = modules))))
    }

    /** Caller supplies validated dependency metadata from the installed manifest. */
    @Synchronized
    fun setModuleEnabled(
        profileId: String,
        modId: String,
        moduleId: String,
        enabled: Boolean,
        required: Boolean,
        dependsOn: List<String>
    ) {
        require(modId.matches(MOD_ID)) { "Invalid BDMod id" }
        require(moduleId.matches(MODULE_ID)) { "Invalid module id" }
        if (!enabled) require(!required) { "Required BDMod modules cannot be disabled" }
        val current = load(profileId)
        val mod = current.mods[modId] ?: ModState(true, emptyMap(), null)
        val modules = mod.modules.toMutableMap()
        if (enabled) {
            dependsOn.forEach { dependency ->
                val state = modules[dependency] ?: throw IllegalStateException("Required module dependency is not in this profile")
                require(state.enabled) { "Enable module dependencies first" }
            }
        } else {
            val hasEnabledDependent = modules.any { (id, state) ->
                id != moduleId && state.enabled && moduleId in state.dependsOn
            }
            require(!hasEnabledDependent) { "An enabled module depends on this module" }
        }
        modules[moduleId] = ModuleState(enabled, required, dependsOn)
        save(current.copy(mods = current.mods + (modId to mod.copy(modules = modules))))
    }

    private fun profileFile(id: String) = File(File(profilesRoot, id), "profile.json")

    private fun writeAtomically(destination: File, content: String) {
        val parent = destination.parentFile
        require(parent != null && (parent.exists() || parent.mkdirs())) { "Cannot create profile directory" }
        val temporary = File(parent, ".profile-${System.nanoTime()}.tmp")
        try {
            FileOutputStream(temporary).use { stream ->
                stream.write(content.toByteArray(StandardCharsets.UTF_8))
                stream.fd.sync()
            }
            if (destination.exists() && !destination.delete()) throw IllegalStateException("Cannot replace existing profile")
            if (!temporary.renameTo(destination)) throw IllegalStateException("Cannot finalize BDMod profile")
        } finally {
            if (temporary.exists()) temporary.delete()
        }
    }

    private fun validateId(id: String) { require(id.matches(PROFILE_ID)) { "Invalid BDMod profile id" } }

    companion object {
        private const val PROFILE_VERSION = 1
        private const val MAX_PROFILE_BYTES = 1024L * 1024L
        private val PROFILE_ID = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,63}")
        private val MOD_ID = Regex("[A-Za-z0-9][A-Za-z0-9._-]{2,127}")
        private val MODULE_ID = Regex("[a-z][a-z0-9_-]{0,63}")
    }
}
