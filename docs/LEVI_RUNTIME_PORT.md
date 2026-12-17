# LeviLauncher Android runtime port — source-verified map

This is a porting map for the **actual in-process Android runtime**, not a plan to launch Minecraft with an Android package intent.

## Upstream source inspected

The current upstream Android source is published by LiteLDev. The runtime classes below are the important parts to port as a coherent dependency set:

- [MinecraftLauncher.java](https://github.com/LiteLDev/LeviLaunchroid/blob/main/app/src/main/java/org/levimc/launcher/core/minecraft/MinecraftLauncher.java)
- [GamePackageManager.kt](https://github.com/LiteLDev/LeviLaunchroid/blob/main/app/src/main/java/org/levimc/launcher/core/minecraft/GamePackageManager.kt)
- [MinecraftActivity.kt](https://github.com/LiteLDev/LeviLauncher-Android/blob/main/app/src/main/java/org/levimc/launcher/core/minecraft/MinecraftActivity.kt)
- [LeviLauncher Android repository](https://github.com/LiteLDev/LeviLauncher-Android)

The repository README confirms the intended behavior: import official Minecraft APKs, run them inside the launcher without installing each as an Android package, retain the official Google Play Minecraft installation as the trusted base, and isolate multiple game versions.

## Verified launch sequence from upstream code

1. **Version selection:** a GameVersion represents either the installed Play Store version or an imported version.
2. **Trusted source check:** the installed Minecraft package is `com.mojang.minecraftpe`; the launcher validates the Play Store installation before launching.
3. **Per-version paths:** `MinecraftLauncher` chooses a storage profile ID and supplies the game APK path, installed/imported flag, isolation setting, and separate files/external-files/data/cache directories as Activity extras.
4. **Internal activity:** instead of opening Minecraft through Android's launcher intent, `MinecraftLauncher` starts the launcher's own `MinecraftLoadingActivity`.
5. **Runtime preparation:** `MinecraftRuntimePreparer` prepares a `GamePackageManager` for the selected version.
6. **Package context and assets:** `GamePackageManager` creates a package context for the trusted Minecraft package, uses a synthetic ApplicationInfo for imported versions, extracts/checks required native libraries, creates an AssetManager containing the game APK assets, and configures the runtime environment.
7. **GameActivity handoff:** `MinecraftActivity` consumes the prepared runtime, then invokes the Mojang `MainActivity` implementation in the launcher process. It overrides asset and storage directory access so the game sees the selected APK and isolated profile.
8. **Exit/restart lifecycle:** the game activity clears runtime session state and uses the upstream process-restarter behavior on normal exit.

This is why simply copying `MinecraftLauncher.java` is not enough: it depends on the loading activity, runtime preparer, package manager, version model, storage paths, native bridge/preloader, Mojang GameActivity integration, Android manifest/resources and native build artifacts.

## Nexus port mapping

| Upstream responsibility | Nexus module |
|---|---|
| GameVersion / VersionManager | `nexus.runtime.versions` |
| APK import and package inspection | `nexus.runtime.importer` |
| MinecraftLauncher | `nexus.runtime.launch` |
| MinecraftLoadingActivity | `nexus.runtime.loading` |
| MinecraftRuntimePreparer | `nexus.runtime.prepare` |
| GamePackageManager | `nexus.runtime.package` |
| MinecraftActivity | `nexus.runtime.game` |
| LauncherStorage / profile isolation | `nexus.runtime.storage` |
| Native preloader, JNI and bridge | `nexus.runtime.native` |

The Compose UI remains Nexus-owned. It calls the Nexus launch coordinator with a selected version ID; it must not duplicate upstream runtime logic.

## Installed and imported version behavior

- **Installed game:** detect the official package and use the upstream installed-version branch, with Play Store ownership validation. Do not use `getLaunchIntentForPackage()` for the actual game session.
- **Imported game:** copy/inspect the official APK (and supported split APK set), create an instance record, synthesize the application metadata expected by the upstream runtime, and use the same internal loading/game activity pipeline. Never invoke Android's package installer for each version.
- **Isolation:** each imported instance gets its own storage profile; the installed version uses the installed profile unless the user explicitly selects a supported isolated workspace.

## Platform and licensing constraints

The upstream README documents Android 9+ (API 28+), ARM64, and a licensed Google Play Minecraft installation as requirements. The exact native library set and compatibility rules must follow the upstream source version selected for the port. Do not bundle or redistribute Minecraft APKs or copyrighted game libraries. Verify the licence for every upstream binary/native dependency before copying it; Apache-2.0 source permission does not automatically relicense third-party binaries.

## Current Nexus status — honest boundary

This repository branch currently has the Nexus Compose shell, landscape configuration, APK-copy/inspection prototype, and this source map. **The upstream in-process runtime classes and native preloader have not yet been ported.** The current installed-game action still opens the standalone Minecraft app, and imported APKs are not playable yet.

The next implementation task is to obtain the complete upstream source tree and its exact build dependencies, then port the runtime as a unit. A working build and a successful on-device launch test are required before claiming feature completion.
