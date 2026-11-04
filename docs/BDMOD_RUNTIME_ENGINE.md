# Nexus BDMod Runtime Engine

## What the first engine version does

`BdModEngine` is the private, in-process mod runtime for the Nexus companion app. It:

- validates `.bdmod` archives with `BdModPackage` before installation;
- extracts into a fresh private staging directory and promotes only validated installs;
- checks the manifest and entrypoint, validates data JSON, and rejects unsupported requested capabilities;
- registers data-driven item, block, entity, recipe, effect, biome, dimension and component metadata in a per-mod registry;
- parses custom dimension definitions and validates declarative mixin hook manifests against the versioned Nexus dimension hook catalogue;
- runs JavaScript entrypoints using Rhino with Java class access disabled and an instruction budget;
- exposes a small companion-side script API (`api.log(message)` and `api.on(eventName, handler)`); and
- isolates companion-side handler failures by disabling the failing mod's subscriptions.

The companion engine is not the Bedrock game process. Its JavaScript events are not live Bedrock events.

## Starter script

```javascript
api.log("My First Nexus Mod loaded");
api.on("player.join", function (payloadJson) {
    api.log("Player joined: " + payloadJson);
});
```

`payloadJson` is a JSON string supplied by the host. The event bus does not invent game events: a Bedrock runtime adapter must publish events such as `player.join` when the corresponding real game event occurs.

## Package layout

```text
my-mod.bdmod
├── nexus.json
├── scripts/main.js
├── data/items/*.json
├── data/blocks/*.json
├── data/entities/*.json
├── data/recipes/*.json
├── data/biomes/*.json
├── data/dimensions/*.json
├── hooks/*.json
└── rendering/effects/*.json
```

Content JSON files in the recognized `data/` folders must include a namespaced `id` (or `identifier`) and are stored as metadata in the SDK registry. Hook manifests use fields `id`, `pointId`, optional `priority`, and optional `requiredApiVersion`. The current built-in hook catalogue contains dimension lifecycle, population, environment, hazard, spawn and respawn declaration points. A declaration does not inject code into native game methods.

## Permissions and limits

The engine currently supports only `events.listen`, `content.register`, and `log` capability declarations. Unsupported capabilities cause activation to fail instead of being silently granted. Java interop is disabled in the embedded script context; entrypoint size is limited to 512 KiB, JSON data files to 256 KiB, event payloads to 64 KiB, and script instruction execution is budgeted. These controls reduce risk but are not a substitute for a separate process, OS-level sandbox, review, or malware scanning. Only install mods from sources you trust.

## Native gameplay install path

The companion builder and validator now accept ABI-scoped native modules only when `nexus.json` explicitly declares `native.code` and maps every binary in `native.entries`. The **Install native gameplay module in Bedrock Client** action forwards the package to the client. The client asks for permission, selects a supported device ABI, and installs the module into the selected Minecraft profile's native `mods/<id>/` directory using the manifest format expected by LeviLaunchroid's `ModNativeLoader`. Compatible modules are loaded by the real native loader the next time that game profile launches.

This is an executable-code permission: native modules run inside the Minecraft process. The client checks archive paths, size limits, ABI mapping and declared Minecraft-version patterns, but it is not a malware scanner or process sandbox. Only install trusted modules. The importer currently supports one primary shared object per BDMod.

See [BDMod native gameplay modules](BDMOD_NATIVE_RUNTIME.md) for the package schema, actual SDK build route and limitations.

## Important runtime boundary

The native module path above reaches the real Bedrock client loader for compiled, compatible native mods. The companion Rhino engine remains separate: its JavaScript handlers are not bridged to game events. Data-driven item/block/entity registrations, custom dimension activation, native mixins declared as Nexus JSON, multiplayer replication, and shader compilation/rendering still need their own live game adapters. Registered content and dimensions remain Nexus metadata until those adapters exist.

## Build

The Android project uses the built-in `.bdmod` project builder to validate and package the source folder. The engine loads the resulting `.bdmod` file. Compiler packs for TypeScript, Java/Kotlin, C/C++, C# and Rust are not bundled in this version; those source files can be packaged but are not compiled or executed by this engine. GLSL effects are validated as opt-in declarations and are not yet compiled or rendered in-game.
