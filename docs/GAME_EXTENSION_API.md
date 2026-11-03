# Nexus game extension API (v1)

Nexus features are registered through `NexusFeatureRegistry`. A module supplies a stable
ID, display name, description, and the runtime capabilities it needs. Keep feature code
out of the launcher screens: screens should check capabilities and display availability,
while the runtime adapter owns game-specific operations.

## Add a feature

Implement `NexusFeatureModule` and call `NexusFeatureRegistry.register(MyFeature)`
from the application startup/module composition point. IDs must be unique and stable.

For HUD features, implement `NexusHudFeatureModule` and consume normalized
`NexusHudSnapshot` updates from `NexusHudEventBus`. A HUD snapshot can carry health,
armor points, and durability for helmet, chestplate, leggings, and boots.

## Runtime capabilities

A module must not activate unless every item in `descriptor.requiredCapabilities`
is reported by `NexusGameRuntimeBridge.capabilities(context)`.

The current adapter, `AndroidInstalledMinecraftBridge`, can only launch the normal
Android-installed Minecraft package. It does **not** provide:
- independent side-by-side Bedrock installations;
- game settings writes or FPS controls;
- Bedrock/Bed Loader mod activation;
- game telemetry or an in-game overlay surface.

The built-in Armor HUD module is registered as an extension example, but correctly
reports unavailable until both `HUD_TELEMETRY` and `IN_GAME_OVERLAY` exist.

## Runtime research reference

The current technical reference is [LeviLaunchroid](https://github.com/LiteLDev/LeviLaunchroid)
and its [Android Preloader SDK](https://github.com/LiteLDev/preloader-android).
Its Android runtime is a complete launcher/game-loading pipeline, not a small
Android library that can simply be added to this Compose app. The documented Android
requirements include ARM64, Android 9/API 28+, an official Google Play Minecraft
installation (currently 1.21.80 or later), and a native build toolchain with JDK 21+
and Android NDK/CMake. Its native modules use the Preloader SDK and levipack
packages; Nexus BDMods/BDRes files are not automatically compatible.

This is the likely integration direction for real isolated APK launching and in-game
native features, but it requires a separate, tested runtime integration project and
a review of the upstream license/API. Do not copy the runtime into this app as an
unverified dependency or claim that simple APK installation provides side-by-side
version isolation.

## Future runtime integration boundary

Add a dedicated adapter module for the chosen, legally distributable runtime/loader.
That adapter should implement `NexusGameRuntimeBridge`, publish validated
`NexusHudSnapshot` events, and advertise only capabilities it can actually provide.
Keep proprietary Minecraft binaries out of this repository and do not patch or
redistribute them. The stock Play Store app does not expose a public API for an
external launcher to read player armor or draw an in-game HUD.

## Compatibility rules

- Increment `NEXUS_GAME_EXTENSION_API` only for breaking contract changes.
- Keep feature IDs stable once published.
- Validate all external telemetry before publishing it.
- A missing capability means the feature stays disabled; never silently fake data.
