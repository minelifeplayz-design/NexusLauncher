# Nexus BDMod package format v1

A `.bdmod` is a single distributable ZIP container. It is not a special Minecraft
file type recognized by the stock Minecraft UI. Nexus validates it, extracts its
Bedrock pack folders, and asks a compatible game-runtime adapter to install those
packs into the selected version's game data.

## Package layout

```text
example.bdmod
├── nexus.json
└── packs/
    ├── example-behavior/
    │   ├── manifest.json
    │   └── ... behavior-pack files ...
    └── example-resources/
        ├── manifest.json
        └── ... resource-pack files ...
```

Example `nexus.json`:

```json
{
  "formatVersion": 1,
  "id": "community.example-addon",
  "name": "Example Add-on",
  "version": "1.0.0",
  "description": "A sample pack pair.",
  "packs": [
    {
      "id": "example-behavior",
      "type": "behavior",
      "path": "packs/example-behavior/"
    },
    {
      "id": "example-resources",
      "type": "resource",
      "path": "packs/example-resources/"
    }
  ]
}
```

Each declared folder must contain a normal Bedrock `manifest.json`. Behavior
packs must declare a `data` module; resource packs must declare a `resources`
module. Pack UUIDs must be valid and unique. If a behavior pack depends on a
resource pack, its ordinary Bedrock manifest must declare that dependency UUID
and version.

## Validation and safety limits

The current Kotlin foundation validates:
- package format version, package ID, semantic package version, and declared pack types;
- pack manifest JSON, UUID, three-part version and matching module type;
- ZIP path traversal, backslash/absolute paths, entry count, archive size and expanded size;
- a maximum 128 MB archive, 256 MB expanded data, 4,096 entries, 16 packs, and 256 KB per index/manifest.

This validation is a format foundation, not a malware scanner. Content scripts and
other pack assets must still be treated as untrusted. Native executable extensions
must never be accepted as ordinary BDMod content.

## How a player enables it in a world

A single `.bdmod` file does **not** appear directly in Minecraft's world settings.
The installer/runtime adapter must:

1. Extract its behavior/resource packs into the selected Minecraft version's
   `behavior_packs` and `resource_packs` directories (or the equivalent paths
   in that runtime's isolated game-data root).
2. Keep the original pack UUIDs, versions, and dependency metadata.
3. Make those packs visible to that version of Minecraft.
4. Let the player open **Play → pencil/Edit world → Behavior Packs → My Packs**
   and activate the behavior pack, then open **Resource Packs → My Packs** and
   activate the resource pack when the add-on includes one. For a new world, these
   sections are available from the world creation settings.
5. If the game/runtime exposes a documented world-activation API, Nexus may offer
   an explicit “Activate for this world” action. It must write the world's
   normal pack activation/dependency records and show exactly which world is being
   changed; otherwise, world activation remains a player action inside Minecraft.

Resource-only packs belong under Resource Packs. Behavior packs belong under
Behavior Packs. A combined add-on can declare both in one `.bdmod` container.

## Current implementation status

`BdModPackage.kt` currently validates and safely extracts the container into a
staging directory. It does **not yet install the extracted folders into the
playable runtime, make them visible in Minecraft, or activate them for a world**.
That requires a version-specific game-data adapter and end-to-end tests against
the actual runtime. The UI must not report “installed” or “enabled in world” until
those steps succeed.
