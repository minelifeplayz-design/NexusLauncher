# LeviLauncher Android native mod loading — source analysis

This document records what was verified in the uploaded `LeviLauncher-Android-main.zip`, `preloader-android-main.zip`, and the official Android native-mod documentation. It distinguishes archive/import behavior from actual native loading.

## 1. What a .levipack contains

The repository's `examples/full-cpp-mod` is the clearest reference package. Its output is a ZIP-style `.levipack` containing:

- `manifest.json`
- an ARM64 Android shared library such as `libfull_cpp_mod.so`
- optional `config/config.json`
- optional `config/config.schema.json`
- optional icon/resources

Its example manifest uses `type: preload-native` and an `entry` filename. The official guide documents the same layout and identifies `preloader-android` as the SDK.

## 2. Android Java/Kotlin import and load path

### Import

`app/src/main/java/org/levimc/launcher/core/mods/FileHandler.java` accepts supported mod files, recognizes `.mcmod` packages and ZIP packages, validates package contents, and extracts the prepared package into the selected version's mod directory. It handles metadata and overwrite behavior; it does not execute the library during import.

### Discovery and metadata

`core/mods/ModManager.java` scans the selected version's mods directory, reads each root `manifest.json`, tracks enable/order state, and exposes the discovered mod metadata. The Android manifest's `type` is `preload-native` for this loader path.

### Native library loading

`core/mods/ModNativeLoader.java`:

1. obtains enabled mods for the selected `GameVersion`;
2. checks each mod's `minecraft_versions` patterns against the selected Bedrock version;
3. prepares a cached copy of the package entry library;
4. calls `System.load(absolutePath)`;
5. calls `ModManager.initializeLoadedMod(...)`, which reaches JNI `nativeLoadMod` in the preloader;
6. notifies the launcher about success/failure and prunes stale cached copies.

This is native dynamic loading inside the process. It is not Android package installation and not a ZIP file being executed directly.

## 3. Native preloader and mod ABI

The uploaded `preloader-android` source contains:

- `include/pl/Mod.hpp`: the public native mod metadata, `NativeMod`, `ModContext`, lifecycle registration table, and `PLGetModRegistration` symbol.
- `src/pl/PreLoader.cpp`: JNI exports for Java `ModManager.nativeLoadMod`, `nativeEnableLoadedMods`, and `nativeDisableAndUnloadLoadedMods`.
- `src/pl/internal/NativeModLifecycle.cpp`: opens the shared library, resolves `PLGetModRegistration`, creates a native mod context, and calls the registered lifecycle functions.
- `include/pl/ModMenu.hpp`, `include/pl/Input.hpp`, `include/pl/memory/Hook.hpp`, `Patch.hpp`, and `Signature.hpp`: SDK APIs for mod UI, input and supported runtime hook/patch/signature operations.

The lifecycle API requires `load()`; `enable()`, `disable()`, and `unload()` are optional. The recommended sequence is load config/state in `load()`, register hooks/UI in `enable()`, undo game-facing changes in `disable()`, and release state in `unload()`.

## 4. What Nexus should reuse

Safe architectural ideas to carry into BDMod:

- archive import separate from code execution;
- manifest-driven metadata and entrypoint resolution;
- one directory per mod with private config/data/resources;
- ABI and Minecraft-version compatibility checks;
- explicit enabled state and deterministic load order;
- a lifecycle with rollback/disable handling;
- bounded extraction and path traversal protection.

Potentially reusable upstream implementation code must retain its license and notices. The uploaded Preloader ZIP did not include a license file, so its code must not be copied into Nexus until its applicable license/permission is verified. The upstream Android launcher repository itself includes Apache-2.0 licensing, but that does not automatically license its submodules or third-party dependencies.

## 5. What Nexus must implement independently

- A Nexus-owned manifest schema and `.bdmod` package importer.
- A stable Nexus native SDK/runtime ABI, or a deliberate, pinned integration of the Preloader SDK after its license is confirmed.
- JNI bridge and runtime library build for the exact Android ABIs Nexus supports.
- Native mod load/enable/disable/unload orchestration inside the actual Minecraft game process.
- Per-version mod directories, config storage, compatibility checks and crash recovery.
- Trust UI and publisher/signature verification before enabling native code.

**Important:** a `.so` compiled against LeviLauncher's Preloader SDK is not automatically compatible with a future Nexus SDK. Reusing the same SDK version can provide compatibility only if Nexus deliberately ships the matching preloader ABI and APIs.

## References

- [LeviLauncher Android native mod quick start](https://docs.levimc.org/LeviLauncher/android/guide/developer)
- [How mods are loaded](https://levimc.org/LeviLauncher/concepts/mod-loading)
- [Preloader Android source](https://github.com/LiteLDev/preloader-android)
- [Preloader Android public Mod API](https://github.com/LiteLDev/preloader-android/blob/main/include/pl/Mod.hpp)
- [LeviLauncher Android repository](https://github.com/LiteLDev/LeviLauncher-Android)
