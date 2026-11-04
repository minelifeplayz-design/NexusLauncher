# Nexus Launcher

Nexus is intended to be a **single installed Android app and single APK** that combines the version catalogue, profile manager, BedLoader mod workspace, and the Bedrock game runtime. The Android UI is Kotlin + Jetpack Compose with a charcoal/crimson theme. Managed Minecraft versions are meant to live as isolated profiles inside Nexus; installing a version must not replace or uninstall the user's existing Minecraft app.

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
- Single-APK merge pipeline: the manual Android workflow combines the Nexus Compose UI with the pinned runtime under application ID `com.nexuslauncher`. Nexus now owns the isolated-profile list and Play buttons; those call the runtime launch API directly. The runtime activity is used internally for APK/profile import and returns to Nexus after import. This merge has not yet been APK-build- or device-verified.
- Install explicitly permissioned, ABI-specific native `.bdmod` modules into a selected game profile; the embedded runtime's native loader loads compatible modules on the next launch.
- Live APKSum version catalogue with a one-tap Install flow: Nexus resolves a direct HTTPS APK URL when the provider exposes one, downloads to persistent app-private storage, checks the ZIP/package identity, and forwards the file to the embedded runtime's signer-validated isolated-profile importer. If the provider gates the file behind interactive verification, the flow fails safely and the single global Import APK option remains available.
- One global **Import APK** action for versions missing from the catalogue, plus **Create isolated profile from installed Minecraft**, which packages the installed base APK and split APKs into a private `.apks` bundle without installing another Android app.

## Modding documentation

- [BDMod format](docs/BDMOD_FORMAT.md)
- [BDMod runtime engine](docs/BDMOD_RUNTIME_ENGINE.md)
- [BDMod native gameplay modules](docs/BDMOD_NATIVE_RUNTIME.md)
- [Mobile BDMod build pipeline and language toolchain architecture](docs/BDMOD_BUILD_PIPELINE.md)
- [Dimension SDK](docs/DIMENSION_SDK.md)
- [Dimension Studio roadmap](docs/DIMENSION_STUDIO_ROADMAP.md)

## Important implementation status

The built-in builder validates and packages projects. It now supports explicitly declared precompiled native modules under `native/<abi>/`, provided the manifest declares the `native.code` capability and the ABI/path map. The embedded runtime asks the player for consent, installs the native module into the selected profile, and the actual native loader loads compatible modules on the next game launch.

The bundled Android app does not yet include a C/C++/NDK compiler. Developers must build a compatible shared object with the pinned Preloader Android SDK and package it with the Nexus builder. The current runtime importer supports one primary native module library per BDMod; dependent shared-library staging and in-app native-module management still need work.

The BedLoader adapters are under development. Supported Script API events and basic behavior/resource-pack conversion have been added in the integration branch but are not yet verified in a live game session. GLSL effect manifests are not rendered by the Bedrock renderer. These capabilities must not be reported as active merely because their declarations are present.

## Build

The Android workflow is **manual-only**. It checks out the pinned LeviLaunchroid runtime, applies Nexus safety patches, merges the Nexus UI/resources/BedLoader tools into that runtime project, and is configured to produce one `Nexus-Launcher-debug.apk` with application ID `com.nexuslauncher`.

No build was triggered during these code edits, so compilation, APK output, and device launch are **not yet verified**. Use the GitHub Actions workflow's `workflow_dispatch` control when you're ready to test. Do not commit signing keys or private credentials.
