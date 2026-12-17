# NexusLauncher

NexusLauncher is an Android-native, landscape-first Minecraft Bedrock companion launcher built with Kotlin and Jetpack Compose. The current foundation uses a dark charcoal interface with a crimson accent.

## Current foundation

- Landscape-first navigation with Home, Versions, BDMods, and Settings.
- Detects an Android-installed Minecraft Bedrock package and can open its normal Android launch activity.
- Imports a single Minecraft APK into Nexus private storage after checking its package identity.
- Imports `.bdmod` packages into Nexus private storage for organisation.
- Responsive navigation rail for wide screens and bottom navigation for narrow screens.
- GitHub Actions builds a debug APK and publishes it as a GitHub Release asset (not an Actions artifact).

## Important implementation boundaries

This is a launcher foundation, not a completed alternate Minecraft runtime.

- Imported Minecraft APKs are stored only; they are **not playable through Nexus yet**.
- Nexus currently opens the already-installed Minecraft app externally. It does not host Minecraft in-process.
- BDMod packages are stored only; native module loading, Minecraft engine registration, global activation, and injection are **not implemented**.
- Split APK sets and XAPK files are not supported by the importer.
- No account/cloud sync is included.

These boundaries are shown in the app so the interface does not claim unfinished functionality.

## Requirements

- Minimum Android version: Android 8.0 (API 26).
- Android build: JDK 17 and Gradle 8.9.
- App module: `app`.

## Build

Pushing to `main` triggers `.github/workflows/android.yml`. A successful run creates a prerelease on the repository's Releases page with the debug APK attached.

The APK is a debug build, not a release-signed distribution package. Configure secure release signing before public distribution.

For a local build, run:

```bash
gradle assembleDebug
```
