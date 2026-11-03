# Nexus Launcher Android starter

Native Kotlin + Jetpack Compose starter with a dark charcoal / restrained crimson design.

## Includes
- Home, Versions, Mods, Settings tabs
- BDMods and BDRes library placeholder
- GitHub Actions workflow to build a debug APK
- Minimum Android version: Android 8.0 (API 26)

## Not implemented yet
- Installing or launching Minecraft
- Multi-version runtime management
- Bed Loader runtime or injection
- Nexus account login and cloud sync
- Live Nexus mod API or CurseForge API

## Build with GitHub Actions
Push to the `main` branch to trigger the workflow. Open the Actions tab and download the `nexus-launcher-debug-apk` artifact from a successful run.

This is a debug APK for testing, not a release-signed APK. Before public distribution, configure release signing securely using GitHub Actions secrets.

## Local build
Requires JDK 17 and Gradle 8.9. Run `gradle assembleDebug`.
