# Nexus game-extension pathway and mod SDK

Nexus is designed around one `.bdmod` per mod, with a unified root and a `nexus.json` manifest. The long-term goal is a first-class Bedrock mod ecosystem with namespaced content, composable hooks, explicit compatibility, and a stable API—not merely a wrapper around the traditional two-pack workflow.

## Extension layers

1. **Nexus launcher modules** use `NexusFeatureModule` and `NexusFeatureRegistry` for launcher UI, settings, import/install flows and capability-gated actions. These modules cannot modify the Minecraft process.
2. **Unified BDMods** are distributed as one file with one root. Authors declare content and runtime requirements in `nexus.json`; the creator-facing layout does not require separate behavior/resource pack folders.
3. **Native runtime extensions** use a trusted, version-specific SDK only when the selected runtime supports it. Native executable payloads are not ordinary BDMod content.

## Mod SDK foundation

`NexusModdingApi.kt` defines initial API contracts:

- `NexusResourceId` provides stable `namespace:path` IDs.
- `NexusContentRegistry` stores duplicate-safe definitions for item, block, entity, recipe, effect, biome, dimension and component kinds.
- `NexusDimensionRegistry` stores typed, validated custom dimension definitions in each mod context. Dimension IDs are namespaced and duplicate-safe.
- `NexusMixinPoint` describes a named, versioned hook the runtime explicitly exposes.
- `NexusMixinDeclaration` lets a mod declare a named hook with a priority and required API version. Ordering is deterministic: priority descending, then mod ID and declaration ID.
- `NexusModContext` scopes content, mixin and dimension registries to a mod/session, and `NexusModInitializer` is the future loader entry contract.
- `NexusStandardMixinPoints` reserves named dimension hooks for registration, population, player enter/exit, environment ticks, hazard evaluation, spawn rules and respawn resolution. These are API targets, not hooks currently supplied by the launcher.

These are **API/metadata foundations**, not a working injection engine. The registries do not create real items, blocks, entities or dimensions in Minecraft. The mixin registry does not patch game code or load arbitrary classes. A compatible runtime adapter must expose a whitelist of stable hook points and implement content and dimension registration through supported game/runtime APIs. Unsupported capabilities must fail clearly rather than silently pretend to work.

## Mixin-style extensibility

The goal is to support named hooks such as `world.block.before_place`, `entity.damage.calculate`, `inventory.item.use`, or `render.entity.layers`, each with a documented signature, API version and compatibility range. These names are illustrative API design examples, not hooks currently implemented by the runtime.

A production implementation should provide:

- typed hook inputs/outputs and cancellation rules;
- deterministic ordering, conflict diagnostics and dependency resolution;
- versioned adapters instead of fragile unknown-build reflection;
- isolated mod contexts, resource limits and crash containment;
- explicit permission/capability declarations and user-visible disable/rollback;
- test fixtures for every hook and content kind.

Never execute downloaded native code automatically. If a feature requires native patching, the mod must target a trusted runtime build with a supported SDK; the stock Play Store Minecraft process is not advertised as patchable by the launcher.

## Custom dimensions

See [DIMENSION_SDK.md](DIMENSION_SDK.md) for the full unified `.bdmod` dimension schema, environment controls, danger tiers, hazard definitions, spawn rules and travel/respawn policy. Bedrock's current native dimension JSON supports a custom identifier, void generation, dimension height, default biome and cloud height. Terrain population, fog, time/weather overrides, gravity, hazards and dimension-specific spawn/respawn behavior need a game-side adapter. Nexus does not silently treat those fields as active.

## Adding a future feature

1. Give it a stable unique ID and declare required capabilities.
2. Implement launcher controls separately from gameplay behavior.
3. Define content through namespaced IDs and schemas; define gameplay interception only through documented hook points.
4. Reject incompatible game/runtime/API versions before install or launch.
5. Implement each capability in the runtime adapter before advertising it in the mod SDK.
6. Install into an isolated profile and support disable, uninstall and rollback.
7. Test install, launch, gameplay, crash recovery and uninstall on a physical ARM64 device before marking it available.

## Current runtime status

`NexusGameRuntimeBridge` is the adapter boundary. The current stock-Minecraft adapter advertises launch-only capability. It does not advertise `CUSTOM_DIMENSIONS`, `DIMENSION_TERRAIN_POPULATION` or `DIMENSION_DANGER_RULES`. It does not install extensions, register custom content, expose mixin hooks, read game memory, or activate gameplay features. `BdModPackage` validates and extracts the unified archive to staging; it does not make the contents playable yet.

## Compatibility and safety rules

- Stable IDs and versioned APIs; no reflection-based guesswork against unknown game builds.
- Validate archive paths, metadata, dependencies, hashes/signatures where available, and content schemas.
- Keep mods isolated by game version and mod profile.
- Report conflicts and exact installation/activation state; preserve user data on failed updates.
- Keep ordinary BDMod content separate from trusted native extensions.
- Do not advertise a feature as active unless the runtime adapter confirms success.
