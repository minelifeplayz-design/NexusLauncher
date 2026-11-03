# Game runtime and APK sources

## Actual Bedrock runtime

The Android client is built from the Apache-2.0 LeviLaunchroid runtime, pinned at
`cc5c7bc6eac48f1e82adf705b8b5f63ba0883247`. It imports an APK/APKS package,
extracts native libraries, keeps each imported version's files separate, and
runs the game through its own Android game activity. It needs ARM64 Android 9+
and an installed, legitimate Google Play Minecraft copy.

## Old-version APK source

APKSum currently publishes a Minecraft package history with older APK entries,
including releases from the 1.20, 1.19, 1.18, 1.17 and earlier series:
https://www.apksum.com/app/minecraft/com.mojang.minecraftpe

This is an independent third-party archive, not a Mojang/Microsoft source, and
Nexus does not certify the archive or guarantee any individual file is safe,
complete, or compatible. The archive is a source of files to inspect—not a
reason to disable Android Play Protect or ignore warnings.

### Nexus import verification

Before the runtime extracts or loads native code from an imported APK/APKS,
it checks:
1. The package name is `com.mojang.minecraftpe`.
2. The APK signer matches the signing-certificate lineage of the Minecraft
   installation already on the device from Google Play.
3. For APKS bundles, every APK (base and splits) passes that check.

A failed or unverifiable signer check rejects the import. This blocks repacked
or modified packages that do not share the official installed app's signer.
It does not prove that every file from an archive is malware-free, nor can a
signature check guarantee that an old, correctly signed version is compatible
with the current Android device.

## Version compatibility

The upstream runtime's tested baseline is Minecraft 1.21.80 or later. Nexus
allows older versions to be attempted, but marks the launch as experimental.
Older game releases may fail to launch or may not work with the native mod
loader. We cannot honestly promise every legacy version works until each
version is tested on supported ARM64 hardware.

## Native game extensions

The real runtime uses the Preloader native mod system and its `.levipack`
package format. Nexus's `.bdmod` / `.bdres` format remains separate; files in
those formats are not automatically loadable as native Preloader mods.

For HUD work (Armor HUD and similar features), build against the compatible
Preloader Android SDK and use the runtime's native mod menu / draw-command API.
Do not claim a HUD is active from the launcher process alone.
