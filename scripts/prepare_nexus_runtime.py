#!/usr/bin/env python3
"""Prepare the pinned Apache-2.0 LeviLaunchroid runtime as the Nexus Bedrock Client.

This script runs in CI after a clean checkout of LiteLDev/LeviLaunchroid.
It performs small, explicit branding and security patches; it fails closed when
upstream source no longer matches the reviewed patch points.
"""
from __future__ import annotations

import argparse
import re
import shutil
from pathlib import Path


def replace_once(path: Path, old: str, new: str, label: str) -> None:
    content = path.read_text(encoding="utf-8")
    count = content.count(old)
    if count != 1:
        raise SystemExit(f"{label}: expected exactly one match in {path}, found {count}")
    path.write_text(content.replace(old, new, 1), encoding="utf-8")


def add_modification_notice(path: Path) -> None:
    content = path.read_text(encoding="utf-8")
    marker = "// Nexus Launcher modification: see third_party/levilaunchroid/NOTICE.md."
    if marker in content:
        return
    first_newline = content.find("\n")
    if first_newline < 0:
        raise SystemExit(f"Cannot add modification notice to {path}")
    content = content[: first_newline + 1] + "\n" + marker + "\n" + content[first_newline + 1 :]
    path.write_text(content, encoding="utf-8")


def patch_signing_validation(runtime: Path) -> None:
    utils = runtime / "app/src/main/java/org/levimc/launcher/util/ApkUtils.java"
    installer = runtime / "app/src/main/java/org/levimc/launcher/util/ApkInstaller.java"

    content = utils.read_text(encoding="utf-8")
    content = content.replace(
        "getPackageArchiveInfo(uri.getPath(), 0)",
        "getPackageArchiveInfo(uri.getPath(), PackageManager.GET_SIGNING_CERTIFICATES)",
    )
    content = content.replace(
        "getPackageArchiveInfo(tempFile.getAbsolutePath(), 0)",
        "getPackageArchiveInfo(tempFile.getAbsolutePath(), PackageManager.GET_SIGNING_CERTIFICATES)",
    )
    content = content.replace(
        "getPackageArchiveInfo(tempApkFile.getAbsolutePath(), 0)",
        "getPackageArchiveInfo(tempApkFile.getAbsolutePath(), PackageManager.GET_SIGNING_CERTIFICATES)",
    )
    predicate = (
        '"com.mojang.minecraftpe".equals(packageName) && '
        "versionName != null && !versionName.isEmpty()"
    )
    if content.count(predicate) != 3:
        raise SystemExit(
            "APK signature patch: expected two standalone APK checks and one APKS base check"
        )
    content = content.replace(
        predicate,
        '"com.mojang.minecraftpe".equals(packageName) && '
        "versionName != null && !versionName.isEmpty() && "
        "isTrustedMinecraftSigner(context, info)",
    )

    helper = r'''
    /**
     * Checks the imported Minecraft APK against the signing-certificate lineage
     * of the installed Play Store copy. A matching package name alone is not
     * enough: a repacked APK could contain altered native libraries.
     */
    public static boolean isTrustedMinecraftApk(Context context, File apkFile) {
        try {
            PackageInfo archiveInfo = context.getPackageManager().getPackageArchiveInfo(
                    apkFile.getAbsolutePath(), PackageManager.GET_SIGNING_CERTIFICATES);
            return archiveInfo != null
                    && "com.mojang.minecraftpe".equals(archiveInfo.packageName)
                    && isTrustedMinecraftSigner(context, archiveInfo);
        } catch (Exception error) {
            return false;
        }
    }

    private static boolean isTrustedMinecraftSigner(Context context, PackageInfo archiveInfo) {
        try {
            PackageManager pm = context.getPackageManager();
            PackageInfo installedInfo = pm.getPackageInfo(
                    "com.mojang.minecraftpe", PackageManager.GET_SIGNING_CERTIFICATES);
            if (installedInfo.signingInfo == null || archiveInfo.signingInfo == null) {
                return false;
            }

            android.content.pm.Signature[] importedSigners =
                    archiveInfo.signingInfo.getApkContentsSigners();
            if (importedSigners == null || importedSigners.length == 0) {
                return false;
            }

            java.util.Set<String> imported = signatureFingerprints(importedSigners);
            if (archiveInfo.signingInfo.hasMultipleSigners()) {
                android.content.pm.Signature[] installedSigners =
                        installedInfo.signingInfo.getApkContentsSigners();
                return imported.equals(signatureFingerprints(installedSigners));
            }

            android.content.pm.Signature[] trustedHistory =
                    installedInfo.signingInfo.hasMultipleSigners()
                            ? installedInfo.signingInfo.getApkContentsSigners()
                            : installedInfo.signingInfo.getSigningCertificateHistory();
            if (imported.size() != 1 || trustedHistory == null) {
                return false;
            }
            return signatureFingerprints(trustedHistory).contains(imported.iterator().next());
        } catch (Exception error) {
            return false;
        }
    }

    private static java.util.Set<String> signatureFingerprints(
            android.content.pm.Signature[] signatures) throws Exception {
        java.util.Set<String> fingerprints = new java.util.HashSet<>();
        if (signatures == null) return fingerprints;
        java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
        for (android.content.pm.Signature signature : signatures) {
            byte[] hash = digest.digest(signature.toByteArray());
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte value : hash) {
                hex.append(String.format(java.util.Locale.ROOT, "%02x", value & 0xff));
            }
            fingerprints.add(hex.toString());
        }
        return fingerprints;
    }

'''
    anchor = "    public static String abiToSystemLibDir(String abi) {"
    if content.count(anchor) != 1:
        raise SystemExit("APK signature patch: could not locate ApkUtils insertion point")
    content = content.replace(anchor, helper + anchor, 1)
    utils.write_text(content, encoding="utf-8")

    install_anchor = "                postProgress(PROGRESS_COPY_DONE);"
    install_guard = r'''                // Verify every APK (base and split) before extracting/loading native code.
                for (File candidate : apkFilesToExtract) {
                    if (!ApkUtils.isTrustedMinecraftApk(context, candidate)) {
                        throw new SecurityException(
                                "Minecraft APK signature does not match the installed Play Store copy.");
                    }
                }

'''
    replace_once(installer, install_anchor, install_guard + install_anchor,
                 "verify base and split APK signatures")


