# Nexus BDMod package format v1 — unified mod root

A `.bdmod` is one distributable ZIP container, conceptually similar to a Java mod's single `.jar` download. **The creator-facing package has one mod root, not separate behavior-pack and resource-pack folders.** The file extension is Nexus-specific; stock Minecraft does not recognize `.bdmod` directly.

## Package layout

```text
example.bdmod
├── nexus.json          # identity, version, capabilities
├── assets/
│   ├── textures/
│   ├── models/
│   ├── sounds/
│   └── ui/
├── data/
│   ├── dimensions/
│   │   └── ashen_wastes.json
│   └── recipes.json
└── scripts/
    ├── main.js
    └── dimensions/
        └── ashen_wastes.js
```

The folders are illustrative, not all required. A simple mod can contain only `nexus.json` and the files it uses. Creators do not need to create two packs. The Nexus installer and a compatible runtime adapter own the work of translating the unified package into whatever internal representation the selected runtime requires.

Example `nexus.json`:

```json
{
  "formatVersion": 1,
  "id": "community.example-mod",
  "name": "Example Mod",
  "version": "1.0.0",
  "description": "A single unified Nexus mod.",
  "entrypoint": "scripts/main.js",
  "capabilities": [
    "gameplay.recipes",
    "assets.textures",
    "game.dimensions.custom",
    "game.dimensions.danger-profile",
    "game.dimensions.scripted-terrain"
  ]
}
```

`entrypoint` is optional and, when present, must point to a file inside the archive. Custom dimension definitions are discovered from `data/dimensions/**/*.json`; they are part of the same mod root, not a separate Behavior Pack. A maximum of 64 dimension definitions is accepted, each up to 128 KB, and the validator checks their schema and duplicate IDs. `capabilities` is a declaration of what the mod needs, **not proof that the selected runtime supports those features**. The runtime must reject or clearly mark unsupported capabilities. Asset and data folder conventions can evolve with the Nexus mod SDK while preserving one package and one installed mod entry.

## Validation and safety limits

The Kotlin foundation validates:
- format version, package ID, semantic package version, and basic metadata;
- optional entrypoint path and declared capability IDs;
- ZIP path traversal, duplicate paths, backslashes/absolute paths, entry count, archive size and expanded size;
- a maximum 128 MB archive, 256 MB expanded data, 4,096 entries, and 256 KB index;
- rejects common native executable file extensions in ordinary content packages.

This is validation, not a malware scanner or a sandbox. Mod scripts and assets are untrusted input. Native game extensions need a separate trusted, runtime-specific SDK and installation policy; they must not be smuggled into ordinary `.bdmod` content.

## Runtime reality and current status

The single-root package format is a **Nexus-facing design**. Bedrock's existing content loader does not automatically interpret arbitrary `assets/`, `data/`, or `scripts/` files as a universal mod. A compatible runtime adapter and mod SDK must implement each capability and map it into supported game APIs. The launcher must not claim a mod is active merely because it can validate or extract it.

Current code validates and extracts the unified container into a staging directory. It does **not yet** install the mod into the playable runtime, translate content to runtime-specific structures, or activate gameplay features. Those steps require a version-specific adapter and end-to-end tests against the actual runtime.


## Custom dimensions in a BDMod

A dimension file under `data/dimensions/` uses the Nexus dimension schema (see [DIMENSION_SDK.md](DIMENSION_SDK.md)). It describes the dimension ID, vertical range, default biome and cloud height, plus Nexus-only profiles for scripted block population, environment, danger, spawn rules and travel/respawn behavior.

Creators still author and distribute one `.bdmod`. Nexus may translate the native-compatible part to the Bedrock dimension document and prepare script/runtime inputs internally. That internal translation does not change the creator-facing package into separate resource and behavior pack downloads.

Dimension scripts are untrusted mod content. The package validator only checks that a referenced population entrypoint is a safe path under `scripts/`; it does not execute JavaScript. Script execution and each gameplay capability must be implemented and advertised by a compatible runtime adapter.


## Mobile project building and language toolchains

The Android launcher now includes a **Build** tab. Creators can generate a starter project, import an ordinary folder using Android's folder picker, build a validated `.bdmod`, inspect source-language status and export the artifact. See [BDMod Build Pipeline](BDMOD_BUILD_PIPELINE.md) for the project layout, toolchain adapter contract and implementation status.

The project format is language-neutral and can carry JavaScript, TypeScript, Java, Kotlin, C/C++, C#, Rust, GLSL-style shader source, data definitions and ordinary assets. The current built-in compiler milestone validates and packages these files; it does **not** ship compilers for every language. Languages requiring a compiler are marked as needing a toolchain until a compatible adapter is installed. Native executable files remain blocked from ordinary `.bdmod` packages until Nexus has a trusted, ABI-aware runtime extension loader.

A successful package build means the archive passed structural validation. It does not mean the Bedrock runtime can execute every included script, class, native module or shader.
