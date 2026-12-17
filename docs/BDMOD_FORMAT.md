# BDMod package format (proposal v1)

BDMod is the Nexus-owned package container for Bedrock runtime extensions. The `.bdmod` suffix identifies a ZIP archive; it is not itself executable code.

## Design goals

- Keep the package format independent from LeviLauncher's `.levipack` extension.
- Reuse proven package concepts where appropriate: a root manifest, a relative native entry point, version compatibility metadata, mod-owned config/data folders, and a native lifecycle.
- Do not claim binary compatibility with LeviLauncher mods. A native library must be built against the exact Nexus runtime ABI and SDK version.
- Keep resource/behavior packs as ordinary Bedrock content where possible; do not load them as native code.
- Make imports safe: reject path traversal, duplicate entries, oversized archives, missing entry libraries, unsupported ABIs, and unsupported runtime API versions.

## Archive layout

```text
example.bdmod
├── manifest.json
├── native/
│   └── arm64-v8a/
│       └── libexample.so
├── config/
│   ├── config.json
│   └── config.schema.json
├── assets/
│   └── icon.png
└── README.md
```

The archive root must contain `manifest.json`. Native code is optional in future package kinds, but v1 of the importer accepts native packages only.

## Manifest v1

```json
{
  "format": "nexus-bdmod",
  "format_version": 1,
  "id": "com.example.examplemod",
  "name": "Example BDMod",
  "version": "1.0.0",
  "author": "Example Author",
  "description": "An example Nexus native mod.",
  "kind": "native",
  "runtime": {
    "id": "nexus-preloader",
    "api": 1
  },
  "minecraft_versions": ["1.21.*"],
  "abis": ["arm64-v8a"],
  "entrypoints": {
    "arm64-v8a": "native/arm64-v8a/libexample.so"
  },
  "permissions": [],
  "config": "config/config.json",
  "icon": "assets/icon.png"
}
```

### Required fields

| Field | Meaning |
|---|---|
| `format` | Must be `nexus-bdmod`. |
| `format_version` | Package schema version; v1 is `1`. |
| `id` | Stable identifier, 3–128 characters: letters, digits, dot, underscore, hyphen. |
| `name` | Display name. |
| `version` | Mod version string. |
| `kind` | `native` for v1. |
| `runtime.id` | Must identify the runtime ABI this binary targets. |
| `runtime.api` | Must match the runtime API implemented by Nexus. |
| `minecraft_versions` | Supported Bedrock versions; an empty list means the author makes no version claim, not guaranteed compatibility. |
| `abis` | Android ABIs the package contains. |
| `entrypoints` | ABI-to-library relative paths. Every path must stay inside the package. |

Optional fields include `author`, `description`, `permissions`, `config`, and `icon`. Permissions are declarations for user review; they are not an Android sandbox.

## Import and load lifecycle

1. Copy the selected document into a private staging folder.
2. Validate every ZIP entry name before writing it. Reject absolute paths, drive paths, backslashes, `..`, duplicate names, and paths that resolve outside staging.
3. Enforce archive entry-count, manifest-size, and expanded-size limits.
4. Parse and validate `manifest.json`.
5. Select an entrypoint for a device ABI supported by the runtime.
6. Verify the entrypoint exists and is a regular file; calculate its SHA-256 for diagnostics and future signature verification.
7. Move the complete staged directory into the selected game's mod directory.
8. Show the manifest, requested capabilities, publisher/source and hash to the user before enabling native execution.
9. At game startup, load the library into the game process and call the Nexus native loader's lifecycle registration API.
10. On disable/exit, call the mod's disable/unload lifecycle and release owned resources where supported.

Importing a package must never execute its native library. Loading happens only after an explicit enable action and only in a compatible game runtime.

## Security and compatibility

A native `.so` runs with the privileges of the launcher/game process. A manifest permission list does not restrict it. Nexus must therefore treat native mods as trusted executable code, warn on first enable, support disable/recovery, and prefer signed releases from trusted publishers.

The importer currently validates and extracts the v1 archive only. It does **not** load or inject native libraries. The Nexus preloader ABI, C++ SDK, signature verification, hook/patch API, and lifecycle bridge are separate implementation work.

## Relationship to LeviLauncher

LeviLauncher Android's current native-mod path uses a root `manifest.json` with `type: preload-native` and `entry`, imports the package into a mod directory, checks Minecraft version compatibility, calls `System.load()`, then calls JNI methods in `ModManager` to register the library with the Preloader SDK. The `.levipack` is a container; the native library and preloader API do the runtime work.

Nexus borrows the package-management pattern, not the upstream file extension or an assumption of binary compatibility. See [LEVIPACK_TECHNICAL_ANALYSIS.md](LEVIPACK_TECHNICAL_ANALYSIS.md).

## Future versions

- v1.1: optional Ed25519 publisher signatures and per-file hashes.
- v1.2: content-only packages that install supported `.mcpack` / `.mcaddon` assets without native loading.
- v2: dependency declarations and a stable Nexus SDK ABI after the runtime API is frozen.
