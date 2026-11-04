# Bedrock version catalogue and single-app runtime direction

## Required product architecture

Nexus must ship as **one installed app / one APK**. The version catalogue, provider/download UI, profile manager, BedLoader, and Bedrock runtime belong inside that same app. A version's APK is an input artifact, not a second app to install with Android's package installer. Nexus should verify the source package, extract supported APK/split contents into an isolated profile, and launch that profile through the embedded Bedrock runtime. The user's separately installed Minecraft app must remain untouched.

The manual build workflow now has a merge step (`scripts/merge_nexus_launcher.py`) that copies the Nexus Compose UI, BedLoader tools and icon resources into the pinned runtime project, sets the final application ID to `com.nexuslauncher`, and makes the Nexus activity the APK's launcher activity. The launcher then opens the runtime activity inside that same package. This is the intended one-app build path, but it has **not yet been compiled or tested on a device**.

## Provider decision

Nexus currently uses two sources for two different jobs:

- Official Minecraft release notes are the reference for release naming and release history: https://feedback.minecraft.net/hc/en-us/sections/360001186971
- APKSum is a third-party archive with Android APK version pages across recent and older release branches: https://www.apksum.com/app/minecraft/com.mojang.minecraftpe

APKSum is not a Mojang/Microsoft distribution service. Nexus opens a version-specific archive page in the user's browser; it does not re-host the APK or claim that the third-party file is safe or publisher-authenticated. The current provider integration intentionally uses version pages rather than scraping undocumented binary endpoints.

The app parses the APKSum archive page for version-specific download-page URLs when online and keeps a curated set of exact version pages as an offline fallback. These are **provider pages**, not guaranteed direct binary URLs; the user still downloads the file on the provider page and imports it into Nexus. Archive entries, device ABI, signer lineage, and runtime compatibility must be checked per build.

## Managed APK import flow

The Versions tab opens a version-specific APKSum download page. The user downloads the APK from that page, then chooses **Import to Nexus** and selects the downloaded file. The import intent targets the runtime activity in the same application package; it does not launch or install a second Nexus client APK.

The runtime import code validates the package name and checks the imported signing certificate against the installed Play Store Minecraft signing-certificate lineage before extracting game files. It supports APK/APKS import paths in the runtime, while XAPK and arbitrary repackaged files are not trusted. A successful signature match does not guarantee that an old build is compatible or malware-free.

The APK is an input artifact, not an Android package installation. The existing system Minecraft app remains installed separately. The one-app merge is implemented in the manual workflow but remains unverified until the workflow builds successfully and the import/launch path is tested on ARM64 Android hardware.

## Runtime research candidate

LeviLaunchroid (https://github.com/LiteLDev/LeviLaunchroid) is pinned as the runtime source in the manual build workflow. It is Apache-2.0 licensed; preserve its notices and the other bundled/submodule licences. Its runtime still requires ARM64 hardware and a legitimate Google Play Minecraft copy for the signer-lineage check. The merge path is code-complete enough to attempt a build, but not yet build- or device-verified.

Before adopting or porting it, Nexus should review the current source, all bundled/submodule licenses, signature checks, supported Minecraft builds, account handling, and native ABI requirements. Preserve the required Apache-2.0 notices if any code is reused.

## Next engineering milestone

Run the manual one-APK build and then test the full in-app version flow on a physical ARM64 Android device: provider metadata and permitted downloads, split APK extraction, native library loading, app-private data isolation, world import/export and backup, per-instance settings, signer/ownership checks, and clean failure handling. The version Install button should prepare an internal profile rather than invoke Android's app installer. Only enable Play after a supported version launches reliably.