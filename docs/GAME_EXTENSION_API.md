# Nexus game-extension pathway

Nexus keeps extension discovery and in-game execution separate. New feature ideas
are not shipped as built-in features until explicitly implemented and tested.

## Extension layers

1. **Nexus launcher modules** use `NexusFeatureModule` and
   `NexusFeatureRegistry` for launcher UI, settings, import/install flows and
   capability-gated actions. These modules cannot modify the Minecraft process.
2. **In-game native extensions** must use the native extension SDK supported by
   the exact Bedrock runtime/version. For the currently selected runtime foundation,
   that means the compatible Preloader Android SDK and its native mod packaging.
3. **Content packs** use standard Bedrock behavior/resource pack manifests and are
   distributed together in the Nexus `.bdmod` container described in
   [BDMod format v1](BDMOD_FORMAT.md). Content packs are not native code extensions.

## Adding a future feature

1. Give it a stable unique ID (for example `publisher.feature-name`) and declare
   the runtime capabilities it requires.
2. Implement a launcher-side module only for launcher controls and state.
3. If it must run during gameplay, implement the game-side native extension using
   the pinned runtime's supported SDK. Do not inject arbitrary code into the stock
   Play Store Minecraft process.
4. Define a version compatibility range and a manifest listing the exact required
   runtime/game APIs. Reject incompatible versions before install/launch.
5. Package the native extension in a distinct, explicitly trusted native-extension
   format; do not smuggle executable native code inside a content-only `.bdmod`.
6. Install into that version's isolated profile, validate the result, and support
   disable/uninstall and rollback.
7. Test install, launch, gameplay, crash recovery and uninstall on a physical
   ARM64 device before declaring the feature available.

## Runtime bridge

`NexusGameRuntimeBridge` is the adapter boundary. It advertises only real
capabilities, launches the managed runtime and accepts extension installs only
when implemented. The current stock-Minecraft adapter advertises launch-only
capability. A runtime-specific adapter must be added for game data directories,
native extension install, telemetry and feature commands.

The registry and HUD snapshot types are only interfaces. They do not themselves
read game memory, inject into Minecraft, draw overlays, or enable mods.

## Compatibility and safety rules

- Stable IDs and versioned APIs; no reflection-based guesswork against unknown game builds.
- Verify signatures/checksums where the package format provides them, validate paths and
  manifests, and never execute untrusted downloaded code automatically.
- Isolate every version's game data and extension directory.
- Show precise install/activation status and preserve user data on failed updates.
- Keep `.bdmod` content packs separate from native game extensions.
- Do not advertise a feature as active unless the runtime adapter confirms success.
