# BDMod native gameplay modules

## What is live in this version

The Nexus Bedrock Client uses the pinned LeviLaunchroid Android runtime. Its real launch path scans the selected game's per-profile `mods/` directory and loads compatible modules declared as `type: "preload-native"`. The BDMod importer now translates the native part of a single `.bdmod` into that directory and its runtime manifest. The module is loaded by the client native loader on the next game launch.

This is the first BDMod path that can execute actual gameplay-mod code inside the Bedrock client. It is a native module path, not a claim that every Nexus JSON schema, JavaScript event handler, dimension declaration or shader is already connected to the game.

## Package manifest

A native module needs an explicit permission and one shared object for every ABI it supports:

```json
{
  "formatVersion": 1,
  "id": "example.native-hud",
  "name": "Example Native HUD",
  "version": "1.0.0",
  "description": "A native module built for the Nexus Bedrock Client.",
  "capabilities": ["native.code"],
  "native": {
    "entries": {
      "arm64-v8a": "native/arm64-v8a/libexample_native_hud.so"
    },
    "minecraftVersions": ["1.21.*"]
  }
}
```

The package layout remains one unified root:

```text
example-native-hud.bdmod
├── nexus.json
├── native/
│   └── arm64-v8a/
│       └── libexample_native_hud.so
├── assets/
├── config/
├── data/
├── scripts/
└── rendering/
```

The `native.entries` map must use one of `arm64-v8a`, `armeabi-v7a`, `x86_64`, or `x86`. Every referenced path must exist under `native/<abi>/`, and every `.so` in that folder must be declared. The current importer selects the first ABI supported by the device. Keep the native module self-contained; dependent shared libraries are not yet staged as independent runtime libraries.

## Build the native module

Use the Android native-mod SDK supported by the pinned client runtime, not a generic Linux or desktop Bedrock plugin. The upstream runtime checkout includes `examples/full-cpp-mod`; the SDK provides lifecycle registration, the Mod Menu, floating buttons and HUD drawing. The upstream Android native-mod documentation is at:

- https://docs.levimc.org/LeviLamina/developer_guides/android/
- https://github.com/LiteLDev/LeviLaunchroid/tree/cc5c7bc6eac48f1e82adf705b8b5f63ba0883247/examples/full-cpp-mod

Build a shared library against the same Preloader Android SDK / runtime ABI and the Minecraft versions you declare. Copy the output into `native/<abi>/`, update `nexus.json`, then use Nexus's built-in builder to validate and package the project. The builder can package a declared precompiled `.so`; it does not yet bundle an on-device C++/NDK compiler or compile C++ source itself. Missing compiler toolchains are reported rather than being represented as successful builds.

## Install and launch

1. Install and open **Nexus Bedrock Client**.
2. Import a licensed Minecraft APK/APKS and give the game instance a unique profile ID, such as `survival_26_60`.
3. From Nexus Launcher, choose **Install native gameplay module in Bedrock Client**, select the `.bdmod`, and approve the native-code permission after reviewing its source.
4. The importer checks the package identity, paths, ABI, version patterns, and size limits. It installs into the selected profile's `mods/<mod-id>/` directory.
5. Launch that profile. The real Bedrock client's native mod loader checks its compatibility patterns and loads the module.

The module executes native code in the game process. It can crash the game or access process data, so only install code you trust. Removing the module from the selected profile's native mod folder prevents it from loading on the next launch.

## Current limits

- Script-only and data-only BDMods can be translated into a Bedrock behavior pack. The supported `api.on` events (player join/leave, entity spawn/death, block break/place, item use, and world tick) are bridged to the live Bedrock Script API and handlers receive bounded JSON objects, not serialized JSON strings. Existing worlds are activated during install and pack activation is refreshed when the client starts.
- Files under `assets/` are copied into a generated Bedrock resource pack, with texture atlases generated for unique PNG basenames under `assets/textures/blocks/` and `assets/textures/items/`. Generated simple item/block definitions use matching texture basenames where available. This is convention-based and not a full resource/geometry/material conversion pipeline. This generated script runs in Bedrock's own Script API, not in the companion Rhino process.
- Native `.so` loading is wired to the selected profile's native loader. Actual gameplay changes depend on the module being compiled correctly for the pinned runtime and the selected Minecraft version.
- Current import supports one primary native library per `.bdmod`; dependent shared-library staging and native module updates/uninstall UI still need work.
- JavaScript entrypoints in the companion BDMod engine are not yet invoked by native game events. Companion event subscriptions are not the live Bedrock event bus.
- Declarative items, blocks, entities, recipes and basic dimension definitions are translated into Bedrock behavior-pack files where their schemas fit the pinned target. This is a best-effort adapter, not proof of in-game registration; textures/resource-pack conversion, complex entity behavior, experimental world-generation settings and cross-version dimension schemas remain incomplete.
- GLSL files and local effect declarations are packaged but are not compiled or rendered. The pinned LeviLaunchroid source wraps the installed Minecraft client and does not provide the Minecraft renderer source or a supported per-effect render hook. A genuine renderer adapter requires a version-specific native renderer hook or an officially supported resource/material pipeline; this must not be faked as a launcher-side API.
- The built-in compiler packages precompiled native artifacts but does not compile C/C++ source on-device. The pinned runtime repository provides a native-mod SDK/example but not an Android-hosted Clang/LLD toolchain and target sysroot. A real compiler path requires a compatible toolchain package, pinned Preloader SDK headers/libraries, ABI-specific linker configuration, sandboxing and output validation.
