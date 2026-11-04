package org.levimc.launcher.core.mods

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.levimc.launcher.core.versions.GameVersion
import org.levimc.launcher.settings.FeatureSettings
import org.levimc.launcher.util.LauncherStorage
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/** Converts supported Nexus scripts/data into a real Bedrock behavior pack; Rhino's optional java.beans bridge is excluded by Android R8 rules. */
object NexusBdModBehaviorPackInstaller {
    @JvmStatic
    fun install(context: Context, archive: File, manifest: JSONObject, version: GameVersion): String {
        val id = manifest.optString("id", "")
        require(id.matches(Regex("[a-z0-9][a-z0-9._-]{1,63}"))) { "Invalid BDMod ID." }
        val root = gameDataRoot(context, version)
        val packs = File(root, "behavior_packs")
        check(packs.isDirectory || packs.mkdirs()) { "Could not create behavior_packs." }
        val target = File(packs, "nexus-$id").canonicalFile
        require(target.path.startsWith(packs.canonicalPath + File.separator)) { "Unsafe pack path." }
        ZipFile(archive).use { zip ->
            val entries = zip.entries().asSequence().filterNot { it.isDirectory }.map { it to safe(it.name) }.toList()
            val entrypoint = manifest.optString("entrypoint", "").trim()
            val main = entries.firstOrNull { entrypoint.isNotEmpty() && it.second == safe(entrypoint) }
            val definitions = entries.filter { (_, p) -> p.startsWith("data/items/") || p.startsWith("data/blocks/") ||
                p.startsWith("data/entities/") || p.startsWith("data/recipes/") || p.startsWith("data/dimensions/") }
            val itemTextureNames = entries.filter { (_, p) -> p.startsWith("assets/textures/items/") && p.endsWith(".png", true) }
                .groupBy { File(it.second).nameWithoutExtension }.filterValues { it.size == 1 }.keys
            val blockTextureNames = entries.filter { (_, p) -> p.startsWith("assets/textures/blocks/") && p.endsWith(".png", true) }
                .groupBy { File(it.second).nameWithoutExtension }.filterValues { it.size == 1 }.keys
            require(main != null || definitions.isNotEmpty() || entries.any { it.second.startsWith("assets/") }) { "BDMod has no valid script entrypoint, supported data definitions, or assets." }
            require(!target.exists()) { "A content pack for $id is already installed in this profile." }
            val staging = File(packs, ".nexus-$id-${UUID.randomUUID()}").canonicalFile
            check(staging.mkdirs()) { "Could not create pack staging directory." }
            val packId = uuid("pack:$id")
            var resourceStatus = ""
            try {
                entries.filter { it.second.startsWith("scripts/") }.forEach { (entry, p) ->
                    copy(zip, entry, File(staging, p), staging)
                }
                definitions.forEach { (entry, p) ->
                    when {
                        p.startsWith("data/items/") -> definition(zip, entry, p, staging, "items", "item", itemTextureNames)
                        p.startsWith("data/blocks/") -> definition(zip, entry, p, staging, "blocks", "block", blockTextureNames)
                        p.startsWith("data/entities/") -> definition(zip, entry, p, staging, "entities", "entity")
                        p.startsWith("data/recipes/") -> definition(zip, entry, p, staging, "recipes", "recipe")
                        p.startsWith("data/dimensions/") -> dimension(zip, entry, p, staging)
                    }
                }
                val modules = JSONArray().put(JSONObject().put("type", "data").put("uuid", uuid("data:$id")).put("version", versionArray()))
                val dependencies = JSONArray()
                if (main != null) {
                    val source = zip.getInputStream(main.first).bufferedReader(Charsets.UTF_8).use { it.readText() }
                    require(source.toByteArray(Charsets.UTF_8).size <= 512 * 1024) { "JavaScript entrypoint exceeds 512 KB." }
                    val scriptDir = File(staging, "scripts")
                    check(scriptDir.isDirectory || scriptDir.mkdirs()) { "Could not create scripts directory." }
                    File(scriptDir, "nexus_runtime.js").writeText(runtimeScript(id, source), Charsets.UTF_8)
                    modules.put(JSONObject().put("type", "script").put("language", "javascript")
                        .put("entry", "scripts/nexus_runtime.js").put("uuid", uuid("script:$id")).put("version", versionArray()))
                    dependencies.put(JSONObject().put("module_name", "@minecraft/server").put("version", "1.17.0"))
                }
                writeJson(File(staging, "manifest.json"), JSONObject().put("format_version", 2)
                    .put("header", JSONObject().put("name", manifest.optString("name", id) + " · Nexus")
                        .put("description", manifest.optString("description", "Nexus BDMod"))
                        .put("uuid", packId).put("version", versionArray()).put("min_engine_version", JSONArray().put(1).put(21).put(80)))
                    .put("modules", modules).put("dependencies", dependencies))
                check(staging.renameTo(target)) { "Could not finalize behavior pack." }
                activate(root, target, "world_behavior_packs.json")
                val resourceEntries = entries.filter { it.second.startsWith("assets/") && it.second.length > "assets/".length }
                if (resourceEntries.isNotEmpty()) {
                    resourceStatus = runCatching {
                        installResourcePack(root, id, manifest, resourceEntries, zip)
                        " Resource pack installed and enabled for existing worlds."
                    }.getOrElse {
                        android.util.Log.w("NexusBDMod", "Resource pack install failed for $id", it)
                        " Resource pack installation failed: " + (it.message ?: it.javaClass.simpleName) + "."
                    }
                }
            } catch (error: Throwable) {
                staging.deleteRecursively()
                throw error
            }
            return "Installed live Bedrock behavior pack. Supported api.on events deliver bounded JSON objects from Minecraft Script API." + resourceStatus +
                " Advanced dimension rules and GLSL shader rendering still require separate runtime adapters."
        }
    }

