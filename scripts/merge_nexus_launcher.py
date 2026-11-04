#!/usr/bin/env python3
"""Merge Nexus's launcher UI into the pinned LeviLaunchroid app so CI emits one APK.

The upstream runtime remains a separate source dependency during CI, but the
installed product is one Android application ID and one package. No APK is
downloaded or built by this script; it only prepares the checkout.
"""
from __future__ import annotations

import argparse
import re
import shutil
from pathlib import Path


def replace_once(path: Path, old: str, new: str, label: str) -> None:
    text = path.read_text(encoding="utf-8")
    count = text.count(old)
    if count != 1:
        raise SystemExit(f"{label}: expected exactly one match in {path}, got {count}")
    path.write_text(text.replace(old, new, 1), encoding="utf-8")


def merge_sources(nexus: Path, runtime: Path) -> None:
    source = nexus / "app/src/main"
    target = runtime / "app/src/main"
    kotlin_target = target / "java/com/nexuslauncher"
    kotlin_target.mkdir(parents=True, exist_ok=True)
    for file in (source / "java/com/nexuslauncher").glob("*.kt"):
        shutil.copy2(file, kotlin_target / file.name)

    # Preserve the upstream runtime's file-provider paths and add the one
    # cache directory required by Nexus's APK/file handoff.
    paths = target / "res/xml/file_provider_paths.xml"
    paths_text = paths.read_text(encoding="utf-8")
    if 'name="nexus_apk_installs"' not in paths_text:
        paths_text = paths_text.replace(
            "</paths>",
            '    <files-path name="nexus_apk_installs" path="apk-installs/" />\n</paths>',
        )
        paths.write_text(paths_text, encoding="utf-8")

    # Nexus app icon assets. Keep all original LeviLaunchroid runtime screens,
    # layouts, and resources, but use Nexus's launcher icon for the one app.
    for rel in ("drawable-nodpi", "drawable", "mipmap-anydpi-v26",
                "mipmap-hdpi", "mipmap-mdpi", "mipmap-xhdpi",
                "mipmap-xxhdpi", "mipmap-xxxhdpi"):
        src = source / "res" / rel
        dst = target / "res" / rel
        if src.exists():
            dst.mkdir(parents=True, exist_ok=True)
            for file in src.iterdir():
                if file.is_file() and not file.name.startswith("."):
                    shutil.copy2(file, dst / file.name)
    colors = source / "res/values/nexus_launcher_icon_colors.xml"
    if colors.exists():
        shutil.copy2(colors, target / "res/values/nexus_launcher_icon_colors.xml")

    build = runtime / "app/build.gradle"
    gradle = build.read_text(encoding="utf-8")
    if "org.jetbrains.kotlin.plugin.compose" not in gradle:
        gradle = gradle.replace(
            "plugins {",
            "plugins {\n    id 'org.jetbrains.kotlin.plugin.compose' version '2.3.0'",
            1,
        )
    gradle = gradle.replace('applicationId "com.nexuslauncher.client"',
                            'applicationId "com.nexuslauncher"')
    if "compose = true" not in gradle:
        gradle = gradle.replace(
            "buildFeatures {\n        viewBinding true\n    }",
            "buildFeatures {\n        viewBinding true\n        compose true\n    }",
            1,
        )
    compose_deps = """
    // Nexus Launcher UI and BedLoader tooling, merged into this same APK.
    implementation platform('androidx.compose:compose-bom:2024.12.01')
    implementation 'androidx.activity:activity-compose:1.10.0'
    implementation 'androidx.core:core-ktx:1.15.0'
    implementation 'androidx.compose.ui:ui'
    implementation 'androidx.compose.ui:ui-graphics'
    implementation 'androidx.compose.ui:ui-tooling-preview'
    implementation 'androidx.compose.material3:material3'
    implementation 'androidx.compose.material:material-icons-extended'
    implementation 'androidx.lifecycle:lifecycle-runtime-ktx:2.8.7'
    implementation 'androidx.lifecycle:lifecycle-runtime-compose:2.8.7'
    implementation 'androidx.documentfile:documentfile:1.0.1'
    implementation 'org.mozilla:rhino:1.7.15'
    implementation 'org.jsoup:jsoup:1.18.3'
"""
    if "Nexus Launcher UI and BedLoader tooling" not in gradle:
        gradle = gradle.replace("dependencies {", "dependencies {\n" + compose_deps, 1)
    build.write_text(gradle, encoding="utf-8")

    # Rhino's optional JavaBean introspection bridge references java.beans,
    # which is not part of Android's runtime API. Rhino's Android-compatible
    # scripting path does not require these desktop-only classes; suppress
    # only those missing optional references so R8 can finish minification.
    proguard = runtime / "app/proguard-rules.pro"
    if not proguard.is_file():
        raise SystemExit("R8 compatibility fix: upstream app/proguard-rules.pro is missing")
    proguard_text = proguard.read_text(encoding="utf-8")
    rule = "-dontwarn java.beans.**"
    if rule not in proguard_text:
        proguard.write_text(proguard_text.rstrip() + "\n\n# Rhino optional desktop-only JavaBeans bridge is unavailable on Android.\n" + rule + "\n", encoding="utf-8")

    manifest = target / "src/main/AndroidManifest.xml"
    xml = manifest.read_text(encoding="utf-8")
    launcher_filter = """            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>"""
    if xml.count(launcher_filter) != 1:
        raise SystemExit("Manifest merge: expected one upstream launcher intent filter")
    xml = xml.replace(launcher_filter, "", 1)
    nexus_activity = """
        <activity
            android:name="com.nexuslauncher.MainActivity"
            android:exported="true"
            android:screenOrientation="unspecified"
            android:theme="@android:style/Theme.Material.Light.NoActionBar">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
"""
    anchor = "    <application"
    if xml.count(anchor) != 1:
        raise SystemExit("Manifest merge: could not locate application element")
    xml = xml.replace(anchor, anchor, 1)
    # Put the new activity immediately inside the application element.
    app_open = xml.find(">", xml.find("<application"))
    xml = xml[:app_open + 1] + nexus_activity + xml[app_open + 1:]
    xml = xml.replace('android:label="@string/app_name"',
                      'android:label="Nexus Launcher"', 1)
    manifest.write_text(xml, encoding="utf-8")

    main = kotlin_target / "MainActivity.kt"
    code = main.read_text(encoding="utf-8")
    code = code.replace('private const val NEXUS_RUNTIME_PACKAGE = "com.nexuslauncher.client"',
                        'private const val NEXUS_RUNTIME_PACKAGE = "com.nexuslauncher"')
    old_launch = """        val intent = context.packageManager.getLaunchIntentForPackage(NEXUS_RUNTIME_PACKAGE)
        if (intent != null) {
            runCatching { context.startActivity(intent) }
                .onFailure { Toast.makeText(context, "Could not open the Nexus Bedrock Client.", Toast.LENGTH_LONG).show() }
        } else {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(NEXUS_CLIENT_BUILDS_URL)))
            }.onFailure {
                Toast.makeText(context, "Open the NexusLauncher GitHub Actions page to download the Bedrock Client APK.", Toast.LENGTH_LONG).show()
            }
        }"""
    new_launch = """        runCatching {
            context.startActivity(Intent().setClassName(context, NEXUS_RUNTIME_MAIN_ACTIVITY))
        }.onFailure {
            Toast.makeText(context, "Could not open the Bedrock runtime: ${it.message ?: "unknown error"}", Toast.LENGTH_LONG).show()
        }"""
    if old_launch in code:
        code = code.replace(old_launch, new_launch, 1)
    code = code.replace("Nexus Bedrock Client", "Nexus Bedrock runtime")
    code = code.replace("Bedrock Client", "Bedrock runtime")

    # The upstream splash activity normally performs these startup tasks. Nexus
    # becomes the launcher activity, so preserve its storage and signature-rule
    # initialization directly in the Nexus activity.
    startup_anchor = "        super.onCreate(savedInstanceState)\n        setContent"
    startup_replacement = """        super.onCreate(savedInstanceState)
        Thread { runCatching { org.levimc.launcher.util.LauncherStorage.ensureNoMedia(applicationContext) } }.start()
        runCatching { org.levimc.launcher.preloader.PreloaderSignatureRulesManager.refreshOnLauncherStart(applicationContext) }
        setContent"""
    if code.count(startup_anchor) != 1:
        raise SystemExit("Single-app merge failed: could not add runtime startup initialization")
    code = code.replace(startup_anchor, startup_replacement, 1)
    main.write_text(code, encoding="utf-8")

    workspace = kotlin_target / "VersionWorkspace.kt"
    ws = workspace.read_text(encoding="utf-8")
    ws = ws.replace('"com.nexuslauncher.client"', '"com.nexuslauncher"')
    workspace.write_text(ws, encoding="utf-8")

    # The app is a single installed package. A second client package must never
    # be required for imports, mods, profiles, or launching.
    if 'applicationId "com.nexuslauncher"' not in build.read_text(encoding="utf-8"):
        raise SystemExit("Single-app merge failed: runtime applicationId was not changed")
    if "com.nexuslauncher.MainActivity" not in manifest.read_text(encoding="utf-8"):
        raise SystemExit("Single-app merge failed: Nexus activity missing from manifest")
    merged_main = main.read_text(encoding="utf-8")
    if 'NEXUS_RUNTIME_PACKAGE = "com.nexuslauncher.client"' in merged_main or 'setClassName("com.nexuslauncher.client"' in merged_main:
        raise SystemExit("Single-app merge failed: launcher still targets a companion package")
    if "getLaunchIntentForPackage(NEXUS_RUNTIME_PACKAGE)" in merged_main:
        raise SystemExit("Single-app merge failed: launcher still uses package-manager handoff instead of the embedded runtime activity")


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("runtime", type=Path)
    parser.add_argument("--nexus-repo", type=Path, required=True)
    args = parser.parse_args()
    merge_sources(args.nexus_repo.resolve(), args.runtime.resolve())
    print("Merged Nexus launcher UI, BedLoader tools, resources, and runtime into one application package.")


if __name__ == "__main__":
    main()
