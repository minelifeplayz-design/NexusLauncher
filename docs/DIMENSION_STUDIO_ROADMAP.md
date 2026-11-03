# Nexus Dimension Studio — Advanced Creator Roadmap

## Product goal

Nexus should let developers create a dimension from one unified `.bdmod`, then customize it far beyond a fixed list of vanilla settings. The advancement tier measures technical sophistication and available systems; it is never a difficulty or damage scale. Survival settings remain independently configurable.

The ambition is a dimension-authoring platform with a visual editor, a typed API, deterministic scripting, lifecycle hooks and explicit runtime capability reporting. The feature catalogue below describes the target SDK; it is not a claim that every capability is already implemented by the current Bedrock runtime.

## Authoring experience

A future Dimension Studio should have these workspaces:

1. **Overview:** namespaced ID, name, description, icon, author, version, dependencies, compatibility, tags and license.
2. **World shape:** minimum/maximum Y, height, void or generated terrain, chunk/population stages, structure placement, noise/biome blending, caves, landmarks and spawn points.
3. **Reality and physics:** gravity vectors and fields, local time scale, time dilation, velocity limits, fall behavior, coordinate transforms and region-specific physics.
4. **Environment:** day/night and celestial cycles, weather state machines, fog volumes, lighting, ambient sound zones, particles, sky presentation and environment transitions.
5. **Biomes and ecology:** custom biome definitions, climate curves, biome blending, vegetation/ore placement, water/lava-like fluids where supported, and environment-driven spawning.
6. **Content:** items, blocks, entities, components, recipes, effects, loot tables, structures and dimension-specific variants, using the unified mod content registry.
7. **Entity simulation:** spawn director, population budgets, group composition, AI profiles, schedules, territorial behavior, faction relations and dimension-specific attributes.
8. **Events and scripting:** typed lifecycle hooks, scheduled events, event graphs, script entrypoints, state machines and custom event channels.
9. **Travel and world rules:** portals, entry/exit gates, coordinates and transforms, return destinations, unlock predicates, travel cooldowns, death/respawn rules and cross-dimension event routing.
10. **Performance and diagnostics:** chunk-generation budgets, entity caps, tick budgets, memory limits, profiling, capability compatibility, validation reports and reproducible test seeds.
11. **Preview and testing:** a sandbox preview, safe test world, script dry-run, schema validation, capability audit, package lint and export to a single `.bdmod`.

## Target advanced dimension options

### World generation
- Void, fixed template, procedural or script-populated terrain modes.
- Ordered generation pipeline stages with before/after hooks.
- Seeded noise fields, height maps, density functions, cave/void carving and structure placement.
- Multiple terrain layers, floating islands, rings, nested regions and bounded sub-worlds.
- Region-specific generation profiles and biome blending.
- Generation budgets, deterministic seeds and migration/version rules for saved worlds.

### Reality, space and time
- Per-dimension and per-region gravity magnitude and direction.
- Gravity volumes, zero-gravity pockets and transition curves.
- Configurable time scale and event-clock domains, where supported by the game engine.
- Coordinate transforms, portals, linked regions and instanced spaces.
- Optional scripted spacetime effects and custom celestial cycles.
- Strict bounds and capability checks; never silently claim unsupported physics.

### Environment and presentation
- Dynamic weather state machines and weighted transitions.
- Region-based fog, lighting, ambience, particle and sky profiles.
- Day/night cycle duration, fixed time, multiple celestial phases and scheduled environment events.
- Biome-driven transitions and environment volumes.
- Rendering and camera extensions only when the client runtime exposes the relevant hook.

### Simulation and survival — independent axes
- Separate controls for hostile spawning, mob health/damage, ambient damage, hazards, respawn and death penalty.
- Per-biome and per-region spawn rules, entity budgets and spawn director policies.
- Hazard definitions with activation conditions, intervals, exposure checks and bounded effects.
- Survival can be peaceful at the Transcendent tier, or lethal at Foundation.

### Travel, multiplayer and persistence
- Multiple entry/exit points and directed portal graphs.
- Access predicates, keys/items, permissions, cooldowns and return-destination rules.
- Player/world state persistence and save migration versions.
- Cross-dimension events and instanced dimensions only where runtime support exists.
- Multiplayer synchronization and server-authoritative validation for shared-world rules.

## Proposed unified package layout

```text
example.bdmod
├── nexus.json
├── assets/
│   ├── icons/
│   ├── textures/
│   ├── sounds/
│   └── presentation/
├── data/
│   ├── dimensions/
│   ├── biomes/
│   ├── worldgen/
│   ├── structures/
│   ├── items/
│   ├── blocks/
│   ├── entities/
│   ├── components/
│   ├── recipes/
│   ├── loot/
│   └── events/
└── scripts/
    ├── main.js
    ├── dimensions/
    ├── generation/
    ├── events/
    └── travel/
```

This remains one mod root and one distribution package. Internal folders are organization within the mod, not separate behavior/resource packs.

## Runtime contract

The mod declares requested capabilities. At activation, Nexus compares them with capabilities actually implemented by the installed runtime. If a required capability is missing, report the exact missing systems and keep the dimension unsupported or inactive; do not silently degrade into a false success.

Every hook must be versioned and documented. Scripts need execution time limits, memory limits, permission/capability grants, safe file access, deterministic APIs where needed, and a way to disable a broken mod. Native code must not be smuggled in as an ordinary `.bdmod` script.

## Implementation phases

- **Phase 1 — schema and tooling:** typed dimension model, advancement feature catalogue, schema migration, editor-friendly JSON validation, capability requirement mapping and tests.
- **Phase 2 — creator UX:** dimension forms, presets for world/environment setup, advanced panels, validation messages, preview metadata and unified `.bdmod` packaging.
- **Phase 3 — script runtime:** sandboxed scripting, versioned lifecycle hooks, deterministic event dispatch, resource budgets and error reporting.
- **Phase 4 — live game integration:** implement one runtime capability at a time, starting with capabilities the chosen Bedrock runtime can genuinely support. Add in-game integration tests before advertising each capability.
- **Phase 5 — advanced simulation:** custom generation, physics/time, environment, portals, spawn director, persistence and multiplayer support as feasible in the engine.
- **Phase 6 — SDK maturity:** sample mods, compatibility matrix, API stability policy, migration tools, profiling and developer documentation.

## Current status

The repository already contains a typed dimension schema, survival tuning, an advancement tier/feature declaration model, a capability requirement contract, unified `.bdmod` validation and dimension SDK documentation. Those are the foundation, not a finished editor or a complete live game implementation. Most advanced systems listed here remain planned until implemented and tested against the actual game runtime.