    @JvmStatic
    fun hasSupportedContent(archive: File, manifest: JSONObject): Boolean {
        val entrypoint = manifest.optString("entrypoint", "").trim()
        return ZipFile(archive).use { zip ->
            val hasEntrypoint = entrypoint.isNotEmpty() && runCatching {
                zip.getEntry(safe(entrypoint)) != null
            }.getOrDefault(false)
            val hasContentFiles = zip.entries().asSequence().any { entry ->
                if (entry.isDirectory) false else runCatching { safe(entry.name) }.getOrNull()?.let { path ->
                    path.startsWith("assets/") || path.startsWith("data/items/") ||
                        path.startsWith("data/blocks/") || path.startsWith("data/entities/") ||
                        path.startsWith("data/recipes/") || path.startsWith("data/dimensions/")
                } == true
            }
            hasEntrypoint || hasContentFiles
        }
    }

    @JvmStatic
    fun activateInstalledPacks(context: Context, version: GameVersion?) {
        if (version == null) return
        runCatching {
            val root = gameDataRoot(context, version)
            File(root, "behavior_packs").listFiles()?.filter { it.isDirectory && it.name.startsWith("nexus-") }?.forEach {
                val manifest = File(it, "manifest.json")
                if (manifest.isFile) activate(root, it, "world_behavior_packs.json")
            }
            File(root, "resource_packs").listFiles()?.filter { it.isDirectory && it.name.startsWith("nexus-") }?.forEach {
                val manifest = File(it, "manifest.json")
                if (manifest.isFile) activate(root, it, "world_resource_packs.json")
            }
        }
    }

    private fun gameDataRoot(context: Context, version: GameVersion): File {
        val prefs = context.getSharedPreferences("content_management", Context.MODE_PRIVATE)
        val raw = prefs.getString("storage_type", "INTERNAL") ?: "INTERNAL"
        val type = runCatching { FeatureSettings.StorageType.valueOf(raw) }.getOrDefault(FeatureSettings.StorageType.INTERNAL)
        return LauncherStorage.getContentGameDataDir(context, version.getStorageProfileId(),
            LauncherStorage.normalizeContentStorageType(type, version.versionIsolation))
    }

