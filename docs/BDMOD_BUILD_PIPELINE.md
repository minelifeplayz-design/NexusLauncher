# Nexus BDMod Build Pipeline

## Purpose

The launcher includes a mobile-first project builder. A developer can keep a mod as an ordinary folder, edit it with Android file managers or external editors, import that folder through Android's Storage Access Framework, and build a single `.bdmod` archive without the visual Studio being required.

The same project format can be edited on a phone, tablet, or desktop. The launcher can export an editable source ZIP for a starter project, and imported projects are refreshed from their selected external folder before each build. A future Studio is an optional authoring tool over this project format, not a prerequisite for creating mods.

## Project folder

The project root contains `nexus.json`. It is the same package manifest used by the built artifact.

```text
my-mod/
├── nexus.json
├── assets/
├── data/
│   ├── blocks/
│   ├── items/
│   ├── entities/
│   ├── dimensions/
│   ├── biomes/
│   └── worldgen/
├── scripts/
├── mechanics/
├── rendering/
│   ├── materials/
│   └── shaders/
├── interface/
├── audio/
├── animation/
├── networking/
├── native/
├── java/
├── kotlin/
├── managed/
└── .bdmodignore
```

Folders are optional. Only files present in the project are packaged. `.bdmodignore` lists relative paths or directory prefixes to omit. The built-in ignore list also omits editor/build caches such as `.git`, `.idea`, `.gradle`, `.nexus-cache`, `build`, `dist`, and `node_modules`.

## Built-in launcher workflow

1. Create a starter project or import an existing project folder.
2. Nexus copies imported files to its private workspace; the original folder is not modified.
3. The builder validates `nexus.json`, entrypoint existence, paths, symbolic links, file counts, expanded size, and executable payloads. The only executable exception is a `.so` file explicitly mapped beneath `native/<abi>/` with the `native.code` capability.
4. It groups files by source language and invokes any registered, available language toolchain adapters.
5. It writes a reproducible ZIP-based `.bdmod` archive, adds `META-INF/nexus-build.json`, and validates the finished archive with `BdModPackage.inspect()`.
6. The build report displays package identity, file count, size, SHA-256, language disposition and any missing-toolchain warnings.
7. The user exports the resulting `.bdmod` through Android's document picker, or exports an editable project ZIP to continue editing the source with ordinary file-manager/editor apps.

Current limits match the package validator: maximum 128 MB compressed archive, 256 MB expanded contents and 4,096 entries. APK, DEX, DLL, dylib and EXE files are blocked. A precompiled `.so` can be packaged only through the explicit ABI-scoped `native.code` path; it is installed by the Bedrock Client's native loader after a separate permission prompt. See [BDMod native gameplay modules](BDMOD_NATIVE_RUNTIME.md).

## Language model

The package format is language-neutral. The builder recognizes these source families:

| Language / content | Current built-in behavior | Compiler requirement |
|---|---|---|
| JSON, YAML, TOML, XML | Bundled as data source | Runtime schema/loader |
| JavaScript | Executed by the embedded Rhino engine with Java class access disabled and an instruction budget | Live game-event bridge and implemented Nexus APIs |
| GLSL-style shader source | Bundled as shader source | A compatible renderer/backend compiler |
| TypeScript | Source detected and bundled with warning | TypeScript compiler adapter |
| Java | Source detected and bundled with warning | Java compiler/runtime adapter |
| Kotlin | Source detected and bundled with warning | Kotlin compiler/runtime adapter |
| C / C++ | Source detected and bundled with warning; declared precompiled ABI `.so` artifacts can be packaged | A native toolchain is still needed to compile source; runtime loader accepts compatible precompiled modules |
| C# | Source detected and bundled with warning | Compatible .NET compiler/runtime adapter |
| Rust | Source detected and bundled with warning | Target-aware Rust toolchain and trusted loader |
| Other files | Bundled unchanged | Depends on the consuming runtime |

**Important:** building a `.bdmod` currently means validating and packaging the project. It does not mean the launcher already ships compilers for C++, C#, Java, Kotlin or TypeScript, nor that the current Bedrock runtime executes arbitrary scripts or shaders. The launcher reports a missing compiler instead of labelling source as compiled bytecode.

## Language toolchain adapter contract

`BdModProjectCompiler.LanguageToolchain` is the extension point for compiler packs:

- Every adapter declares a stable ID and one source language.
- It reports whether the toolchain is available on the current device.
- It receives the private project root, the source files for its language and a private output directory.
- It must write only within that output directory and return relative package paths.
- The builder verifies each output path. Precompiled native libraries supplied in the project must be separately declared in `native.entries`; executable compilation remains gated on a native toolchain and runtime compatibility.
- Toolchain compilation status is recorded in the build metadata and report.

