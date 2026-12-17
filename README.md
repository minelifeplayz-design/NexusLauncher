# NexusLauncher

NexusLauncher is a landscape-first Android launcher for Minecraft Bedrock Edition, with a charcoal and crimson interface.

## Integrated game runtime

Nexus uses the open-source [LeviLauncher-Android](https://github.com/LiteLDev/LeviLauncher-Android) runtime (Apache License 2.0), pinned as a recursive Git submodule. The launcher starts LeviLauncher's internal loading activity and Minecraft activity inside the Nexus app process; it does not hand the Play button off to Minecraft's external launcher activity.

- Launches the official Minecraft Bedrock app already installed on the device.
- Imports a single compatible ARM64 Minecraft APK into an isolated Nexus version directory, extracts its native libraries with LeviLauncher's version manager, and offers an in-app Play action.
- Redirects game files, databases, cache, and data to the selected Nexus profile. Imported-version native libraries remain version-scoped.
- Includes LeviLauncher's Android activities, authentication dependencies, native preloader, CMake projects, and Pojav controls module.

## Requirements and boundaries

- Android 9 or later (API 28+), ARM64 device (`arm64-v8a`).
- A licensed Google Play Minecraft Bedrock installation is required by LeviLauncher's Play Store validation, including when launching an imported version.
- Runtime compatibility follows LeviLauncher's supported Minecraft versions (1.21.80 or later at the pinned upstream revision).
- The importer currently accepts a single APK containing `lib/arm64-v8a/libminecraftpe.so`. Split APK sets, `.apks`, and XAPK imports are not supported.
- Nexus `.bdmod` packages can be imported and stored, but Nexus's own `.bdmod` native module loader, engine registration, global activation, and custom-dimension integration are not yet connected to LeviLauncher's mod runtime.
- CI verifies Android compilation and APK packaging. It does not replace testing on a real ARM64 device with a licensed Minecraft installation.

## Build

Clone with submodules because the runtime and its native dependencies are included as submodules:

```bash
git clone --recurse-submodules https://github.com/minelifeplayz-design/NexusLauncher.git
cd NexusLauncher
gradle assembleDebug
```

Build requirements: JDK 21, Gradle 8.13, Android SDK 36, NDK 28.2.13676358, and CMake 3.22.1. GitHub Actions installs the native toolchain and publishes each successful debug APK as a prerelease asset.

The generated APK is a debug build, not a release-signed distribution package. Configure secure release signing before public distribution.

## Third-party attribution

The LeviLauncher-Android source and runtime integration are licensed under Apache License 2.0. The upstream license is included in the APK assets at `third_party_licenses/LEVI_LAUNCHER_LICENSE.txt`.