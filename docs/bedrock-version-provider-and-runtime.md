# Bedrock version catalogue and single-app runtime direction

## Required product architecture

Nexus must ship as **one installed app / one APK**. The version catalogue, provider/download UI, profile manager, BedLoader, and Bedrock runtime belong inside that same app. A version's APK is an input artifact, not a second app to install with Android's package installer. Nexus should verify the source package, extract supported APK/split contents into an isolated profile, and launch that profile through the embedded Bedrock runtime. The user's separately installed Minecraft app must remain untouched.

The current branch is still transitional: it has a launcher package (`com.nexuslauncher`) and a separate runtime package (`com.nexuslauncher.client`) connected by intents. That is not yet compliant with the single-app requirement. The implementation milestone is to merge the launcher UI and runtime activity/native loading path into one application ID, manifest, launcher activity, and APK, while retaining per-version profile directories and data isolation. Do not enable the final Install/Play flow until the merged runtime can launch a supported version.

## Provider decision

Nexus currently uses two sources for two different jobs:

- Official Minecraft release notes are the reference for release naming and release history: https://feedback.minecraft.net/hc/en-us/sections/360001186971
- GetMCPE is a third-party archive that lists Android APK releases and preview builds: https://getmcpe.com/

GetMCPE is not a Mojang/Microsoft distribution service. Nexus therefore opens the archive in the user's browser and does not re-host, proxy, or claim to authenticate its game files. A future direct-download adapter requires a stable documented endpoint and written permission or clear redistribution rights before Nexus automates downloads from that host.

The in-app list is a curated starter catalogue, not a promise that every historical Android package exists or is compatible. Platform-specific package availability and device ABI still need checking.

## Managed APK import in this prototype

The Version Manager can copy a user-selected single APK into Nexus app-private storage:

    filesDir/instances/<version>/base.apk

It checks that the package name is com.mojang.minecraftpe and calculates a SHA-256 fingerprint. The package-name check does not authenticate the publisher or prove license ownership. Split APK sets and XAPK/APKS bundles are not supported in this stage.

The APK remains inside Nexus storage. This prototype does not install it over the system Minecraft app. It also does not yet launch the imported APK through the embedded runtime. The final single-app flow must keep the package inside Nexus-managed storage and use the runtime's supported extraction/native loading path; it must not launch a separate companion/client package.

## Runtime research candidate

LeviLaunchroid (https://github.com/LiteLDev/LeviLaunchroid) is the strongest open-source Android reference found for the requested architecture. Its repository is Apache-2.0 licensed and its documentation describes importing official Minecraft APKs into isolated launcher instances without installing each version system-wide. Its published Android instructions still require a legitimate Google Play Minecraft installation and ARM64 hardware. It is a reference/integration candidate, not a dependency already integrated into Nexus.

Before adopting or porting it, Nexus should review the current source, all bundled/submodule licenses, signature checks, supported Minecraft builds, account handling, and native ABI requirements. Preserve the required Apache-2.0 notices if any code is reused.

## Next engineering milestone

Merge the launcher UI and Bedrock runtime into one application ID and one APK first. Then test the full in-app version flow on a physical ARM64 Android device: provider metadata and permitted downloads, split APK extraction, native library loading, app-private data isolation, world import/export and backup, per-instance settings, signer/ownership checks, and clean failure handling. The version Install button should prepare an internal profile rather than invoke Android's app installer. Only enable Play after a supported version launches reliably.