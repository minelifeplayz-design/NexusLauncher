# Nexus Launcher

Nexus is a mobile-first Android launcher and modding workspace for a future extensible Minecraft Bedrock client. The Android app is Kotlin + Jetpack Compose with a charcoal/crimson UI.

## Current launcher features

- Home, Versions, Mods, Build and Settings tabs.
- Create a starter `.bdmod` project directly on an Android device.
- Import a project folder through Android's file picker, edit files with an external file manager/editor, and build a single validated `.bdmod` archive.
- Inspect package identity, detected source languages, missing toolchains, build warnings and SHA-256; export the artifact with Android's document picker.
- Validate data JSON and opt-in mod-local rendering-effect manifests.
- Dimension SDK schemas, advancement/survival separation and explicit runtime capability declarations.
- First-version BDMod runtime engine: validated private installation, data metadata registration, versioned hook manifest validation, and sandboxed JavaScript entrypoint execution.
- Runtime engine tests for script events, Java interop denial, content metadata, dimensions and hook declarations.
- Runtime-neutral mod event host with capability grants, deterministic event ordering, handler limits and per-mod failure isolation (game events still need wiring in the Bedrock adapter).
- Unit tests for the mod event host and opt-in shader manifest validation.
- GitHub Actions builds the launcher shell and the separate LeviLaunchroid-based client APK.

## Modding documentation

- [BDMod format](docs/BDMOD_FORMAT.md)
- [BDMod runtime engine](docs/BDMOD_RUNTIME_ENGINE.md)
- [Mobile BDMod build pipeline and language toolchain architecture](docs/BDMOD_BUILD_PIPELINE.md)
- [Dimension SDK](docs/DIMENSION_SDK.md)
- [Dimension Studio roadmap](docs/DIMENSION_STUDIO_ROADMAP.md)

## Important implementation status

A successful `.bdmod` build currently validates and packages project files. It does **not** mean every language has a compiler bundled or that every included script, native extension, dimension feature or shader executes in-game.

JavaScript entrypoints execute in the embedded Rhino context with Java class access disabled and a bounded instruction budget. The engine registers data-driven definitions as Nexus metadata and validates versioned hook declarations. TypeScript, Java, Kotlin, C/C++, C# and Rust are recognized, but need compatible compiler adapters; this version does not bundle those compilers. The event bus needs the live Bedrock adapter to publish actual game events. Native binaries are blocked from ordinary packages until a trusted, ABI-aware extension loader exists.

Mod-local shader effect manifests are validated and kept opt-in. This does not enable a global shader pack or claim the current renderer compiles or applies the shader. Actual gameplay behavior still requires a bridge to the live Bedrock client runtime with the matching implemented capability. The current engine does not yet inject native mixins or activate custom dimensions, native content, or shaders in-game.

The companion launcher and the separate Bedrock client runtime are distinct components. The CI workflow builds them separately. Treat a workflow run as successful only after checking the matching commit and both job results.

## Build

The launcher shell requires JDK 17 and Gradle 8.9:

```bash
gradle testDebugUnitTest assembleDebug
```

GitHub Actions is configured for pushes to `main` and `feature/**`. Debug APKs are for testing and are not release-signed. Do not commit signing keys or private credentials.
