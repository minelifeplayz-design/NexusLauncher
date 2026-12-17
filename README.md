# NexusLauncher

NexusLauncher is an independent Android launcher project for Minecraft: Bedrock Edition. Its interface and product identity are Nexus; selected Android runtime components are being ported from LeviLauncher-Android under the Apache License 2.0.

## Current foundation

- Kotlin + Jetpack Compose application with a dark crimson visual theme.
- Landscape-first launcher orientation.
- Android 9+ / ARM64 target, matching the current upstream Bedrock runtime requirements.
- Home, Versions, Mods and Settings navigation.
- Early APK file-import UI. **Importing currently stores and inspects an APK; it does not yet launch the imported game.**

## Runtime integration plan

The next engineering milestone is to port the required LeviLauncher Android runtime components into Nexus rather than launching Minecraft through Android's package installer. This includes APK/split-package import, per-version instance storage, native-library extraction and preparation, the preloader, and the in-process Minecraft activity. Each imported game build will have an isolated instance directory and its own metadata.

The runtime port must preserve upstream copyright and attribution notices. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) and [docs/LEVI_RUNTIME_PORT.md](docs/LEVI_RUNTIME_PORT.md).

## Important Minecraft requirement

NexusLauncher does not provide Minecraft or a game licence. The upstream Android runtime requires a legitimate Google Play Minecraft installation on the device as its trusted/licensed base. Other official APK versions can then be imported and run as managed instances without installing every version as a separate Android app. See the [upstream Android project](https://github.com/LiteLDev/LeviLauncher-Android) and its [Android setup guide](https://docs.levimc.org/LeviLauncher/android/).

## Build

Requires JDK 17 and Gradle 8.9. Run:

```bash
gradle assembleDebug
```

GitHub Actions builds a debug APK on pushes to `main` and on manual workflow dispatch. The runtime integration branch is developed separately until the first successful end-to-end launch test.

## Upstream

- LeviLauncher Android: https://github.com/LiteLDev/LeviLauncher-Android
- Upstream licence: Apache License 2.0