def allow_experimental_legacy_versions(runtime: Path) -> None:
    launcher = runtime / "app/src/main/java/org/levimc/launcher/core/minecraft/MinecraftLauncher.java"
    content = launcher.read_text(encoding="utf-8")
    old = r'''                        if (major < 1 || (major == 1 && minor < 21) || (major == 1 && minor == 21 && patch < 80)) {
                            activity.runOnUiThread(() -> {
                                new org.levimc.launcher.ui.dialogs.CustomAlertDialog(activity)
                                        .setTitleText(activity.getString(org.levimc.launcher.R.string.unsupported_version_title))
                                        .setMessage(activity.getString(org.levimc.launcher.R.string.unsupported_version_msg))
                                        .setPositiveButton(activity.getString(org.levimc.launcher.R.string.back), null)
                                        .show();
                            });
                            notifyLaunchFailed(callback, new IllegalStateException("Unsupported version"));
                            return;
                        }'''
    new = r'''                        if (major < 1 || (major == 1 && minor < 21) || (major == 1 && minor == 21 && patch < 80)) {
                            Log.w(TAG, "Trying an experimental legacy Bedrock version outside the runtime's tested baseline: "
                                    + version.versionCode + ". Native loader/mod compatibility is not guaranteed.");
                            activity.runOnUiThread(() -> Toast.makeText(
                                    activity,
                                    "Legacy Minecraft version: experimental launch; mods may be incompatible.",
                                    Toast.LENGTH_LONG
                            ).show());
                        }'''
    if content.count(old) != 1:
        raise SystemExit("Legacy compatibility patch: expected upstream 1.21.80 hard-stop block")
    launcher.write_text(content.replace(old, new, 1), encoding="utf-8")


