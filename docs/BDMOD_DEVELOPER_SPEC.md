# Nexus BDMod Developer Specification

**Status:** Complete target contract for the BDMod authoring/runtime platform. This describes the intended system, not features already proven to work in the current launcher. A capability is usable only when the Nexus runtime implements and reports it for the selected Minecraft build.

## 1. Product contract

BDMod is a ZIP package with a JSON-first authoring model. Creators do not need C++ merely to define items, blocks, entities, components, dimensions, recipes, loot, world generation or configuration. Native libraries are optional extensions for behavior that cannot be expressed by the declarative engine or supported Bedrock content APIs.

A package may contain zero, one or many Android ELF shared libraries (.so). Each module has its own ID, ABI-specific path, dependencies, load order, enable state and lifecycle. Authors can split core logic, world generation, rendering, AI, audio and other independent subsystems into separate modules. The runtime loads only enabled modules and their dependencies.

Nexus owns a global mod profile. Every enabled package and its configuration apply to every world launched with that profile. Users do not activate the same mod in each world's Bedrock settings. World-specific overrides may exist as an optional advanced feature, but never replace the profile-wide default.

## 2. Language model

| Purpose | Format | Required |
|---|---|---|
| Manifest, metadata, dependencies, modules | JSON | Yes |
| Items, blocks, entities, components, dimensions, recipes, systems | JSON | No, but preferred |
| Configuration and settings UI schema | JSON | Optional |
| Textures, geometry, sounds, animations, localization | Assets / supported Bedrock formats | As needed |
| Advanced native extensions | Android .so libraries | Optional |
| High-level scripts | Sandboxed script format, only if runtime provides it | Optional |

JSON is declarative data, not a general-purpose programming language. It describes definitions and connects them to runtime-provided component types and operations. Arbitrary algorithms require a native module or a future sandboxed script engine. Native modules are trusted executable code, not sandboxed.

C++20 is the recommended implementation language for native extensions, but JSON-only creators do not need it. The plugin boundary must be a versioned C ABI with fixed-width fields, opaque handles and function tables.

## 3. Package layout

~~~text
example.bdmod
├── manifest.json
├── config/
│   ├── defaults.json
│   ├── schema.json
│   └── profiles/default.json
├── definitions/
│   ├── items/ blocks/ entities/ components/
│   ├── dimensions/ biomes/ features/ feature_rules/
│   ├── structures/ recipes/ loot_tables/ spawn_rules/
│   ├── functions/ tags/ damage/ effects/
│   ├── particles/ animations/ render_controllers/
│   ├── UI/ world/
├── assets/
│   ├── textures/ models/ sounds/ particles/ fonts/ texts/
├── content/
│   ├── behavior_packs/
│   └── resource_packs/
├── native/arm64-v8a/
│   ├── libcore.so
│   ├── libworldgen.so
│   └── librender.so
├── licenses/
└── README.md
~~~

All paths are package-relative, normalized with forward slashes and confined to the archive root. Import rejects traversal, duplicate paths, symlinks, excessive entry counts, oversized expanded data and malformed JSON. Import never executes native code.

## 4. Manifest contract

The manifest is the authoritative package index. It declares module libraries, data roots, dependencies, compatibility, capabilities, permissions, config and defaults. Modules are a list, not a single library slot.

Example:

~~~json
{
  "format": "nexus-bdmod",
  "format_version": 1,
  "id": "com.example.etherlands",
  "name": "Etherlands",
  "version": "1.0.0",
  "author": "Example Studio",
  "description": "A dimension and exploration expansion.",
  "kind": "hybrid",
  "runtime": { "id": "nexus-runtime", "api": { "min": 1, "max": 1 } },
  "minecraft": { "edition": "bedrock", "versions": [">=1.21.80 <1.22.0"] },
  "platform": { "os": ["android"], "abis": ["arm64-v8a"] },
  "dependencies": [
    { "id": "com.nexus.base_api", "version": ">=1.0.0", "optional": false }
  ],
  "entrypoints": {
    "modules": [
      {
        "id": "core",
        "libraries": { "arm64-v8a": "native/arm64-v8a/libcore.so" },
        "required": true,
        "enabled_by_default": true,
        "load_order": 100,
        "depends_on": []
      },
      {
        "id": "worldgen",
        "libraries": { "arm64-v8a": "native/arm64-v8a/libworldgen.so" },
        "required": false,
        "enabled_by_default": true,
        "load_order": 200,
        "depends_on": ["core"]
      }
    ],
    "data": ["definitions/", "assets/", "content/"]
  },
  "registries": ["items", "blocks", "entities", "components", "dimensions", "biomes", "features", "recipes", "loot_tables", "systems"],
  "capabilities": ["world.read", "world.write", "registry.custom_components", "dimension.register", "entity.spawn", "asset.register"],
  "configuration": {
    "defaults": "config/defaults.json",
    "schema": "config/schema.json",
    "scope": "global"
  },
  "icon": "assets/icon.png"
}
~~~