    private fun runtimeScript(id: String, source: String): String {
        val prefix = listOf(
            "import { world, system } from \"@minecraft/server\";",
            "const __nexusHandlers = new Map();",
            "const api = { log(m) { console.warn(\"[Nexus/$id] \" + String(m).slice(0,2048)); }, on(n,h) { if(typeof n!==\"string\"||typeof h!==\"function\") throw new Error(\"Invalid api.on registration\"); const a=__nexusHandlers.get(n)||[]; if(a.length>=128) throw new Error(\"Handler limit reached\"); a.push(h); __nexusHandlers.set(n,a); } }; globalThis.api=api;",
            "function __nexusDispatch(n,p) { let s; try { s=JSON.stringify(p||{}); } catch(e) { console.warn(\"[Nexus/$id] event serialization failed: \"+String(e)); return; } if(typeof s!==\"string\"||s.length>65536) { console.warn(\"[Nexus/$id] event payload exceeded 64 KB: \"+n); return; } const safe=JSON.parse(s); for(const h of [...(__nexusHandlers.get(n)||[])]) { try { h(safe); } catch(e) { console.warn(\"[Nexus/$id] handler failed: \"+String(e)); } } }",
            "function __nexusBind(e,n,m,f) { if(e&&typeof e.subscribe===\"function\") e.subscribe(v=>{ try{if(!f||f(v))__nexusDispatch(n,m(v));}catch(x){console.warn(String(x));} }); }"
        ).joinToString("\n")
        val events = listOf(
            "__nexusBind(world.afterEvents.playerSpawn,\"player.join\",e=>({playerId:e.player.id,name:e.player.name,initialSpawn:!!e.initialSpawn}),e=>!!e.initialSpawn);",
            "__nexusBind(world.afterEvents.playerLeave,\"player.leave\",e=>({playerId:e.playerId,name:e.playerName}));",
            "__nexusBind(world.afterEvents.entitySpawn,\"entity.spawn\",e=>({entityId:e.entity.id,typeId:e.entity.typeId}));",
            "__nexusBind(world.afterEvents.entityDie,\"entity.die\",e=>({entityId:e.deadEntity.id,typeId:e.deadEntity.typeId}));",
            "__nexusBind(world.afterEvents.playerBreakBlock,\"block.break\",e=>({playerId:e.player.id,blockId:e.brokenBlockPermutation.type.id,x:e.block.location.x,y:e.block.location.y,z:e.block.location.z}));",
            "__nexusBind(world.afterEvents.playerPlaceBlock,\"block.place\",e=>({playerId:e.player.id,blockId:e.block.typeId,x:e.block.location.x,y:e.block.location.y,z:e.block.location.z}));",
            "__nexusBind(world.afterEvents.itemUse,\"item.use\",e=>({playerId:e.source.id,itemId:e.itemStack.typeId}));",
            "system.runInterval(()=>__nexusDispatch(\"world.tick\",{tick:system.currentTick}),1);"
        ).joinToString("\n")
        return prefix + "\n" + source + "\n" + events + "\n"
    }

    private fun definition(
        zip: ZipFile,
        entry: ZipEntry,
        path: String,
        root: File,
        folder: String,
        kind: String,
        textureNames: Set<String> = emptySet()
    ) {
        require(path.endsWith(".json", true)) { "Data definition must be JSON: $path" }
        val src = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
        require(src.toByteArray(Charsets.UTF_8).size <= 256 * 1024) { "Definition too large: $path" }
        val j = JSONObject(src)
        val key = when(kind) { "item" -> "minecraft:item"; "block" -> "minecraft:block"; "entity" -> "minecraft:entity"; else -> "" }
        val out = when {
            kind == "recipe" -> { require(j.has("minecraft:recipe_shaped") || j.has("minecraft:recipe_shapeless")) { "Recipe must use a Bedrock recipe schema: $path" }; j }
            j.has(key) -> j
            kind == "item" -> {
                val c = j.optJSONObject("components") ?: JSONObject()
                if (!c.has("minecraft:max_stack_size")) c.put("minecraft:max_stack_size", 64)
                if (!c.has("minecraft:icon")) {
                    val suggested = id(j, path).substringAfter(':').substringAfterLast('/')
                    c.put("minecraft:icon", if (suggested in textureNames) suggested else "apple")
                }
                JSONObject().put("format_version","1.21.80").put(key,JSONObject()
                    .put("description",JSONObject().put("identifier",id(j,path)).put("menu_category",JSONObject().put("category","items")))
                    .put("components",c))
            }
            kind == "block" -> {
                val c = j.optJSONObject("components") ?: JSONObject()
                if (!c.has("minecraft:geometry")) c.put("minecraft:geometry","minecraft:geometry.full_block")
                if (!c.has("minecraft:material_instances")) {
                    val suggested = id(j, path).substringAfter(':').substringAfterLast('/')
                    val texture = if (suggested in textureNames) suggested else "stone"
                    c.put("minecraft:material_instances", JSONObject().put("*", JSONObject().put("texture", texture).put("render_method", "opaque")))
                }
                JSONObject().put("format_version","1.21.80").put(key,JSONObject()
                    .put("description",JSONObject().put("identifier",id(j,path)).put("menu_category",JSONObject().put("category","construction")))
                    .put("components",c))
            }
            else -> {
                val c = j.optJSONObject("components") ?: JSONObject()
                if (!c.has("minecraft:type_family")) c.put("minecraft:type_family",JSONObject().put("family",JSONArray().put("nexus_custom").put("mob")))
                if (!c.has("minecraft:health")) c.put("minecraft:health",JSONObject().put("value",20).put("max",20))
                if (!c.has("minecraft:physics")) c.put("minecraft:physics",JSONObject())
                JSONObject().put("format_version","1.21.80").put(key,JSONObject()
                    .put("description",JSONObject().put("identifier",id(j,path)).put("is_spawnable",true).put("is_summonable",true).put("is_experimental",false))
                    .put("components",c))
            }
        }
        writeJson(File(root,"$folder/${path.substringAfter("data/$folder/")}"),out)
    }

