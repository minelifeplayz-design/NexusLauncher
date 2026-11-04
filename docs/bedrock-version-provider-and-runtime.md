# Bedrock version catalogue and single-app runtime direction

## Required product architecture

Nexus must ship as **one installed app / one APK**. The version catalogue, provider/download UI, profile manager, BedLoader, and Bedrock runtime belong inside that same app. A version's APK is an input artifact, not a second app to install with Android's package installer. Nexus should verify the source package, extract supported APK/split contents into an isolated profile, and launch that profile through the embedded Bedrock runtime. The user's separately installed Minecraft app must remain untouched.

The manual build workflow now has a merge step (`scripts/merge_nexus_launcher.py`) that copies the Nexus Compose UI, BedLoader tools and icon resources into the pinned runtime project, sets the final application ID to `com.nexuslauncher`, and makes the Nexus activity the APK's launcher activity. The launcher then opens the runtime activity inside that same package. This is the intended one-app build path, but it has **not yet been compiled or tested on a device**.

## Provider decision

Nexus currently uses two sources for two different jobs:

- Official Minecraft release notes are the reference for release naming and release history: https://feedback.minecraft.net/hc/en-us/sections/360001186971
- APKSum is a third-party archive with Android APK version pages across recent and older release branches: https://www.apksum.com/app/minecraft/com.mojang.minecraftpe

GetMCPE is not a Mojang/Microsoft distribution service. Nexus therefore opens the archive in the user's browser and does not re-host, proxy, or claim to authenticate its game files. A future direct-download adapter requires a stable documented endpoint and written permission or clear redistribution rights before Nexus automates downloads from that host.

The app parses the APKSum archive page for version-specific download-page URLs when online and keeps a curated set of exact version pages as an offline fallback. These are **provider pages**, not guaranteed direct binary URLs; the user still downloads the file on the provider page and imports it into Nexus. Archive entries, device ABI, signer lineage, and runtime compatibility must be checked per build.

## Managed APK import in this prototype

The Version Manager can copy a user-selected single APK into Nexus app-private storage:

    filesDir/instances/<version>/base.apk

It checks that the package name is com.mojang.minecraftpe and calculates a SHA-256 fingerprint. The package-name check does not authenticate the publisher or prove license ownership. Split APK sets and XAPK/APKS bundles are not supported in this stage.

The APK remains inside Nexus storage. This prototype does not install it over the system Minecraft app. It also does not yet launch the imported APK through the embedded runtime. The final single-app flow must keep the package inside Nexus-managed storage and use the runtime's supported extraction/native loading path; it must not launch a separate companion/client package.

## Runtime research candidate

LeviLaunchroid (https://github.com/LiteLDev/LeviLaunchroid) is pinned as the runtime source in the manual build workflow. It is Apache-2.0 licensed; preserve its notices and the other bundled/submodule licences. Its runtime still requires ARM64 hardware and a legitimate Google Play Minecraft copy for the signer-lineage check. The merge path is code-complete enough to attempt a build, but not yet build- or device-verified.

Before adopting or porting it, Nexus should review the current source, all bundled/submodule licenses, signature checks, supported Minecraft builds, account handling, and native ABI requirements. Preserve the required Apache-2.0 notices if any code is reused.

## Next engineering milestone

Merge the launcher UI and Bedrock runtime into one application ID and one APK first. Then test the full in-app version flow on a physical ARM64 Android device: provider metadata and permitted downloads, split APK extraction, native library loading, app-private data isolation, world import/export and backup, per-instance settings, signer/ownership checks, and clean failure handling. The version Install button should prepare an internal profile rather than invoke Android's app installer. Only enable Play after a supported version launches reliably.