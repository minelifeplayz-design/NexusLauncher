# Nexus BDMod Architecture

**Status:** architecture proposal. The v1 ZIP importer exists, but the native runtime, game API bridge, component registry and SDK described here are not implemented yet. Do not treat the illustrative API as a working SDK until its ABI is frozen and built.

## 1. Core design decisions

1. `.bdmod` is a versioned ZIP container, not an executable format.
2. Kotlin owns Android UI, file selection, installation, profiles and lifecycle coordination.
3. C++20 is the primary native-mod language. It is the practical choice for Android NDK libraries, low-level game-process integration, predictable performance, JNI boundaries and a C-compatible plugin ABI.
4. The Nexus runtime exposes a stable C ABI at the binary boundary. C++ SDK wrappers sit on top. This avoids exposing compiler-specific C++ ABI details to third-party mods.
5. Content-only Bedrock packs remain content packs. Native BDMods are for capabilities that cannot be expressed through supported Bedrock pack APIs. A future hybrid package may contain both, but content is never silently treated as native code.
6. No package executes during import. Native code executes only after an explicit enable action, compatibility checks and a user trust decision.

## 2. Languages and responsibilities

| Layer | Language | Responsibility |
|---|---|---|
| Android launcher | Kotlin | Compose UI, APK/version profiles, package import, permissions, settings and process lifecycle |
| Runtime bridge | C++20 + JNI | Native library loading, game-process bridge, ABI and lifecycle |
| Public mod SDK | C++20 headers over a stable C ABI | Mod entrypoint, events, registry, systems, components, commands, UI and storage |
| Manifest/config | JSON | Metadata, compatibility, entrypoints, declared capabilities and defaults |
| Optional scripting (later) | Lua or WebAssembly/WASI-style sandbox | Small gameplay rules and data-driven scripts where the runtime can safely expose a restricted API |
| Build tooling | CMake + Android NDK | Compile arm64-v8a shared libraries and package them |

**Why C++20:** it is not universally “the most powerful language,” but it best matches this project’s native Android/game-runtime requirements. C++ can call low-level native interfaces and compile to Android `.so` libraries. Kotlin remains better for Android application code. A future script layer can make simple mechanics easier without requiring every creator to write C++.

Do not expose arbitrary JNI internals or C++ standard-library objects across the plugin boundary. Use versioned C structs, opaque handles, fixed-width integers, explicit ownership and function tables.

## 3. Package structure

A native BDMod package:

```text
example.bdmod                     # ZIP archive, renamed .bdmod
├── manifest.json                 # required, package root
├── native/
│   └── arm64-v8a/
│       └── libexample.so         # required native entrypoint for this ABI
├── content/                      # optional supported Bedrock content
│   ├── behavior_packs/
│   │   └── ExampleBP/
│   │       ├── manifest.json
│   │       ├── items/
│   │       ├── entities/
│   │       ├── blocks/
│   │       └── scripts/
│   └── resource_packs/
│       └── ExampleRP/
│           ├── manifest.json
│           ├── textures/
│           ├── models/
│           ├── render_controllers/
│           └── texts/
├── config/
│   ├── defaults.json
│   └── schema.json
├── assets/
│   └── icon.png
├── licenses/
│   └── THIRD_PARTY_NOTICES.txt
└── README.md
```

The package may omit `content/` for native-only mods. Content-only packages should eventually use a distinct `kind: content` and must not require or load a native library. The current v1 importer accepts `kind: native` only.

## 4. Manifest contract

Illustrative future manifest (the current importer accepts the native subset):

```json
{
  "format": "nexus-bdmod",
  "format_version": 1,
  "id": "com.example.examplemod",
  "name": "Example Mod",
  "version": "1.0.0",
  "author": "Example Author",
  "description": "Example native and content extension.",
  "kind": "native",
  "runtime": { "id": "nexus-preloader", "api": 1 },
  "minecraft": {
    "versions": ["1.21.*"],
    "edition": "bedrock"
  },
  "platform": {
    "os": ["android"],
    "abis": ["arm64-v8a"]
  },
  "entrypoints": {
    "native": {
      "arm64-v8a": "native/arm64-v8a/libexample.so"
    },
    "content": [
      "content/behavior_packs/ExampleBP",
      "content/resource_packs/ExampleRP"
    ]
  },
  "capabilities": [
    "registry.items",
    "registry.blocks",
    "events.entity",
    "world.read",
    "world.write"
  ],
  "dependencies": [],
  "config": {
    "defaults": "config/defaults.json",
    "schema": "config/schema.json"
  },
  "icon": "assets/icon.png"
}
```

Manifest fields are declarations, not a security sandbox. Native code has the process's privileges. Capabilities support transparency, compatibility checks and future API gating; they do not constrain malicious native code by themselves.

