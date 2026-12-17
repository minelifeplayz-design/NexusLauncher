# Installed Minecraft and imported APK runtime

## Required user experience

Nexus must show the installed Google Play Minecraft as a normal selectable instance, alongside imported APK instances. Pressing Play must launch the selected instance inside the Nexus runtime. It must not simply call `getLaunchIntentForPackage()` and hand control to the standalone Minecraft app.

## Installed game

The official Google Play installation is the trusted/licensed base. Current upstream LeviLauncher Android documentation requires Minecraft Bedrock 1.21.80 or later, Android 9+, and ARM64. Nexus should detect the package `com.mojang.minecraftpe`, inspect its version and installer source, and display compatibility status. Detection alone does not provide an in-process runtime.

## Imported versions

APK import must not call Android's package installer. For a supported official APK, Nexus should:
- accept a single APK and supported split APK sets;
- validate package name, version, signing identity where applicable, ABI and supported runtime range;
- preserve the imported APK bytes under an instance-specific directory;
- extract and stage native libraries using the same tested process as the upstream runtime;
- create an instance manifest and isolated game-data workspace;
- make the instance selectable only after runtime preparation succeeds.

## In-process launch

The real LeviLauncher-style launch requires porting a coherent set of upstream components, not just the UI or an intent helper:

- game/APK instance management and version metadata;
- APK/split package inspection and native library extraction;
- runtime preparation and environment setup;
- preloader and its native dependencies;
- the in-process Minecraft loading/game activities;
- Android manifest declarations, resources, permissions and lifecycle/configuration handling;
- native CMake/NDK configuration and all compatible native libraries.

All upstream-derived files must retain required Apache-2.0 notices, and modified upstream files must be marked as changed. Check every binary and third-party dependency's individual licence before copying it.

## Current implementation boundary

The current Versions screen detects the installed package and opens it as a separate Android app. The APK importer copies and fingerprints a single APK but does not launch it. These are prototype capabilities only; neither is the required in-process runtime.
