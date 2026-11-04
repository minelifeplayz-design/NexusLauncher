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
- Import the same Minecraft APK more than once into the Bedrock Client, assigning a different unique profile ID to each isolated game instance.
- Route APK/APKS imports from the companion launcher to the real Bedrock Client profile importer.
- Install explicitly permissioned, ABI-specific native `.bdmod` modules into a selected game profile; the client native loader loads compatible modules on the next launch.
- GitHub Actions builds two separate Android debug APKs: `Nexus-Launcher-debug.apk` (the companion launcher/modding workspace) and the LeviLaunchroid-based Nexus Bedrock Client (the game runtime). The launcher job runs unit tests and verifies the APK archive before uploading it.

## Modding documentation

- [BDMod format](docs/BDMOD_FORMAT.md)
- [BDMod runtime engine](docs/BDMOD_RUNTIME_ENGINE.md)
- [BDMod native gameplay modules](docs/BDMOD_NATIVE_RUNTIME.md)
- [Mobile BDMod build pipeline and language toolchain architecture](docs/BDMOD_BUILD_PIPELINE.md)
- [Dimension SDK](docs/DIMENSION_SDK.md)
- [Dimension Studio roadmap](docs/DIMENSION_STUDIO_ROADMAP.md)

## Important implementation status

The built-in builder validates and packages projects. It now supports explicitly declared precompiled native modules under `native/<abi>/`, provided the manifest declares the `native.code` capability and the ABI/path map. The Bedrock Client asks the player for consent, installs the native module into the selected profile, and the actual native loader loads compatible modules on the next game launch.

The bundled Android app does not yet include a C/C++/NDK compiler. Developers must build a compatible shared object with the pinned Preloader Android SDK and package it with the Nexus builder. The current client importer supports one primary native module library per BDMod; dependent shared-library staging and in-app native-module management still need work.

The companion Rhino JavaScript engine is not yet connected to real Bedrock game events. Declarative items, blocks, entities, custom dimensions and world behavior are not yet translated into live game registries. GLSL effect manifests remain opt-in declarations and are not compiled or rendered by the Bedrock renderer. These capabilities must not be reported as active merely because their declarations are present.

## Build

The launcher shell requires JDK 17 and Gradle 8.9:

```bash
gradle testDebugUnitTest assembleDebug
```

GitHub Actions is configured for pushes to `main` and `feature/**`. Download the `nexus-launcher-shell-debug-apk` and `nexus-bedrock-client-debug-apk` artifacts from a successful run, then extract and install the APKs separately. Debug APKs are for device testing and are not Play Store release builds. Do not commit signing keys or private credentials.
