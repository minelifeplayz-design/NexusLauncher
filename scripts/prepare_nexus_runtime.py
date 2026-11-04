#!/usr/bin/env python3
"""Prepare the pinned Apache-2.0 LeviLaunchroid runtime for the single Nexus Launcher APK.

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
                <action android:name="com.nexuslauncher.IMPORT_MINECRAFT_APK" />
                <action android:name="com.nexuslauncher.IMPORT_BDMOD" />
                <category android:name="android.intent.category.DEFAULT" />
                <data android:scheme="content" />
            </intent-filter>
            <intent-filter>
                <action android:name="com.nexuslauncher.APPLY_OPTIMIZATION_PROFILE" />
                <category android:name="android.intent.category.DEFAULT" />
            </intent-filter>
        </activity>'''
    replace_once(manifest, old_activity, new_activity, "Nexus internal APK import intent")

    main_activity = runtime / "app/src/main/java/org/levimc/launcher/ui/activities/MainActivity.java"
    source = main_activity.read_text(encoding="utf-8")
    replace_once(
        main_activity,
        "    private boolean postEulaFlowRunning;",
        "    private boolean postEulaFlowRunning;\n    private boolean nexusExternalImportPending;",
        "Nexus external import return state",
    )
    source = main_activity.read_text(encoding="utf-8")
    initialize_anchor = "        apkImportManager = new ApkImportManager(this, viewModel);"
    initialize_replacement = """        apkImportManager = new ApkImportManager(this, viewModel);
        apkImportManager.setOnImportCompleteListener(() -> {
            if (nexusExternalImportPending) {
                nexusExternalImportPending = false;
                finish();
            }
        });
        apkImportManager.setOnImportExitListener(() -> {
            if (nexusExternalImportPending) {
                nexusExternalImportPending = false;
                finish();
            }
        });"""
    replace_once(main_activity, initialize_anchor, initialize_replacement, "Nexus profile import return listeners")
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
        handleNexusImportIntent();
        if (!handleInstanceShortcutLaunch()) {
            setTextMinecraftVersion();
            updateViewModelVersion();
            repairNeededVersions();
            handleVersionDependentIntent();
        }
        refreshContentCounts();
        org.levimc.launcher.core.mods.NexusBdModBehaviorPackInstaller.activateInstalledPacks(
                getApplicationContext(), versionManager.getSelectedVersion());
    }

    private void handleNexusImportIntent() {
        Intent incoming = getIntent();
        if (incoming == null) return;
        String action = incoming.getAction();
        if ("com.nexuslauncher.IMPORT_MINECRAFT_APK".equals(action)) {
            nexusExternalImportPending = true;
            if (incoming.getData() == null) {
                Toast.makeText(this, "The Nexus import request did not include an APK file.", Toast.LENGTH_LONG).show();
                nexusExternalImportPending = false;
                finish();
            } else if (apkImportManager != null) {
                // Import into an isolated profile, then return to the Nexus UI.
                // The runtime's APK/split extraction and signer checks remain in use.
                apkImportManager.handleApkImportResult(incoming);
            }
        } else if ("com.nexuslauncher.IMPORT_BDMOD".equals(action)) {
            handleNexusBdModImport(incoming.getData());
        } else if ("com.nexuslauncher.APPLY_OPTIMIZATION_PROFILE".equals(action)) {
            handleNexusOptimizationProfile(incoming);
        } else {
            return;
        }
        incoming.setAction(null);
        incoming.setData(null);
        setIntent(incoming);
    }

    private void handleNexusOptimizationProfile(Intent incoming) {
        String requestedVersion = incoming.getStringExtra("minecraftVersion");
        java.util.List<org.levimc.launcher.core.versions.GameVersion> candidates = new java.util.ArrayList<>();
        if (versionManager != null) {
            candidates.addAll(versionManager.getInstalledVersions());
            candidates.addAll(versionManager.getCustomVersions());
        }
        org.levimc.launcher.core.versions.GameVersion selected = null;
        if (requestedVersion != null) {
            for (org.levimc.launcher.core.versions.GameVersion candidate : candidates) {
                if (requestedVersion.equals(candidate.versionCode)) {
                    selected = candidate;
                    break;
                }
            }
        }
        if (selected == null && versionManager != null) selected = versionManager.getSelectedVersion();
        if (selected == null) {
            Toast.makeText(this, "Import a Minecraft profile into Nexus runtime first.", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            android.content.SharedPreferences storagePrefs = getSharedPreferences("content_management", MODE_PRIVATE);
            org.levimc.launcher.settings.FeatureSettings.StorageType storageType;
            try {
                storageType = org.levimc.launcher.settings.FeatureSettings.StorageType.valueOf(
                        storagePrefs.getString("storage_type", "INTERNAL"));
            } catch (IllegalArgumentException error) {
                storageType = org.levimc.launcher.settings.FeatureSettings.StorageType.INTERNAL;
            }
            storageType = org.levimc.launcher.util.LauncherStorage.normalizeContentStorageType(
                    storageType, selected.versionIsolation);
            java.io.File gameData = org.levimc.launcher.util.LauncherStorage.getContentGameDataDir(
                    this, selected.getStorageProfileId(), storageType);
            java.io.File optionsFile = new java.io.File(
                    new java.io.File(gameData, "minecraftpe"), "options.txt");
            org.levimc.launcher.core.content.OptionsEditor editor =
                    new org.levimc.launcher.core.content.OptionsEditor(optionsFile);
            editor.load();
            int viewDistance = Math.max(4, Math.min(16, incoming.getIntExtra("viewDistance", 8)));
            editor.setValue("gfx_viewdistance", Integer.toString(viewDistance));
            editor.setValue("gfx_fancygraphics", incoming.getBooleanExtra("fancyGraphics", true) ? "1" : "0");
            editor.setValue("gfx_smoothlighting", incoming.getBooleanExtra("smoothLighting", true) ? "1" : "0");
            editor.setValue("gfx_clouds", incoming.getBooleanExtra("clouds", true) ? "1" : "0");
            String particles = incoming.getStringExtra("particles");
            editor.setValue("gfx_particles", "Minimal".equals(particles) ? "0" : "1");
            editor.save();
            Toast.makeText(this, "Applied Nexus graphics settings to " + selected.displayName
                    + ". Restart Minecraft if it is already running.", Toast.LENGTH_LONG).show();
            finish();
        } catch (Exception error) {
            String message = error.getMessage() != null ? error.getMessage() : error.getClass().getSimpleName();
            Toast.makeText(this, "Could not apply graphics settings: " + message, Toast.LENGTH_LONG).show();
        }
    }

    private void handleNexusBdModImport(android.net.Uri uri) {
        if (uri == null) {
            Toast.makeText(this, "The Nexus mod import request did not include a BDMod file.", Toast.LENGTH_LONG).show();
            return;
        }
        org.levimc.launcher.core.versions.GameVersion selected =
                versionManager != null ? versionManager.getSelectedVersion() : null;
        if (selected == null || selected.modsDir == null) {
            Toast.makeText(this, "Select or import a Minecraft profile before installing a gameplay mod.", Toast.LENGTH_LONG).show();
            return;
        }
        new android.app.AlertDialog.Builder(this)
                .setTitle("Install Nexus BDMod?")
                .setMessage("This package may contain executable native code and/or a Bedrock behavior pack with scripts and data. Native code runs inside the Minecraft process. Review the source and install only mods you trust. Supported content packs are enabled for existing worlds in the selected profile.")
                .setNegativeButton("Cancel", (dialog, which) -> finish())
                .setPositiveButton("Install", (dialog, which) -> {
                    new Thread(() -> {
                        try {
                            String result = org.levimc.launcher.core.mods.NexusBdModImporter.install(
                                    getApplicationContext(), uri, selected);
                            runOnUiThread(() -> {
                                Toast.makeText(this, result, Toast.LENGTH_LONG).show();
                                finish();
                            });
                        } catch (Exception error) {
                            String message = error.getMessage() != null ? error.getMessage() : error.getClass().getSimpleName();
                            runOnUiThread(() -> {
                                Toast.makeText(this, "BDMod install failed: " + message, Toast.LENGTH_LONG).show();
                                finish();
                            });
                        }
                    }, "nexus-bdmod-install").start();
                })
                .show();
    }'''
    replace_once(main_activity, old_ready, new_ready, "Nexus APK import dispatch")
    apk_import_manager = runtime / "app/src/main/java/org/levimc/launcher/util/ApkImportManager.java"
    manager_source = apk_import_manager.read_text(encoding="utf-8")
    replace_once(
        apk_import_manager,
        "    private OnImportCompleteListener importCompleteListener;",
        """    private OnImportCompleteListener importCompleteListener;
    private OnImportExitListener importExitListener;

    public interface OnImportExitListener {
        void onImportExit();
    }""",
        "Nexus APK import exit listener field",
    )
    manager_source = apk_import_manager.read_text(encoding="utf-8")
    complete_setter = """    public void setOnImportCompleteListener(OnImportCompleteListener listener) {
        this.importCompleteListener = listener;
    }"""
    complete_setter_new = """    public void setOnImportCompleteListener(OnImportCompleteListener listener) {
        this.importCompleteListener = listener;
    }

    public void setOnImportExitListener(OnImportExitListener listener) {
        this.importExitListener = listener;
    }

    private void notifyImportExit() {
        if (importExitListener != null) importExitListener.onImportExit();
    }"""
    replace_once(apk_import_manager, complete_setter, complete_setter_new, "Nexus APK import exit listener setter")
    manager_source = apk_import_manager.read_text(encoding="utf-8")
    replace_once(
        apk_import_manager,
        "                    @Override\n                    public void onCancelled() {\n                    }",
        "                    @Override\n                    public void onCancelled() {\n                        notifyImportExit();\n                    }",
        "Nexus APK import cancel return",
    )
    manager_source = apk_import_manager.read_text(encoding="utf-8")
    replace_once(
        apk_import_manager,
        """                            @Override
                            public void onError(String errorMsg) {
                                activity.runOnUiThread(() -> {
                                    dismissProgress();
                                    Toast.makeText(activity, errorMsg, Toast.LENGTH_LONG).show();
                                });
                            }""",
        """                            @Override
                            public void onError(String errorMsg) {
                                activity.runOnUiThread(() -> {
                                    dismissProgress();
                                    Toast.makeText(activity, errorMsg, Toast.LENGTH_LONG).show();
                                    notifyImportExit();
                                });
                            }""",
        "Nexus APK import failure return",
    )
    manager_source = apk_import_manager.read_text(encoding="utf-8")
    manager_source = manager_source.replace(
        ".setPositiveButton(activity.getString(R.string.exit), v -> {})",
        ".setPositiveButton(activity.getString(R.string.exit), v -> notifyImportExit())",
    )
    apk_import_manager.write_text(manager_source, encoding="utf-8")

    old_new_intent = '''        setIntent(intent);
        handleVersionDependentIntent();'''
    new_new_intent = '''        setIntent(intent);
        handleNexusImportIntent();
        handleVersionDependentIntent();'''
    replace_once(main_activity, old_new_intent, new_new_intent, "Nexus APK/BDMod import onNewIntent")
    old_post_eula = """        if (isInstanceShortcutIntent()) {
            initializeLauncher();
            return;
        }
        postEulaFlowRunning = true;"""
    new_post_eula = """        Intent incoming = getIntent();
        String incomingAction = incoming != null ? incoming.getAction() : null;
        if (isInstanceShortcutIntent()
                || "com.nexuslauncher.IMPORT_MINECRAFT_APK".equals(incomingAction)
                || "com.nexuslauncher.IMPORT_BDMOD".equals(incomingAction)
                || "com.nexuslauncher.APPLY_OPTIMIZATION_PROFILE".equals(incomingAction)) {
            initializeLauncher();
            return;
        }
        postEulaFlowRunning = true;"""
    replace_once(main_activity, old_post_eula, new_post_eula, "Skip changelog during Nexus runtime handoffs")

    importer = runtime / "app/src/main/java/org/levimc/launcher/core/mods/NexusBdModImporter.kt"
    importer.parent.mkdir(parents=True, exist_ok=True)
    importer.write_text(r"""package org.levimc.launcher.core.mods