Kinds are native, data or hybrid. A data-only package has an empty modules list and must not need a native library. Native-only packages need no definitions folder. Hybrid packages combine both.

## 5. JSON registries and definition families

Every definition has a namespaced ID (example: etherlands:glowstone_ore), type, schema version, optional tags and explicit references. The loader scans declared roots, parses files, resolves references, validates schemas and dependencies, then commits registrations atomically.

### Items
Support identifiers, localization keys, icon/texture references, category, stack size, durability, rarity, tags, use duration, cooldown, hand/animation behavior, projectile references, food properties, armor/equipment slots, repair ingredients, enchantability and component attachments.

### Blocks
Support material, map color, hardness, blast resistance, friction, light emission/opacity, collision and selection shapes, geometry, textures, sound groups, placement/break behavior, states/properties, tags, drops, loot table, tool requirements, power/redstone behavior where supported, ticking and components.

### Entities
Support identity, family, dimensions, collision, health, attributes, movement, navigation, target selection, sensors, goals/behaviors, damage handling, equipment, inventory, interaction, breeding, taming, riding, projectiles, effects, animation controllers, render controllers, spawn rules, loot, persistence and component groups.

### Custom components
A custom component is a JSON-defined typed schema and attachment rule. Field types include boolean, integer, number, string, vector2, vector3, identifier, enum, array and object. Each field can specify default, bounds, validation and description. Components declare persistence, replication, migration version, allowed targets and event bindings.

Example:

~~~json
{
  "format": "nexus-component",
  "schema_version": 1,
  "id": "etherlands:heat_source",
  "target": ["block", "entity", "item"],
  "fields": {
    "temperature": { "type": "number", "default": 20, "min": 0, "max": 5000 },
    "radius": { "type": "number", "default": 4, "min": 0, "max": 64 },
    "active": { "type": "boolean", "default": true }
  },
  "events": { "on_tick": "etherlands:systems/heat_tick" },
  "persistence": "world_save",
  "replication": "server_authoritative"
}
~~~

A component schema requires no native library. Its handler can target a JSON system, supported behavior-pack function or native export. Unknown component types or unsupported target kinds must fail validation, never be silently ignored.

### Systems and event graph
Systems declare ID, phase, priority, cadence, event subscriptions, capabilities, execution budget and implementation reference. JSON can compose supported built-in operations such as set component, apply effect, spawn entity, play sound, emit event, schedule task, test condition, branch, sequence and weighted random choice. Arbitrary algorithms need native or sandboxed script code.

The graph engine must type-check nodes, bound work, detect cycles and prohibit unbounded loops, arbitrary reflection and unrestricted file/network access.

### Dimensions
Dimensions are first-class JSON definitions. The target model includes:
- stable dimension ID and display name;
- coordinate bounds/scale and gravity;
- time/daylight cycle, ambient light, sky/fog and weather;
- biome source and distribution;
- terrain generator, noise settings, vertical range and surface rules;
- structures, features, ores, caves and spawn distributions;
- sea level, fluids, temperature and precipitation;
- portal/entry/exit rules and travel costs;
- respawn, bed/anchor rules and death behavior;
- environmental damage, effects and soundscape;
- entity spawn filters and difficulty scaling;
- dimension-specific rules and tags.

Custom dimensions are not guaranteed by JSON alone. They require real hooks into Bedrock dimension and world-generation systems. Nexus must expose a capability matrix per Minecraft build and reject definitions requiring unavailable hooks.

### Additional reserved definition families
Biomes, noise settings, terrain/surface rules, placed features, feature rules, structures and structure sets; shaped/shapeless/furnace/brewing/smithing/custom-station recipes; loot tables, drops and weighted pools; spawn rules; damage types, effects, attributes and enchantments; particles, sounds, animations and controllers; render controllers, geometry and materials; localization, tags, aliases and groups; commands, permissions, key/input bindings and UI; world presets, global rules, progression and achievements; networking channels and synchronized state.

This is a target API catalogue. Every type is versioned and capability-gated; listing a type does not claim it is currently implemented.

## 6. Global profile and Java-style activation

Nexus stores activation outside world saves:

~~~text
files/nexus/profiles/<profile-id>/
├── profile.json
├── enabled-mods.json
├── mod-config/<mod-id>.json
├── mod-state/
└── logs/
~~~

