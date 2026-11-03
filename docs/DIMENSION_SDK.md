# Nexus Custom Dimension SDK

Nexus custom dimensions are authored inside the same unified `.bdmod` root as the rest of a mod. A creator does not create or upload a separate Behavior Pack and Resource Pack.

## Package layout

```text
obsidian-reach.bdmod
├── nexus.json
├── assets/
│   ├── textures/
│   ├── sounds/
│   └── ui/
├── data/
│   ├── dimensions/
│   │   └── ashen_wastes.json
│   ├── entities/
│   ├── items/
│   └── recipes/
└── scripts/
    ├── main.js
    └── dimensions/
        └── ashen_wastes.js
```

Every `data/dimensions/**/*.json` file is discovered by `BdModPackage` and validated before extraction. Package v1 permits up to 64 dimension definitions, each no larger than 128 KB. IDs must be unique inside the package. A `populationEntrypoint`, when present, must be a safe JavaScript path under `scripts/`.

## Dimension definition schema v1

## Advancement tiers are not difficulty

The dimension's **advancement tier** describes how technically ambitious and feature-rich it is. It does not make enemies stronger, increase damage, or make survival harder. A **transcendent** dimension can be completely peaceful.

```json
"advancement": {
  "tier": "transcendent",
  "features": [
    "scripted_terrain_generation",
    "procedural_structure_generation",
    "multi_layered_reality",
    "custom_physics",
    "gravity_fields",
    "time_dilation",
    "spacetime_distortion",
    "dynamic_weather_systems",
    "biome_transitions",
    "custom_rendering_pipeline",
    "portal_networks",
    "cross_dimension_events",
    "dimension_instancing",
    "entity_ai_overrides",
    "custom_spawn_director",
    "world_state_persistence",
    "scripted_environment_events",
    "custom_celestial_cycle"
  ]
}
```

Available tiers are foundation, advanced, highly_advanced, experimental and transcendent. The feature list declares which advanced systems a mod intends to use. Each feature still requires an actual game-runtime implementation; declaring it does not magically add that engine capability. Unsupported requirements must be reported during activation rather than silently treated as active.

The feature catalogue covers procedural terrain and structures, layered realities, custom physics and gravity fields, time dilation and spacetime effects, dynamic weather and biome transitions, custom rendering, portal networks and cross-dimension events, instanced dimensions, entity AI overrides, custom spawn directors, persistent world state, scripted environment events and custom celestial cycles.


Example `data/dimensions/ashen_wastes.json`:

```json
{
  "schemaVersion": 1,
  "id": "obsidian:ashen_wastes",
  "name": "Ashen Wastes",
  "description": "A highly advanced volcanic frontier with layered terrain and dynamic systems.",
  "advancement": {
    "tier": "transcendent",
    "features": ["scripted_terrain_generation", "procedural_structure_generation", "custom_physics", "time_dilation", "portal_networks", "cross_dimension_events"]
  },
  "generator": "void",
  "minY": -128,
  "heightRange": 512,
  "defaultBiome": "minecraft:badlands",
  "cloudHeight": 240,
  "terrain": {
    "mode": "scripted_blocks",
    "populationEntrypoint": "scripts/dimensions/ashen_wastes.js"
  },
  "environment": {
    "weather": "thunder",
    "dayCycleEnabled": false,
    "timeOfDay": 18000,
    "gravityMultiplier": 1.15,
    "fogColor": "#5B241C",
    "fogStart": 8,
    "fogEnd": 96,
    "ambientSound": "obsidian:ash_wind"
  },
  "survival": {
    "level": "lethal",
    "threatMultiplier": 3.5,
    "hostileSpawnMultiplier": 2.8,
    "mobHealthMultiplier": 2.2,
    "mobDamageMultiplier": 3.0,
    "ambientDamagePerSecond": 0.25,
    "maxHostileEntities": 180,
    "allowHostileSpawns": true,
    "respawnPolicy": "return_to_overworld",
    "deathPenalty": "drop_all",
    "hazards": [
      {
        "id": "ash_heat",
        "type": "heat",
        "damagePerSecond": 0.5,
        "intervalTicks": 20,
        "minY": -128,
        "maxY": 384,
        "requiresExposure": true
      },
      {
        "id": "red_storm",
        "type": "electric_storm",
        "damagePerSecond": 1.25,
        "intervalTicks": 40,
        "requiresExposure": true
      }
    ]
  },
  "spawnRules": [
    {
      "entity": "obsidian:ash_stalker",
      "weight": 80,
      "minGroupSize": 1,
      "maxGroupSize": 3,
      "minY": 0,
      "maxY": 220
    },
    {
      "entity": "obsidian:basalt_brute",
      "weight": 12,
      "minGroupSize": 1,
      "maxGroupSize": 1,
      "minY": -64,
      "maxY": 32
    }
  ],
  "travel": {
    "entryEnabled": true,
    "exitEnabled": true,
    "requiresUnlock": true,
    "entryItem": "obsidian:ashen_key",
    "returnDimension": "minecraft:overworld"
  }
}
```

### What creators can tune