import android.content.Context
import android.net.Uri
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import org.levimc.launcher.core.versions.GameVersion
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.zip.ZipFile

/**
 * Imports the executable native part of one unified Nexus BDMod into the selected
 * LeviLaunchroid profile. It deliberately does not claim that JSON or JavaScript
 * declarations are live game features. A native module must target the pinned
 * LeviLamina Android loader ABI and the selected Minecraft version.
 */
object NexusBdModImporter {
    private const val MAX_ARCHIVE_BYTES = 128L * 1024L * 1024L
    private const val MAX_EXPANDED_BYTES = 256L * 1024L * 1024L
    private const val MAX_NATIVE_BYTES = 64L * 1024L * 1024L
    private const val MAX_ENTRIES = 4096

    @JvmStatic
    @Throws(IOException::class)
    fun install(context: Context, uri: Uri, version: GameVersion): String {
        val modsDirectory = version.modsDir
            ?: throw IllegalArgumentException("The selected Minecraft profile has no mod directory.")
        check(modsDirectory.isDirectory || modsDirectory.mkdirs()) {
            "Could not create the selected profile's mods directory."
        }
        val archive = File.createTempFile("nexus-bdmod-", ".bdmod", context.cacheDir)
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IOException("Android could not read the selected BDMod.")
            input.use { source ->
                archive.outputStream().buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= MAX_ARCHIVE_BYTES) { "BDMod exceeds the 128 MB archive limit." }
                        output.write(buffer, 0, count)
                    }
                }
            }
            require(archive.length() > 0L) { "The selected BDMod is empty." }
            return installArchive(context, archive, modsDirectory, version)
        } finally {
            archive.delete()
        }
    }

    private fun installArchive(
        context: Context,
        archive: File,
        modsDirectory: File,
        version: GameVersion
    ): String {
        ZipFile(archive).use { zip ->
            val entries = zip.entries().asSequence().toList()
            require(entries.size in 1..MAX_ENTRIES) { "BDMod has too many archive entries." }
            val names = linkedSetOf<String>()
            val nativePaths = linkedSetOf<String>()
            var expanded = 0L
            entries.forEach { entry ->
                val name = normalize(entry.name)
                if (name.isEmpty()) return@forEach
                require(names.add(name)) { "BDMod contains a duplicate path: " + name }
                if (!entry.isDirectory) {
                    require(entry.size >= 0L) { "BDMod contains an entry with an unknown expanded size." }
                    expanded += entry.size
                    require(expanded <= MAX_EXPANDED_BYTES) { "BDMod exceeds the expanded-size limit." }
                    val lower = name.lowercase()
                    if (lower.endsWith(".so")) {
                        require(entry.size in 1..MAX_NATIVE_BYTES) { "A native library must be 1..64 MB." }
                        require(name.startsWith("native/") && name.split('/').size >= 3) {
                            "Native libraries must be under native/<abi>/."
                        }
                        nativePaths += name
                    } else {
                        require(!lower.endsWith(".apk") && !lower.endsWith(".dex") &&
                            !lower.endsWith(".dll") && !lower.endsWith(".dylib") &&
                            !lower.endsWith(".exe")) {
                            "Unexpected executable file in BDMod: " + name
                        }
                    }
                }
            }

            val indexEntry = zip.getEntry("nexus.json")
                ?: throw IllegalArgumentException("BDMod is missing nexus.json.")
            require(indexEntry.size in 2..(256L * 1024L)) { "BDMod nexus.json is empty or too large." }
            val manifest = JSONObject(zip.getInputStream(indexEntry).bufferedReader(Charsets.UTF_8).use { it.readText() })
            require(manifest.optInt("formatVersion", -1) == 1) { "Unsupported BDMod format version." }
            val id = manifest.optString("id", "")
            require(id.matches(Regex("[a-z0-9][a-z0-9._-]{1,63}"))) { "Invalid BDMod ID." }
            val name = manifest.optString("name", "").trim()
            require(name.isNotEmpty() && name.length <= 100) { "Invalid BDMod name." }
            val packageVersion = manifest.optString("version", "").trim()
            require(packageVersion.matches(Regex("[0-9]+\\.[0-9]+\\.[0-9]+(?:[-+][A-Za-z0-9.-]+)?"))) {
                "BDMod version must use semantic versioning."
            }
            if (manifest.optJSONObject("native") == null && nativePaths.isEmpty()) {
                return NexusBdModBehaviorPackInstaller.install(context, archive, manifest, version)
            }
            val capabilities = manifest.optJSONArray("capabilities") ?: JSONArray()
            val hasNativePermission = (0 until capabilities.length()).any { capabilities.optString(it) == "native.code" }
            require(hasNativePermission) {
                "This package does not explicitly request the native.code capability."
            }

            val native = manifest.optJSONObject("native")
                ?: throw IllegalArgumentException("This BDMod has no compiled native module. Script/data-only mods cannot yet change live gameplay.")
            val abiEntries = native.optJSONObject("entries")
                ?: throw IllegalArgumentException("native.entries must map device ABIs to .so paths.")
            require(abiEntries.length() in 1..4) { "Declare between one and four native ABI entries." }
            val declaredPaths = linkedSetOf<String>()
            val declaredAbis = mutableListOf<String>()
            val keys = abiEntries.keys()
            while (keys.hasNext()) {
                val abi = keys.next()
                require(abi in setOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")) { "Unsupported ABI: " + abi }
                val path = normalize(abiEntries.getString(abi))
                require(path.startsWith("native/" + abi + "/") && path.endsWith(".so")) {
                    "Native entry for " + abi + " must point inside native/" + abi + "/."
                }
                require(path in nativePaths) { "Declared native module is missing: " + path }
                require(declaredPaths.add(path)) { "A native library cannot be reused for multiple ABIs." }
                declaredAbis += abi
            }
            require(declaredPaths == nativePaths) { "Every native .so must be declared exactly once in nexus.json." }
            val activeAbi = Build.SUPPORTED_ABIS.firstOrNull { it in declaredAbis }
                ?: throw IllegalArgumentException("This BDMod has no native build for this device. Available: " + declaredAbis.joinToString())
            val entryPath = normalize(abiEntries.getString(activeAbi))
            val libraryEntry = zip.getEntry(entryPath)
                ?: throw IllegalArgumentException("Native module file is missing.")
            require(!libraryEntry.isDirectory && libraryEntry.size in 1..MAX_NATIVE_BYTES) {
                "Native module is empty or exceeds the 64 MB limit."
            }

            val minecraftVersions = native.optJSONArray("minecraftVersions") ?: JSONArray()
            require(minecraftVersions.length() <= 64) { "Too many Minecraft compatibility patterns." }
            for (i in 0 until minecraftVersions.length()) {
                val pattern = minecraftVersions.getString(i)
                require(pattern.isNotBlank() && pattern.length <= 64 &&
                    pattern.matches(Regex("[0-9xX*._+-]+"))) {
                    "Invalid Minecraft compatibility pattern."
                }
            }

            val finalDirectory = File(modsDirectory, id).canonicalFile
            val modsRoot = modsDirectory.canonicalFile
            require(finalDirectory.path.startsWith(modsRoot.path + File.separator)) { "Unsafe mod installation path." }
            require(!finalDirectory.exists()) {
                "A mod with ID '" + id + "' is already installed in this profile. Remove it before installing an update."
            }
            val staging = File(modsDirectory, ".nexus-" + id + "-" + UUID.randomUUID()).canonicalFile
            check(staging.mkdirs()) { "Could not create native module staging directory." }
            try {
                val nativeFileName = File(entryPath).name
                require(nativeFileName.matches(Regex("[A-Za-z0-9_.-]{1,120}\\.so"))) {
                    "Invalid native module filename."
                }
                val nativeTarget = File(staging, nativeFileName)
                zip.getInputStream(libraryEntry).use { source ->
                    nativeTarget.outputStream().buffered().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var copied = 0L
                        while (true) {
                            val count = source.read(buffer)
                            if (count < 0) break
                            copied += count
                            require(copied <= MAX_NATIVE_BYTES) { "Native module exceeds 64 MB." }
                            output.write(buffer, 0, count)
                        }
                        require(copied > 0L) { "Native module is empty." }
                    }
                }
                // Retain ordinary mod-owned resources/config/data next to the native
                // module. They stay passive files unless the native module reads them.
                val copyPrefixes = listOf("assets/", "config/", "data/", "scripts/", "hooks/", "rendering/")
                entries.filter { !it.isDirectory }.forEach { entry ->
                    val packagePath = normalize(entry.name)
                    if (copyPrefixes.any { packagePath.startsWith(it) }) {
                        val target = File(staging, packagePath).canonicalFile
                        require(target.path.startsWith(staging.canonicalPath + File.separator)) {
                            "BDMod resource path escapes the staging folder."
                        }
                        target.parentFile?.let { parent ->
                            check(parent.isDirectory || parent.mkdirs()) {
                                "Could not create native module resource directory."
                            }
                        }
                        zip.getInputStream(entry).use { source ->
                            target.outputStream().buffered().use { output ->
                                val buffer = ByteArray(64 * 1024)
                                var copied = 0L
                                while (true) {
                                    val count = source.read(buffer)
                                    if (count < 0) break
                                    copied += count
                                    require(copied <= MAX_EXPANDED_BYTES) {
                                        "BDMod resource exceeds the expanded-size limit."
                                    }
                                    output.write(buffer, 0, count)
                                }
                            }
                        }
                    }
                }
                val runtimeManifest = JSONObject()
                    .put("type", "preload-native")
                    .put("name", name)
                    .put("version", packageVersion)
                    .put("author", manifest.optString("author", "Nexus BDMod"))
                    .put("description", manifest.optString("description", ""))
                    .put("entry", nativeTarget.name)
                    .put("minecraft_versions", minecraftVersions)
                File(staging, "manifest.json").writeText(runtimeManifest.toString(2), Charsets.UTF_8)
                check(staging.renameTo(finalDirectory)) { "Could not commit the native module install." }
            } catch (error: Throwable) {
                staging.deleteRecursively()
                throw error
            }

            val manager = ModManager.getInstance()
            manager.setCurrentVersion(version)
            val discovered = manager.reloadMods()
            require(discovered.any { it.id == id }) {
                finalDirectory.deleteRecursively()
                "The native module was written but the Bedrock mod manager did not recognize it."
            }
            val contentResult = if (NexusBdModBehaviorPackInstaller.hasSupportedContent(archive, manifest)) {
                runCatching {
                    NexusBdModBehaviorPackInstaller.install(context, archive, manifest, version)
                }.getOrElse { "Native module installed, but content pack installation failed: " + (it.message ?: "unknown error") }
            } else {
                "No script/data/assets content found; installed native module only."
            }
            return "Installed " + name + " (" + packageVersion + ") into profile '" +
                version.directoryName + "' for " + activeAbi + ". It will load on the next game launch if its Minecraft version requirement matches. " + contentResult
        }
    }

    private fun normalize(raw: String): String {
        require(raw.isNotBlank() && !raw.startsWith("/") && !raw.contains('\\')) { "Unsafe BDMod path." }
        val directory = raw.endsWith("/")
        val value = if (directory) raw.dropLast(1) else raw
        val parts = value.split('/')
        require(parts.none { it.isBlank() || it == "." || it == ".." }) {
            "BDMod path traversal or empty path segments are not allowed."
        }
        return parts.joinToString("/") + if (directory) "/" else ""
    }
}
""", encoding="utf-8")
    main_activity.write_text(source, encoding="utf-8")


def prepare_branding(runtime: Path, nexus_repo: Path) -> None:
    gradle = runtime / "app/build.gradle"
    replace_once(
        gradle,
        'applicationId "org.levimc.launcher"',
        'applicationId "com.nexuslauncher"',
        "runtime package ID",
    )

    # Set the app label in every shipped locale, not just the default locale.
    for strings in (runtime / "app/src/main/res").glob("values*/strings.xml"):
        text = strings.read_text(encoding="utf-8")
        text = re.sub(
            r'(<string\s+name="app_name">).*?(</string>)',
            r"\1Nexus Launcher\2",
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
    print("Prepared Bedrock runtime source for the single Nexus Launcher app.")
    print("Imported APKs are checked against the installed Minecraft signing-certificate lineage.")
    print("Legacy releases below 1.21.80 are allowed only as experimental launches.")


if __name__ == "__main__":
    main()