## 5. Registration model

The runtime must create one mod context per loaded mod. During `on_load`, a mod registers definitions and callbacks through a versioned SDK function table. Registration is staged: validate every identifier and dependency first, then publish the batch atomically. If any definition fails, roll back the entire mod's pending registrations.

### Identifier rules

Use namespaced identifiers: `namespace:name`, for example `nexus:steel_pickaxe` or `example:crystal_ore`. A mod may register only identifiers under its own namespace unless an explicit extension/override API grants otherwise. Never silently replace a vanilla or another mod's identifier.

### Registration phases

1. **Discover:** read manifests and dependency graph.
2. **Resolve:** check game version, runtime API, ABI, required dependencies and conflicts.
3. **Load:** load the shared library and resolve the versioned entrypoint.
4. **Declare:** register items, blocks, entities, components, systems, events, recipes and commands into a private transaction.
5. **Validate:** validate schemas, references, identifiers, permissions and cross-mod dependencies.
6. **Commit:** atomically publish registries before the world/session begins.
7. **Run:** dispatch events and systems on their documented threads.
8. **Stop:** stop scheduling callbacks, unregister handles, release resources and unload only when no code can still be executing.

Late registration after the world starts should be rejected unless a specific registry explicitly supports safe runtime mutation.

## 6. Core registries and custom components

The Nexus SDK should expose these logical registries. The exact backing implementation depends on which Bedrock engine interfaces can be safely and legally integrated.

| Registry | Example | Purpose |
|---|---|---|
| Item | `example:hammer` | Item definition, icon, stack/durability and supported behavior |
| Block | `example:tin_ore` | Block definition, states, material and supported interactions |
| Entity | `example:stone_golem` | Entity definition and component composition |
| Component schema | `example:heat_source` | Typed data attached to supported objects |
| System | `example:heat_tick` | Scheduled gameplay logic |
| Event | `example:on_block_broken` | Subscribe to supported game events |
| Recipe | `example:tin_ingot` | Crafting/smelting data when supported |
| Command | `example:give_wrench` | Registered developer/player command with permission |
| UI | `example:mod_settings` | Supported in-game screen/menu contributions |
| Asset | `example:hammer_icon` | Namespaced textures, models, sounds and localization |

### Component schema

A custom component is a typed schema plus lifecycle/event behavior, not an arbitrary pointer attached to a game object. Example conceptual declaration:

```cpp
// Illustrative SDK pseudocode; not part of a released/implemented SDK.
registry.components().define({
    .id = "example:heat_source",
    .version = 1,
    .fields = {
        field::float32("temperature", 20.0f, 0.0f, 5000.0f),
        field::float32("radius", 4.0f, 0.0f, 64.0f),
        field::boolean("active", true)
    }
});
```

Component fields must be schema-validated, bounded and serializable. Persisted component data needs a schema version and migration callback. Never persist raw pointers, C++ object layouts or engine addresses.

### Item and block registration

Definitions should separate data from behavior. Data includes identifier, display name key, texture/model references, stack limit, durability, material, block states and tags. Behavior is attached through supported component/event APIs. Content-pack definitions should be preferred when they already express the feature; native registration is reserved for missing capabilities.

## 7. Systems, events and mechanics

A system declares:
- a stable namespaced ID;
- execution phase (world tick, entity tick, UI/input, or asynchronous worker);
- tick interval or event triggers;
- required capabilities;
- bounded work budget;
- callback and shutdown handler.

The runtime must never run arbitrary mod callbacks on the Android UI thread. Game-state access is restricted to the game thread unless an API explicitly documents thread safety. Background tasks receive immutable snapshots and enqueue changes for the game thread.

Example conceptual system:

```cpp
// Illustrative pseudocode only.
systems.register_tick("example:temperature", TickPhase::World, 4,
    [](WorldView world, CommandBuffer commands) {
        // Read a bounded snapshot; queue mutations rather than changing
        // engine memory directly from an uncontrolled worker.
    });
```

The SDK should provide command buffers for deferred changes, event subscriptions with RAII/unsubscribe handles, deterministic ordering, cancellation and per-mod error isolation.

## 8. Stable native plugin ABI

The shared library exports one C symbol, for example:

```cpp
extern "C" BDModStatus bdmod_query_api(
    uint32_t host_api_version,
    BDModHostApi* out_host_api);

extern "C" BDModStatus bdmod_register(
    const BDModHostApi* host,
    BDModRegistration* out_registration);
```

These are design examples, not implemented symbols. The final contract must use `extern "C"`, fixed-width types, struct-size/version fields, opaque handles and function pointers. Do not pass STL containers, exceptions, RTTI objects, `std::string`, or ownership-sensitive C++ types across the ABI.

