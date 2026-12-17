# LeviLauncher Android runtime port plan

This document tracks the minimum upstream components needed to make NexusLauncher launch imported Bedrock versions in-process.

## Runtime behavior to preserve

1. Keep the official Google Play Minecraft app installed as the licensed/trusted base required by the upstream implementation.
2. Let the user select an official APK (and, where supported, split APK set) through Android's Storage Access Framework.
3. Validate package identity and supported ABI; do not send the APK to Android's package installer.
4. Store each imported build in a separate Nexus instance directory with version metadata.
5. Extract and prepare the imported build's native libraries, then start the upstream-compatible preloader and game activity inside the Nexus process.
6. Keep the game activity in landscape and preserve Android lifecycle, touch input, audio, surface and native library behavior.
7. Add automated placeholder-game launch tests before claiming real Minecraft launch support.

## Porting approach

- Port upstream runtime classes and required resources as a coherent unit; avoid reimplementing native loading from partial snippets.
- Remap application IDs, authorities, intent actions, preference names and storage paths from `org.levimc.launcher` to Nexus equivalents.
- Keep upstream attribution and all third-party notices. Mark modified upstream files as modified, as required by Apache-2.0.
- Do not copy proprietary or separately licensed binaries/assets without verifying their individual licences.
- Keep the existing Compose UI as the Nexus front end. The upstream launcher UI is not required.
- Do not expose a fake Launch button: a version is launchable only after runtime preparation and the in-process activity are integrated and tested.

## Key upstream areas identified

- `core/versions/VersionManager.java`
- `util/ApkImportManager.java`, `util/ApkInstaller.java`, `util/ApkUtils.java`
- `core/minecraft/MinecraftLauncher.java`
- `core/minecraft/MinecraftRuntimePreparer.kt`
- `core/minecraft/MinecraftActivity.kt`, `MinecraftLoadingActivity.kt`
- Native preloader/JNI libraries, CMake sources, manifest entries, resources and required Android dependencies.

The list is a starting map, not a complete port manifest. Dependencies and resources must be traced from source before integrating these classes.