The active profile is selected in the launcher. At game launch Nexus resolves enabled packages, module toggles, dependencies and configs, prepares content overlays and native modules, then starts Minecraft. Every world opened in that session uses the same profile.

Rules:
1. Package enable/disable is global to the selected profile.
2. Required modules cannot be independently disabled.
3. Optional modules can be toggled only if no enabled module depends on them.
4. Disabling a package disables its modules and dependent optional integrations.
5. Registries that must exist before world initialization take effect on next launch, not via unsafe live mutation.
6. Saves record mod IDs and versions for compatibility warnings; saves do not own activation settings.
7. If a world requires a missing mod, warn before loading and provide a safe cancel path.

Example:

~~~json
{
  "profile_version": 1,
  "id": "default",
  "name": "My Mods",
  "mods": {
    "com.example.etherlands": {
      "enabled": true,
      "modules": { "core": true, "worldgen": true },
      "config": "mod-config/com.example.etherlands.json"
    }
  }
}
~~~

## 7. Config system

Each option declares type, default, range, enum choices, visibility condition, restart requirement, category, description, localization key and UI widget hint. Nexus generates the settings UI from the schema. Config is stored per profile and mod, not per world by default. Secrets must not be stored in plain JSON.

## 8. Native module contract

Each module is a separate shared library with stable module ID and one versioned C ABI entrypoint. Runtime validates ELF architecture, hash, ABI version, required symbols and dependencies before loading. Module load order is deterministic topological order: dependencies first, then priority, then module ID. Cycles and missing required dependencies fail activation.

Lifecycle: negotiate host API; load/register into a transaction; validate/commit; enable after hooks are ready; disable callbacks and cancel tasks; unload only after callbacks, threads and function pointers are quiescent. Use fixed-width C structs, opaque handles and function tables. Never pass STL objects or exceptions across ABI. If safe unload cannot be proven, mark restart-required and keep the library mapped until process exit.

## 9. Dependencies, conflicts and overrides

Dependencies use package ID and semantic version ranges. Optional dependencies expose feature flags. Conflicts may target package IDs, modules or exclusive registry IDs. Overrides must explicitly name target, priority and conflict policy. No implicit last-writer-wins replacement of vanilla definitions. Validate the complete graph before loading any library.

## 10. Threading and performance

Game APIs are thread-affine unless explicitly documented otherwise. UI callbacks run on UI thread; world callbacks on game thread; workers receive immutable snapshots and submit bounded command buffers. Systems declare budgets and deterministic ordering. Misbehaving mods can be throttled or disabled. Never run native callbacks on Android's main UI thread.

## 11. Security and trust

Native .so files execute with game-process privileges and are not sandboxed. Import never executes them. Before first activation show publisher, version, modules, requested capabilities, hashes and explicit trust prompt. Data-only packages can use stricter validation and sandboxing. Native package signatures and trusted publisher keys should be implemented before broad public distribution.

## 12. Capability negotiation

Runtime reports a machine-readable capability document for the exact Minecraft build, e.g. registry.custom_items, dimension.custom_generator, render.custom_material and network.custom_channel. Definitions declare required capabilities. Missing required capabilities fail activation with a readable diagnostic. Optional features can be skipped only when explicitly declared optional.

## 13. Errors, migrations and diagnostics

Validate all manifests and definitions before activation. Errors identify file, JSON pointer, mod ID and cause. Registration is transactional. Persisted component/config data is versioned and migrated explicitly. Crash recovery disables the last newly enabled native module and offers safe mode. Logs include game/runtime versions and module hashes without leaking private user data.

## 14. Versioning

Keep package format, native ABI, SDK, Minecraft version and definition schema versions independent. A compatibility declaration is not proof; runtime performs actual checks against a tested compatibility table.

## 15. Required conformance tests

Test malformed/oversized/duplicate/traversal ZIPs; invalid JSON and references; data-only package; one and many modules; dependency ordering, missing dependencies and cycles; optional module toggles; global activation across two worlds; config defaults/validation/reset/migration; component save/load; dimension generation in every claimed build; callback cancellation/threading/budgets; native crash safe mode and unload; upgrade/downgrade/uninstall and save compatibility warnings.

## 16. Honest implementation boundary

The current Nexus foundation has an early ZIP extraction/validation importer for a native-only manifest. It does not yet implement this full manifest, JSON registries, multi-module loading, custom dimension hooks, global profile activation or in-process Minecraft launch. This specification is the target contract; the runtime and engine integration must still be implemented and tested. A document or header cannot substitute for Bedrock engine hooks or prove parity with every Java mod-loader feature.