Recommended lifecycle:
- `query_api`: negotiate host API and feature flags.
- `on_load`: allocate mod-owned state and declare registrations.
- `on_enable`: activate subscriptions/systems after successful registry commit.
- `on_disable`: stop callbacks and release gameplay hooks.
- `on_unload`: free remaining mod-owned state.

Every callback boundary catches exceptions inside the mod shim; exceptions must never cross the C ABI. A crash cannot always be contained in-process, so Nexus needs a safe mode that disables the last-enabled native mod on next startup.

## 9. Build system and SDK distribution

- CMake + Android NDK, C++20.
- Initial target: `arm64-v8a`; add other ABIs only after the game runtime supports and tests them.
- Produce one shared object per ABI.
- Ship SDK headers, CMake helper package, sample mods and a versioned API compatibility table.
- Build reproducibly in CI; record compiler/NDK version, API level, ABI and hashes.
- Do not bundle Minecraft proprietary libraries or assets in the public SDK/package template.

## 10. Runtime threading and safety

- Importing/unpacking never executes code.
- Native mods are trusted executable code, not sandboxed apps.
- Require explicit first-run trust confirmation and show publisher, capabilities, version and library hash.
- Reject unsigned/untrusted native packages by default in a future hardened release, or make the risk explicit while signature support is being developed.
- Bound archive sizes, file counts, JSON sizes, string lengths, registrations and per-tick work.
- Validate all package paths; never extract outside the private staging directory.
- Catch mod callback failures, disable the failing mod where possible, write crash diagnostics and preserve a recovery mode.
- Do not promise hot-unload of native libraries unless the runtime can prove there are no outstanding function pointers, callbacks or threads.

## 11. Versioning and dependencies

Keep these versions independent:
- `format_version`: ZIP/manifest schema.
- `runtime.api`: Nexus native host ABI.
- `sdk.version`: authoring headers/tooling release.
- `minecraft.versions`: tested Bedrock versions.

Dependencies should specify package ID and version range. Resolve a directed acyclic graph before loading; reject cycles, missing required dependencies and conflicting exclusive registrations. Optional dependencies may be absent and must be feature-checked.

## 12. Implementation roadmap

### Phase A — Package specification
- Freeze manifest schema and JSON schema.
- Add package validator tests and fixture archives.
- Add content-only package handling separately from native loading.
- Add install/uninstall/update and per-profile mod directories.

### Phase B — Native runtime foundation
- Build a Nexus-owned native host library and JNI bridge.
- Define the stable C ABI and SDK headers.
- Load a test-only native mod that logs lifecycle callbacks without touching Minecraft internals.
- Verify load/disable/exit and crash recovery.

### Phase C — Game API bridge
- Identify and validate supported Bedrock integration points for the exact licensed game build.
- Implement a small, version-gated API surface.
- Add one safe event and one data registry end-to-end.
- Do not advertise custom engine item/block registration until it is actually working in-game.

### Phase D — Creator SDK
- CMake template, sample item/block/entity mods, config schema, event/system examples, docs and CI packaging.
- Optional Lua scripting only after native API and security model are stable.

### Phase E — Advanced features
- Component serialization/migrations, recipes, commands, UI, networking, animation/render hooks and mod dependencies, each gated by tested runtime capabilities.

## 13. Critical feasibility boundary

Bedrock resource/behavior packs have documented content mechanisms, but arbitrary native registration of new engine items, blocks, entity components or internal systems is not automatically available merely because a launcher can load a `.so`. Those features require real engine integration points, and some may be unavailable or change between Minecraft builds. The SDK must expose only capabilities that have been implemented and tested for each supported version. Never market a registry as working based only on a manifest or header declaration.


---

## 14. Revised JSON-first v1 direction

The detailed authoring contract is now defined in [BDMOD_DEVELOPER_SPEC.md](BDMOD_DEVELOPER_SPEC.md). That specification supersedes the earlier single-library examples in sections 3–9 above wherever they conflict.

The canonical v1 direction is:
- JSON-first definitions for items, blocks, entities, components, systems, dimensions, biomes, world generation, recipes, loot, effects, UI and configuration.
- Zero or more native modules per package. A module is a separate ABI-specific shared library with its own ID, dependencies, load order and activation state.
- Data-only, native-only and hybrid package kinds.
- Global launcher profiles that apply enabled mods to every world launched with that profile; activation is not stored as a per-world toggle.
- Capability negotiation against the exact Bedrock build. A declared registry is not implemented until a tested game bridge exists.

The current archive importer remains an early implementation and does not yet parse this complete contract. The current profile store and JSON catalog are launcher-side foundations; neither injects definitions into Minecraft. See the developer specification's implementation boundary and conformance checklist before claiming runtime support.