    private fun dimension(zip: ZipFile, entry: ZipEntry, path: String, root: File) {
        val j = JSONObject(zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() })
        val identifier = id(j,path)
        val minY = j.optInt("minY",-64); val height = j.optInt("heightRange",384)
        require(minY in -512..512 && height in 16..1024 && minY+height<=512) { "Invalid dimension height." }
        val c = JSONObject().put("minecraft:generation",JSONObject().put("generator_type","void"))
            .put("minecraft:dimension_height",JSONObject().put("min_y",minY).put("height_range",height))
            .put("minecraft:default_biome",JSONObject().put("biome",j.optString("defaultBiome","minecraft:plains")))
        if (!j.isNull("cloudHeight")) c.put("minecraft:clouds",JSONObject().put("height",j.optInt("cloudHeight",128)))
        val out = JSONObject().put("format_version","1.21.80").put("minecraft:dimension",JSONObject()
            .put("description",JSONObject().put("identifier",identifier)).put("components",c))
        writeJson(File(root,"dimensions/${identifier.replace(':','/')}.json"),out)
    }

    private fun id(j: JSONObject,path: String): String {
        val value = j.optString("id",j.optString("identifier","")).trim()
        require(value.matches(Regex("[a-z0-9_.-]{1,64}:[a-z0-9_./-]{1,128}")) &&
            value.substringAfter(':').split('/').none { it.isBlank() || it=="." || it==".." }) { "Invalid namespaced id in $path" }
        return value
    }

    private fun copy(zip: ZipFile, entry: ZipEntry, file: File, root: File) {
        val dest = file.canonicalFile
        require(dest.path.startsWith(root.canonicalPath + File.separator)) { "Unsafe output path." }
        val parent = dest.parentFile ?: error("Invalid output path.")
        check(parent.isDirectory || parent.mkdirs()) { "Could not create output directory." }
        zip.getInputStream(entry).use { input -> dest.outputStream().buffered().use { output -> input.copyTo(output) } }
    }
    private fun writeJson(file: File, j: JSONObject) {
        val parent = file.parentFile ?: error("Invalid JSON path.")
        check(parent.isDirectory || parent.mkdirs()) { "Could not create output directory." }
        file.writeText(j.toString(2) + "\n", Charsets.UTF_8)
    }
    private fun installResourcePack(
        root: File,
        id: String,
        sourceManifest: JSONObject,
        entries: List<Pair<ZipEntry, String>>,
        zip: ZipFile
    ) {
        val packs = File(root, "resource_packs")
        check(packs.isDirectory || packs.mkdirs()) { "Could not create resource_packs." }
        val target = File(packs, "nexus-$id").canonicalFile
        require(target.path.startsWith(packs.canonicalPath + File.separator)) { "Unsafe resource pack path." }
        require(!target.exists()) { "A resource pack for $id is already installed." }
        val staging = File(packs, ".nexus-$id-${UUID.randomUUID()}").canonicalFile
        check(staging.mkdirs()) { "Could not create resource-pack staging directory." }
        try {
            entries.forEach { (entry, path) ->
                val relative = safe(path.removePrefix("assets/"))
                if (relative.isNotBlank()) copy(zip, entry, File(staging, relative), staging)
            }
            writeTextureAtlas(entries, staging, "blocks", "terrain_texture.json")
            writeTextureAtlas(entries, staging, "items", "item_texture.json")
            val packId = uuid("resources:$id")
            writeJson(File(staging, "manifest.json"), JSONObject()
                .put("format_version", 2)
                .put("header", JSONObject()
                    .put("name", sourceManifest.optString("name", id) + " · Nexus Resources")
                    .put("description", sourceManifest.optString("description", "Nexus BDMod resources"))
                    .put("uuid", packId).put("version", versionArray()).put("min_engine_version", JSONArray().put(1).put(21).put(80)))
                .put("modules", JSONArray().put(JSONObject()
                    .put("type", "resources").put("uuid", uuid("resource-module:$id")).put("version", versionArray()))))
            check(staging.renameTo(target)) { "Could not finalize resource pack." }
            activate(root, target, "world_resource_packs.json")
        } catch (error: Throwable) {
            staging.deleteRecursively()
            target.deleteRecursively()
            throw error
        }
    }

    private fun writeTextureAtlas(
        entries: List<Pair<ZipEntry, String>>,
        packRoot: File,
        folder: String,
        atlasName: String
    ) {
        val atlasFile = File(packRoot, "textures/$atlasName")
        val existing = if (atlasFile.isFile) runCatching {
            JSONObject(atlasFile.readText(Charsets.UTF_8)).optJSONObject("texture_data") ?: JSONObject()
        }.getOrDefault(JSONObject()) else JSONObject()
        val candidates = entries.filter { (_, path) ->
            path.startsWith("assets/textures/$folder/") && path.endsWith(".png", true)
        }
        val grouped = candidates.groupBy { File(it.second).nameWithoutExtension }
        grouped.forEach { (name, files) ->
            if (files.size == 1 && !existing.has(name) && name.matches(Regex("[A-Za-z0-9_.-]{1,96}"))) {
                val path = files.single().second.removePrefix("assets/").removeSuffix(".png")
                existing.put(name, JSONObject().put("textures", path))
            }
        }
        if (existing.length() > 0) {
            writeJson(atlasFile, JSONObject().put("resource_pack_name", "nexus").put("texture_name", if (folder == "blocks") "atlas.terrain" else "atlas.items").put("padding", 8).put("num_mip_levels", 4).put("texture_data", existing))
        }
    }

    private fun activate(root: File, pack: File, activationFile: String) {
        val header = JSONObject(File(pack, "manifest.json").readText(Charsets.UTF_8)).getJSONObject("header")
        val worlds = File(root, "minecraftWorlds")
        worlds.listFiles()?.filter { it.isDirectory && File(it, "level.dat").isFile }?.forEach { world ->
            val file = File(world, activationFile)
            val array = if (file.isFile) runCatching { JSONArray(file.readText(Charsets.UTF_8)) }.getOrDefault(JSONArray()) else JSONArray()
            if ((0 until array.length()).none { array.optJSONObject(it)?.optString("pack_id") == header.getString("uuid") }) {
                array.put(JSONObject().put("pack_id", header.getString("uuid")).put("version", header.getJSONArray("version")))
                file.writeText(array.toString(2), Charsets.UTF_8)
            }
        }
    }
    private fun uuid(v:String)=UUID.nameUUIDFromBytes(("nexus:"+v).toByteArray(Charsets.UTF_8)).toString()
    private fun versionArray()=JSONArray().put(1).put(0).put(0)
    private fun safe(raw:String):String {
        require(raw.isNotBlank()&&!raw.startsWith("/")&&!raw.contains('\\')) { "Unsafe BDMod path." }
        val p=raw.split('/'); require(p.none { it.isBlank()||it=="."||it==".." }) { "Unsafe BDMod path." }
        return p.joinToString("/")
    }
}