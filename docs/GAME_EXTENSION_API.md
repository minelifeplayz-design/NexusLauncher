# Nexus game-extension roadmap

Nexus uses two different extension layers:

1. **Launcher-side modules** in `NexusGameExtensions.kt`: app UI modules, availability checks,
   and typed game telemetry contracts. These do not inject code into Minecraft.
2. **In-game native mods** loaded by the Bedrock Client runtime through the Preloader SDK.
   These are the correct path for Armor HUD, FPS counter, keystrokes, coordinates, and other
   overlays that must draw while Minecraft is running.

## In-game extension path

The playable Nexus Bedrock Client is built from the Apache-2.0 LeviLaunchroid Android
runtime. It supports native mods packaged as `.levipack` (or unpacked native-mod folders)
and exposes the Preloader SDK / Mod Menu API.

Useful developer references:

- [Android native mod quick start](https://docs.levimc.org/LeviLaunchroid/guide/build)
- [Preloader Android SDK](https://github.com/LiteLDev/preloader-android)
- [BedrockTools](https://github.com/QYCottage/BedrockTools), an open-source native mod project
  with an existing ArmorHUD module and examples of HUD features.

The native mod code is C++ and runs inside the game's process. A proper Armor HUD must
read player equipment/durability from the compatible game runtime and draw through the
native HUD/overlay API. It cannot be implemented reliably by the Compose launcher screen.

## Nexus custom package formats

Nexus website packages `.bdmod` and `.bdres` remain Nexus-owned formats. They are not
automatically compatible with Preloader's `.levipack` native-mod format. A future bridge
must explicitly validate, map, and package supported content; it must never treat arbitrary
archives as executable native mods.

## Launcher-side API v1

`NexusFeatureRegistry`, `NexusFeatureModule`, `NexusHudFeatureModule`, and
`NexusHudEventBus` provide a stable app-side registry and typed snapshot contract.
They are useful for launcher UI and communication, but they do not replace the
Preloader native mod SDK.

The built-in `ArmorHudFeatureModule` remains an example descriptor only. The actual
in-game Armor HUD is not shipped yet; the next implementation should be a native
Preloader mod built against the pinned runtime/SDK version.

## Compatibility rules

- Keep feature IDs stable after release.
- Validate all telemetry and package inputs.
- Advertise only runtime capabilities the current native bridge really provides.
- Test native mods against exact Minecraft versions and ARM64 devices before enabling them.
