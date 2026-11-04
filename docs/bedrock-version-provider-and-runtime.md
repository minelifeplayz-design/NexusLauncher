# Bedrock version catalogue and single-app runtime direction

## Required product architecture

Nexus must ship as **one installed app / one APK**. The version catalogue, provider/download UI, profile manager, BedLoader, and Bedrock runtime belong inside that same app. A version's APK is an input artifact, not a second app to install with Android's package installer. Nexus should verify the source package, extract supported APK/split contents into an isolated profile, and launch that profile through the embedded Bedrock runtime. The user's separately installed Minecraft app must remain untouched.

The manual build workflow merges the Nexus Compose UI, BedLoader tools and icon resources into the pinned runtime project, sets the final application ID to `com.nexuslauncher`, and makes the Nexus activity the APK's launcher activity. Nexus lists imported profiles itself and calls the embedded `MinecraftLauncher` API to launch the selected profile; the runtime activity is used as an internal import host and returns to Nexus after import. This is the intended one-app path, but it has **not yet been compiled or tested on a device**.

## Provider decision

Nexus currently uses two sources for two different jobs:

- Official Minecraft release notes are the reference for release naming and release history: https://feedback.minecraft.net/hc/en-us/sections/360001186971
- APKSum is a third-party archive with Android APK version pages across recent and older release branches: https://www.apksum.com/app/minecraft/com.mojang.minecraftpe

APKSum is not a Mojang/Microsoft distribution service. Nexus does not re-host the APK or claim that a third-party file is safe or publisher-authenticated. The Install flow fetches the version-specific page, searches its HTML and a bounded number of provider-owned scripts for a direct HTTPS APK URL, then downloads the APK to `filesDir/apk-installs/`. It verifies that the response is a ZIP/APK and that the package name is `com.mojang.minecraftpe`; the embedded runtime still performs its signer-lineage validation before creating a profile.

The app parses the APKSum archive page for version-specific download-page URLs when online and keeps a curated set of exact version pages as an offline fallback. When a direct link is available, Install downloads automatically and hands the private file to the runtime importer. Some archive versions may require an interactive verification step or may no longer expose a direct link; those fail with a message rather than saving a webpage as an APK. The list contains one global Import APK action, not an import button on every version card.

## Managed APK import flow

Each version card has one **Install version** button. It downloads the selected build into Nexus's persistent app-private storage and passes a content URI to the runtime activity inside the same application package. The runtime importer asks for a profile ID and extracts the game/native libraries into an isolated profile; it does not install the APK through Android's package installer. A single **Import APK** button at the top handles builds absent from the catalogue. **Create isolated profile from installed Minecraft** bundles the installed base APK and split APKs into a private `.apks` archive and submits it through the same importer.

The runtime import code validates the package name and checks the imported signing certificate against the installed Play Store Minecraft signing-certificate lineage before extracting game files. It supports APK/APKS import paths in the runtime, while XAPK and arbitrary repackaged files are not trusted. A successful signature match does not guarantee that an old build is compatible or malware-free.

The APK is an input artifact, not an Android package installation. The existing system Minecraft app remains installed separately. The one-app merge is implemented in the manual workflow but remains unverified until the workflow builds successfully and the import/launch path is tested on ARM64 Android hardware.

## Runtime research candidate

LeviLaunchroid (https://github.com/LiteLDev/LeviLaunchroid) is pinned as the runtime source in the manual build workflow. It is Apache-2.0 licensed; preserve its notices and the other bundled/submodule licences. Its runtime still requires ARM64 hardware and a legitimate Google Play Minecraft copy for the signer-lineage check. The merge and download paths are implemented in source but are not yet build- or device-verified.

Before adopting or porting it, Nexus should review the current source, all bundled/submodule licenses, signature checks, supported Minecraft builds, account handling, and native ABI requirements. Preserve the required Apache-2.0 notices if any code is reused.

## Next engineering milestone

Run the manual one-APK build and then test the full in-app version flow on a physical ARM64 Android device: provider metadata and permitted downloads, split APK extraction, native library loading, app-private data isolation, world import/export and backup, per-instance settings, signer/ownership checks, and clean failure handling. The version Install button should prepare an internal profile rather than invoke Android's app installer. Only enable Play after a supported version launches reliably.