- **World envelope:** namespaced ID, display name, vertical minimum, total height, default biome and cloud height.
- **Terrain:** empty/void dimension or a scripted block-population entrypoint. A script can build the initial platform, terrain, structures and landmarks using APIs the selected runtime actually exposes.
- **Environment:** weather mode, day/night cycle, fixed time, gravity multiplier, fog color/range and ambient sound identifier.
- **Survival impact (separate from advancement):** six player-facing threat presets (Safe, Low, Moderate, High, Extreme and Lethal), with independent threat, hostile spawn, mob health, mob damage and ambient damage multipliers.
- **Hazards:** heat, cold, toxic air, radiation, void, curse, electric storm and low oxygen, each with damage rate, tick interval, vertical bounds and exposure requirement.
- **Spawn rules:** entity ID, spawn weight, group size and optional vertical range.
- **Travel and death:** entry/exit switches, unlock requirement, key item, return dimension, respawn policy and death inventory penalty.

Survival presets are starting points, not locked difficulty modes. Mod authors can independently tune actual survival effects without changing the dimension advancement tier. Numeric controls are independently validated and bounded to prevent accidental unbounded settings. Existing schema-v1 files that use the old `danger` object remain readable; newly serialized files use `survival` to distinguish challenge from technical ambition.

## Bedrock native dimension support

The SDK's `toBedrockDimensionJson()` emits the native document subset:

- `minecraft:generation` with the currently documented `void` generator;
- `minecraft:dimension_height` with `min_y` and `height_range`;
- `minecraft:default_biome`;
- optional `minecraft:clouds` height.

The current Microsoft dimension reference documents height ranges from 16 to 1,024, vertical minimums from -512 to 512, and cloud heights from -512 to 512. It documents only the void generator for the native generation component. The Script API also provides `DimensionRegistry.registerCustomDimension(typeId)`, which must run during the system startup event and creates a void-generator dimension. Microsoft's current custom-dimension scripting tutorial labels this API path experimental. This is why Nexus represents populated terrain as a script-driven mode rather than claiming a native noise/terrain generator exists, and why the eventual runtime adapter must check the exact Minecraft/Script API version before enabling it.

References:
- [Microsoft Learn: dimension components](https://learn.microsoft.com/en-us/minecraft/creator/reference/content/dimensionreference/examples/dimensioncomponents/components?view=minecraft-bedrock-stable)
- [Microsoft Learn: DimensionRegistry Script API](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server/dimensionregistry?view=minecraft-bedrock-experimental)
- [Microsoft Learn: custom dimension scripting tutorial](https://learn.microsoft.com/en-us/minecraft/creator/documents/scripting/custom-dimension-api-tutorial?view=minecraft-bedrock-stable)
- [Microsoft Learn: dimension document](https://learn.microsoft.com/en-us/minecraft/creator/reference/content/dimensionreference/examples/dimensioncomponents/dimensiondocument?view=minecraft-bedrock-stable)
- [Microsoft Learn: 1.26.50 update notes](https://learn.microsoft.com/en-us/minecraft/creator/documents/update1.26.50?view=minecraft-bedrock-stable)

## Runtime activation contract

Advancement features are declarations, not runtime promises. The live adapter must expose and validate the concrete capabilities needed by each feature. A high advancement tier never implies increased survival difficulty.

Advanced declarations map to explicit runtime requirements through `requiredRuntimeCapabilities()`. The runtime adapter can compare that set with its advertised capabilities using `missingCapabilities(dimension)`; if any are missing, the dimension must remain unsupported rather than partially pretending to provide the advanced systems.

`NexusDimensionRegistry` stores validated declarations in the mod context. `NexusDimensionRuntimeAdapter` defines the boundary for a game-side implementation and has explicit capability identifiers for:

- custom dimension registration, height, biome and clouds;
- scripted terrain population;
- environment and physics;
- danger/hazard rules;
- entity spawn rules;
- travel and respawn rules.

The SDK also reserves named mixin points:

- `dimension.lifecycle.register`
- `dimension.world.populate`
- `dimension.player.enter`
- `dimension.player.exit`
- `dimension.environment.tick`
- `dimension.hazard.evaluate`
- `dimension.entity.spawn`
- `dimension.player.death`

These identifiers are stable API targets, not proof that the current client has implemented those hooks. The adapter must check its capability set and report unsupported dimensions before launch. A dimension is ACTIVE only after the actual runtime has registered it successfully.

## Current implementation status

Implemented in the Nexus launcher repository:

- typed custom dimension model and validation;
- five advancement tiers and a declarative catalogue of advanced dimension systems;
- six independent survival-threat presets plus individual numeric tuning;
- hazard, spawn, environment, terrain and travel/respawn descriptors;
- serialization to/from the Nexus dimension schema;
- conversion of native-compatible fields to Bedrock dimension JSON;
- mod-scoped duplicate-safe dimension registry;
- automatic validation of dimension JSON files within `data/dimensions/`;
- explicit runtime capability and activation-result contracts;
- reserved dimension mixin hook declarations.

Not yet implemented:

- executing a population script in the live game;
- applying fog, weather, time, gravity, hazards or custom spawn rules to gameplay;
- applying dimension-specific portal, key, death or respawn behavior;
- creating/activating the dimension through the Nexus Bedrock Client runtime.

The current stock-Minecraft adapter remains launch-only and does not advertise custom-dimension capabilities. The SDK and package format are ready for a compatible runtime adapter, but a mod must not be labelled as active until that adapter exists and end-to-end device tests pass.
