# NexusLauncher

NexusLauncher is an independent Android launcher project for Minecraft: Bedrock Edition. It uses a custom Kotlin + Jetpack Compose interface with a dark crimson theme and landscape-first navigation.

## Current app foundation

- Home, Versions, Mods and Settings screens.
- Landscape launcher orientation.
- Android 9+ (API 28+) and ARM64 target.
- Detects an existing Minecraft package (`com.mojang.minecraftpe`) and can open that installed app.
- Imports a single official Minecraft APK into Nexus private storage and checks its package identity and SHA-256 fingerprint.
- Keeps imported APK copies in separate version folders.

## Important runtime status

**The current build does not yet run Minecraft inside NexusLauncher.** The installed-game action currently opens the normal Minecraft app as a separate Android app. Imported APKs are stored and inspected, but cannot yet be launched.

To match LeviLauncher, Nexus needs the upstream Android runtime port: the trusted Google Play game source, in-process preloader, native library preparation, game activity/surface integration, and per-instance storage. This is a substantial native Android integration, not just an Android intent or APK parser.

The intended UX is:
1. Detect the official Google Play Minecraft installation and list it as the default instance.
2. Open that installed game through the Nexus runtime (not an external launcher intent).
3. Import other official APKs, including supported split APK sets, without installing each version through Android's package installer.
4. Prepare each imported instance's native libraries and isolated game data.
5. Launch the selected instance in landscape inside Nexus.
6. Add BDMods / BDRes and the Nexus native mod loader after reliable game launch works.

## Minecraft ownership and compatibility

Nexus does not distribute Minecraft or bypass its licence. The current upstream LeviLauncher Android runtime requires an ARM64 device running Android 9+ and a licensed Google Play copy of Minecraft Bedrock Edition 1.21.80 or later. Imported APK versions are additional managed instances; the supported Google Play installation remains required.

## BDMod foundation

Nexus now has a proposed v1 `.bdmod` archive specification and a safe ZIP importer/validator that stages packages, rejects unsafe paths and oversized archives, checks runtime/ABI entrypoints, and fingerprints the selected native library. This importer does not execute native code; the Nexus native runtime and in-game loader are still separate work. See the [BDMod format](docs/BDMOD_FORMAT.md), [complete developer specification](docs/BDMOD_DEVELOPER_SPEC.md), [runtime architecture](docs/BDMOD_ARCHITECTURE.md), [manifest JSON Schema](docs/schemas/bdmod-v1.schema.json), [global profile schema](docs/schemas/bdmod-profile-v1.schema.json), and [LeviLauncher native loading analysis](docs/LEVIPACK_TECHNICAL_ANALYSIS.md). A first global profile persistence class is present at `app/src/main/java/com/nexuslauncher/mods/BdModProfileStore.kt`; it is not yet wired into the UI or game runtime.

## Upstream code and attribution

Selected runtime components are intended to be ported from [LeviLauncher Android](https://github.com/LiteLDev/LeviLauncher-Android), under Apache License 2.0. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) and [docs/LEVI_RUNTIME_PORT.md](docs/LEVI_RUNTIME_PORT.md).

## Build

Requires JDK 17 and Gradle 8.9:

```bash
gradle assembleDebug
```

GitHub Actions builds a debug APK on pushes to `main` and manual workflow dispatch. The runtime integration branch is not yet a playable launcher.

## Project status

Nexus is an early foundation. No release should be described as capable of launching imported versions in-process until the native runtime is ported and tested on a real ARM64 Android device.
