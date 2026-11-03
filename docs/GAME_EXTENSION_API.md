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