This makes language support extensible without pretending that a C++ compiler, JVM, Kotlin compiler or .NET runtime can be conjured from a source file. Toolchain packs must be versioned, signed or otherwise authenticated, target-aware, and installed with explicit permissions before being enabled.

## Roadmap for actual executable compilation

1. **Portable script runtime:** first version implemented with embedded Rhino, Java class access disabled, bounded script size/instruction execution, `api.log` and `api.on`. Continue hardening and connect real game events through the Bedrock adapter.
2. **JVM target:** add a Java/Kotlin toolchain distribution and decide whether mods run on a JVM-compatible runtime or are transformed into a supported Android runtime format.
3. **TypeScript:** ship a TypeScript compiler adapter that emits JavaScript compatible with the selected script engine.
4. **Native C/C++:** provide an on-device NDK/Clang toolchain pack for supported Android ABIs, reproducible SDK linkage and signing/provenance metadata. The native runtime loader now accepts explicitly declared precompiled modules with user consent.
5. **C# and Rust:** add compatible compiler/runtime packs and explicit platform capability checks.
6. **Shader compiler:** add renderer-specific GLSL validation/compilation or translation, with backend detection and local effect scopes so a mod shader does not require a global shader pack.
7. **Reproducible builds:** lock toolchain versions, dependency hashes, target ABIs, compiler flags and generated-artifact metadata.

A compiled artifact is only usable when the matching runtime adapter implements and advertises the required capability. Packaging source or compiler output does not itself activate gameplay behavior.

## Security model

- Ordinary `.bdmod` packages are data/source containers, not arbitrary native-code launchers.
- Toolchain adapters use private workspaces with validated relative output paths.
- Native code is accepted only under the ABI-scoped `native.code` permission and must be approved in the Bedrock Client.
- Mod permissions and runtime capabilities are independent of compiler availability.
- A mod's requested capabilities must be reviewed and enforced by the runtime.
- Build success means the package passed structural validation; it is not a malware scan or a guarantee of gameplay compatibility.

## Current implementation status

Implemented in the launcher branch:

- Build tab integrated into the Android launcher.
- Create a starter project on-device.
- Export editable source projects as ZIP files for use with ordinary file managers/editors.
- Import a project folder through Android's folder picker and refresh the source folder before each build.
- Build one `.bdmod` archive from an ordinary directory.
- Manifest, entrypoint, data-JSON and package validation.
- File/path/symlink/count/size checks and ignore rules.
- ABI-scoped precompiled native module validation and package inclusion, with explicit `native.code` capability and per-profile client installation.
- Language detection for JavaScript, TypeScript, Java, Kotlin, C/C++, C#, GLSL, Rust, common data formats and other assets.
- Optional language toolchain adapter interface.
- Build metadata, SHA-256 and export through Android's document picker.
- Graphics presets can be sent to Nexus Bedrock Client and written to the matching profile's minecraftpe/options.txt, with an automatic backup of the previous options file.
- Unit tests for starter builds, source export, language reporting, malformed data JSON, native payload rejection and entrypoint validation.

Not yet implemented:

- Bundled JavaScript/TypeScript, Java, Kotlin, C/C++, C# or Rust compiler toolchains.
- Execution of TypeScript, Java, Kotlin, C/C++, C# and Rust in the Bedrock runtime.
- On-device NDK/Clang toolchain installation, compiler output signing/provenance, multiple native dependency loading and a mod uninstall/update UI.
- Live shader compilation and in-game per-effect rendering.
- Automatic activation of Nexus-defined items, blocks, entities, dimensions, native mixins and shaders in the playable Bedrock runtime.

This status is deliberately explicit: the first compiler milestone delivers a real on-device package build pipeline, while executable language support is added only alongside its matching compiler and runtime implementation.


## Mod-local shader effect declarations

A project can declare a renderer-scoped effect in `rendering/effects/*.json` and keep its shader source under `rendering/shaders/`. Example:

```json
{
  "formatVersion": 1,
  "id": "example.portal-ripple",
  "target": "portal_surface",
  "scope": "mod_local",
  "shader": "rendering/shaders/portal.frag",
  "enabledByDefault": false,
  "uniforms": {
    "uTime": { "type": "float", "default": 0.0 }
  }
}
```

The builder validates the effect ID, local render target, scope, shader path, source extension, source size and opt-in default. Supported targets currently include portal surfaces, items, blocks, entities, HUD, dimension sky and world surfaces. Global targets and `globalShaderPack: true` are rejected. This allows a future renderer to apply a shader only to a portal surface or other specific effect instead of enabling a global shader pack.

This is currently **manifest validation and packaging only**. It does not compile GLSL, inject shaders into Minecraft, or render the effect in-game. That requires a versioned renderer adapter and a runtime capability that the actual client implements.
