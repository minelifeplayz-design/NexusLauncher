#!/usr/bin/env python3
"""Static guardrails for the single-app version-install flow. Does not build an APK."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def read(path: str) -> str:
    file = ROOT / path
    if not file.is_file():
        raise SystemExit(f"Required source file missing: {path}")
    return file.read_text(encoding="utf-8")


main = read("app/src/main/java/com/nexuslauncher/MainActivity.kt")
downloader = read("app/src/main/java/com/nexuslauncher/ApkSumVersionDownloader.kt")
installed = read("app/src/main/java/com/nexuslauncher/InstalledMinecraftProfileSource.kt")
workspace = read("app/src/main/java/com/nexuslauncher/VersionWorkspace.kt")
runtime_patch = read("scripts/prepare_nexus_runtime.py")
merge = read("scripts/merge_nexus_launcher.py")
paths = read("app/src/main/res/xml/nexus_file_paths.xml")
workflow = read(".github/workflows/android.yml")

assert main.count('Text("Import APK")') == 1, "Expected one global Import APK button"
assert main.count("apkPicker.launch(") == 1, "APK picker must not be repeated on version cards"
assert 'Text("Install version")' in main, "Version cards must use Install version"
assert 'Text("Import to Nexus")' not in main, "Remove per-version import actions"
assert 'private const val NEXUS_RUNTIME_PACKAGE = "com.nexuslauncher"' in main
assert "getLaunchIntentForPackage(NEXUS_RUNTIME_PACKAGE)" not in main
assert "ApkSumVersionDownloader.download(" in main
assert "MinecraftLauncher(activity).launch(Intent(), selected" in main
assert 'Text("YOUR ISOLATED PROFILES"' in main
assert "VersionManager.initializeAsync(context)" in main
assert 'File(context.filesDir, "apk-installs")' in downloader
assert "resolveDirectApkUrl(pageUrl)" in downloader
assert 'packageName != "com.mojang.minecraftpe"' in downloader
assert "PackageManager.PackageInfoFlags.of(0L)" in installed
assert 'if (index == 0) "base.apk"' in installed
assert "splitSourceDirs" in installed
assert 'com.nexuslauncher.IMPORT_MINECRAFT_APK' in runtime_patch
assert 'com.nexuslauncher.APPLY_OPTIMIZATION_PROFILE' in runtime_patch
assert "nexusExternalImportPending" in runtime_patch
assert "setOnImportExitListener" in runtime_patch
assert '"com.nexuslauncher.client"' not in workspace
assert 'applicationId "com.nexuslauncher"' in merge
assert '<files-path name="apk_installs" path="apk-installs/" />' in paths
assert "workflow_dispatch:" in workflow
assert "assembleDebug" in workflow
print("Nexus source invariants passed. No APK was built by this validator.")