def patch_external_apk_import(runtime: Path) -> None:
    """Accept an APK/APKS URI from the Nexus companion and route it through the
    Bedrock client's own profile importer. The importer assigns a unique profile
    directory, so the same game build can be installed more than once.
    """
    manifest = runtime / "app/src/main/AndroidManifest.xml"
    content = manifest.read_text(encoding="utf-8")
    old_activity = '''        <activity
            android:name="org.levimc.launcher.ui.activities.MainActivity"
            android:exported="true"
            android:screenOrientation="sensorLandscape"
            android:theme="@style/MainActivityTheme"
            android:configChanges="fontScale|density|smallestScreenSize|screenSize|uiMode|screenLayout|orientation|navigation|keyboardHidden|keyboard|touchscreen|locale|mnc|mcc"
            tools:ignore="DiscouragedApi" />'''
    new_activity = '''        <activity
            android:name="org.levimc.launcher.ui.activities.MainActivity"
            android:exported="true"
            android:screenOrientation="sensorLandscape"
            android:theme="@style/MainActivityTheme"
            android:configChanges="fontScale|density|smallestScreenSize|screenSize|uiMode|screenLayout|orientation|navigation|keyboardHidden|keyboard|touchscreen|locale|mnc|mcc"
            tools:ignore="DiscouragedApi">
            <intent-filter>
                <action android:name="com.nexuslauncher.client.IMPORT_MINECRAFT_APK" />
                <category android:name="android.intent.category.DEFAULT" />
                <data android:scheme="content" />
            </intent-filter>
        </activity>'''
    replace_once(manifest, old_activity, new_activity, "Nexus companion APK import intent")

    main_activity = runtime / "app/src/main/java/org/levimc/launcher/ui/activities/MainActivity.java"
    source = main_activity.read_text(encoding="utf-8")
    old_ready = '''    private void onVersionManagerReady() {
        if (versionManager == null || binding == null) return;
        fileHandler = new FileHandler(this, viewModel, versionManager);
        binding.launchButton.setEnabled(true);
        if (!handleInstanceShortcutLaunch()) {
            setTextMinecraftVersion();
            updateViewModelVersion();
            repairNeededVersions();
            handleVersionDependentIntent();
        }
        refreshContentCounts();
    }'''
    new_ready = '''    private void onVersionManagerReady() {
        if (versionManager == null || binding == null) return;
        fileHandler = new FileHandler(this, viewModel, versionManager);
        binding.launchButton.setEnabled(true);
        if (!handleInstanceShortcutLaunch()) {
            setTextMinecraftVersion();
            updateViewModelVersion();
            repairNeededVersions();
            handleVersionDependentIntent();
        }
        refreshContentCounts();
        handleNexusImportIntent();
    }

    private void handleNexusImportIntent() {
        Intent incoming = getIntent();
        if (incoming == null || !"com.nexuslauncher.client.IMPORT_MINECRAFT_APK".equals(incoming.getAction())) {
            return;
        }
        if (incoming.getData() == null) {
            Toast.makeText(this, "The Nexus import request did not include an APK file.", Toast.LENGTH_LONG).show();
        } else if (apkImportManager != null) {
            // ApkImportManager validates the APK/APKS and asks for a unique instance ID.
            // Its installer stores each instance under a separate private version directory.
            apkImportManager.handleApkImportResult(incoming);
        }
        incoming.setAction(null);
        incoming.setData(null);
        setIntent(incoming);
    }'''
    replace_once(main_activity, old_ready, new_ready, "Nexus APK import dispatch")
    old_new_intent = '''        setIntent(intent);
        handleVersionDependentIntent();'''
    new_new_intent = '''        setIntent(intent);
        handleNexusImportIntent();
        handleVersionDependentIntent();'''
    replace_once(main_activity, old_new_intent, new_new_intent, "Nexus APK import onNewIntent")
    main_activity.write_text(source, encoding="utf-8")


def prepare_branding(runtime: Path, nexus_repo: Path) -> None:
    gradle = runtime / "app/build.gradle"
    replace_once(
        gradle,
        'applicationId "org.levimc.launcher"',
        'applicationId "com.nexuslauncher.client"',
        "runtime package ID",
    )

    # Set the app label in every shipped locale, not just the default locale.
    for strings in (runtime / "app/src/main/res").glob("values*/strings.xml"):
        text = strings.read_text(encoding="utf-8")
        text = re.sub(
            r'(<string\s+name="app_name">).*?(</string>)',
            r"\1Nexus Bedrock Client\2",
            text,
            count=1,
        )
        strings.write_text(text, encoding="utf-8")

    main_activity = runtime / "app/src/main/java/org/levimc/launcher/ui/activities/MainActivity.java"
    old_updater = '''        if (!isInstanceShortcutIntent()) {
            new GithubReleaseUpdater(this, "LiteLDev", "LeviLaunchroid", permissionResultLauncher).checkUpdateOnLaunch();
        }'''
    new_updater = '''        // Nexus builds are updated through the Nexus release channel.
        // Do not direct users to the upstream app's installer/update feed.'''
    replace_once(main_activity, old_updater, new_updater, "disable upstream self-updater")

    patch_external_apk_import(runtime)

    resource_root = runtime / "app/src/main/res"
    nexus_resource_root = nexus_repo / "app/src/main/res"
    for density in ("mipmap-mdpi", "mipmap-hdpi", "mipmap-xhdpi", "mipmap-xxhdpi", "mipmap-xxxhdpi"):
        source = nexus_resource_root / density / "ic_launcher.png"
        target_dir = resource_root / density
        if not source.is_file():
            raise SystemExit(f"Missing Nexus launcher icon: {source}")
        target_dir.mkdir(parents=True, exist_ok=True)
        shutil.copy2(source, target_dir / "ic_launcher.png")

    adaptive = nexus_resource_root / "mipmap-anydpi-v26/ic_launcher.xml"
    foreground = nexus_resource_root / "drawable-nodpi/nexus_launcher_foreground.png"
    colors = nexus_resource_root / "values/nexus_launcher_icon_colors.xml"
    for source, destination in (
        (adaptive, resource_root / "mipmap-anydpi-v26/ic_launcher.xml"),
        (foreground, resource_root / "drawable-nodpi/nexus_launcher_foreground.png"),
        (colors, resource_root / "values/nexus_launcher_icon_colors.xml"),
    ):
        if not source.is_file():
            raise SystemExit(f"Missing Nexus adaptive icon asset: {source}")
        destination.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(source, destination)


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("runtime", type=Path, help="Pinned LeviLaunchroid checkout directory")
    parser.add_argument("--nexus-repo", type=Path, default=Path("."),
                        help="NexusLauncher checkout containing branding assets")
    args = parser.parse_args()

    runtime = args.runtime.resolve()
    nexus_repo = args.nexus_repo.resolve()
    if not (runtime / "app/build.gradle").is_file():
        raise SystemExit(f"Runtime checkout does not look like LeviLaunchroid: {runtime}")

    prepare_branding(runtime, nexus_repo)
    patch_signing_validation(runtime)
    allow_experimental_legacy_versions(runtime)

    for relative in (
        "app/src/main/java/org/levimc/launcher/ui/activities/MainActivity.java",
        "app/src/main/java/org/levimc/launcher/core/minecraft/MinecraftLauncher.java",
        "app/src/main/java/org/levimc/launcher/util/ApkUtils.java",
        "app/src/main/java/org/levimc/launcher/util/ApkInstaller.java",
    ):
        add_modification_notice(runtime / relative)

    (runtime / "local.properties").write_text("curseforge.api_key=\n", encoding="utf-8")
    print("Prepared Nexus Bedrock Client runtime source.")
    print("Imported APKs are checked against the installed Minecraft signing-certificate lineage.")
    print("Legacy releases below 1.21.80 are allowed only as experimental launches.")


if __name__ == "__main__":
    main()
