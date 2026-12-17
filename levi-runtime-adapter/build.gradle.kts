plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "org.levimc.launcher"
    compileSdk = 36
    ndkVersion = "28.2.13676358"

    defaultConfig {
        minSdk = 28
        consumerProguardFiles("consumer-rules.pro")
        ndk { abiFilters += "arm64-v8a" }
        buildConfigField("String", "CURSEFORGE_API_KEY", "\"\"")
        buildConfigField("long", "DISCORD_APPLICATION_ID", "0L")
        buildConfigField("String", "DISCORD_LARGE_IMAGE", "\"\"")
        buildConfigField("boolean", "SKIP_PLAY_STORE_CHECK", "false")
        buildConfigField("boolean", "IS_BETA", "false")
        buildConfigField("String", "VERSION_NAME", "\"0.3.0\"")
        buildConfigField("int", "VERSION_CODE", "3")
    }

    buildFeatures {
        buildConfig = true
        viewBinding = true
        prefab = true
    }

    sourceSets {
        getByName("main") {
            java.srcDir(rootProject.file("levi-runtime/app/src/main/java"))
            res.srcDir(rootProject.file("levi-runtime/app/src/main/res"))
            assets.srcDir(rootProject.file("levi-runtime/resources"))
            jniLibs.srcDir(rootProject.file("levi-runtime/app/src/main/jniLibs"))
        }
    }

    externalNativeBuild {
        cmake {
            path = rootProject.file("levi-runtime/app/src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
            excludes += setOf("**/libMediaDecoders_Android.so", "**/libmaesdk.so")
            keepDebugSymbols += setOf("**/libpreloader.so", "**/libgxcore.so", "**/libinbuiltmods.so")
        }
        resources {
            excludes += setOf("META-INF/DEPENDENCIES", "META-INF/AL2.0", "META-INF/LGPL2.1", "META-INF/*.kotlin_module", "DebugProbesKt.bin")
            pickFirsts += setOf("META-INF/INDEX.LIST", "META-INF/io.netty.versions.properties")
        }
    }
}

dependencies {
    implementation(project(":minecraft"))
    implementation(project(":pojav_controls"))
    implementation("org.commonmark:commonmark:0.24.0")
    implementation("org.commonmark:commonmark-ext-gfm-tables:0.24.0")
    implementation("org.commonmark:commonmark-ext-gfm-strikethrough:0.24.0")
    implementation("org.commonmark:commonmark-ext-autolink:0.24.0")
    implementation("com.github.RaphiMC:MinecraftAuth:main-SNAPSHOT")
    implementation("net.lenni0451.commons:httpclient:1.9.2")
    implementation("net.lenni0451.commons:gson:1.9.2")
    implementation(platform("com.google.firebase:firebase-bom:34.14.0"))
    implementation("com.google.firebase:firebase-analytics")
    implementation("com.google.firebase:firebase-crashlytics")
    implementation("com.google.firebase:firebase-crashlytics-ndk")
    implementation("com.google.firebase:firebase-messaging")
    implementation("androidx.core:core-splashscreen:1.2.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("org.conscrypt:conscrypt-android:2.5.3")
    implementation("androidx.constraintlayout:constraintlayout:2.2.1")
    implementation("com.google.android.material:material:1.13.0")
    implementation("com.google.code.gson:gson:2.13.2")
    implementation("androidx.preference:preference-ktx:1.2.1")
    implementation("androidx.games:games-activity:4.4.2")
    implementation("com.squareup.okhttp3:okhttp:5.3.2")
    implementation("androidx.dynamicanimation:dynamicanimation:1.1.0")
    implementation("androidx.browser:browser:1.9.0")
    implementation("com.github.RadiantByte:xCrash:3.1.2")
    implementation("com.google.android.gms:play-services-games-v2:21.0.0")
    implementation("com.github.bumptech.glide:glide:5.0.5")
    implementation("com.madgag.spongycastle:core:1.58.0.0")
    implementation("com.madgag.spongycastle:pkix:1.54.0.0")
    implementation("com.madgag.spongycastle:prov:1.58.0.0")
    implementation("org.apache.httpcomponents:httpclient:4.5.14")
    implementation("org.simpleframework:simple-xml:2.7.1")
    implementation("com.android.billingclient:billing:8.3.0")
}

val patchLeviProfileStorage = tasks.register("patchLeviProfileStorage") {
    doLast {
        val gameVersion = rootProject.file("levi-runtime/app/src/main/java/org/levimc/launcher/core/versions/GameVersion.java")
        val launcher = rootProject.file("levi-runtime/app/src/main/java/org/levimc/launcher/core/minecraft/MinecraftLauncher.java")
        val packageManager = rootProject.file("levi-runtime/app/src/main/java/org/levimc/launcher/core/minecraft/GamePackageManager.kt")
        val loadingActivity = rootProject.file("levi-runtime/app/src/main/java/org/levimc/launcher/core/minecraft/MinecraftLoadingActivity.kt")
        val restartActivity = rootProject.file("levi-runtime/app/src/main/java/org/levimc/launcher/core/minecraft/MinecraftProcessRestarter.kt")
        val gameOld = """        if (isInstalled) return LauncherStorage.INSTALLED_MINECRAFT_PROFILE_ID;
        return LauncherStorage.sanitizeProfileId(directoryName);"""
        val gameNew = """        if (directoryName != null && directoryName.startsWith("nexus_")) {
            String profile = directoryName.substring("nexus_".length());
            int separator = profile.lastIndexOf('_');
            if (separator > 0) return LauncherStorage.sanitizeProfileId(profile.substring(0, separator));
        }
        return LauncherStorage.sanitizeProfileId(directoryName);"""
        val launcherOld = """        if (version.isInstalled) return LauncherStorage.INSTALLED_MINECRAFT_PROFILE_ID;
        return LauncherStorage.sanitizeProfileId(version.directoryName);"""
        val launcherNew = """        String directoryName = version.directoryName;
        if (directoryName != null && directoryName.startsWith("nexus_")) {
            String profile = directoryName.substring("nexus_".length());
            int separator = profile.lastIndexOf('_');
            if (separator > 0) return LauncherStorage.sanitizeProfileId(profile.substring(0, separator));
        }
        return LauncherStorage.sanitizeProfileId(directoryName);"""
        val fakeLibOld = "File dstLibDir = getRuntimeLibAbiDir(context, getStorageProfileId(version), getRuntimeAbi());"
        val fakeLibNew = "File dstLibDir = getRuntimeLibAbiDir(context, version.directoryName, getRuntimeAbi());"
        val managerOld = "MinecraftLauncher.getStorageProfileId(version)"
        val managerNew = "if (version.isInstalled) MinecraftLauncher.getStorageProfileId(version) else version.directoryName"
        var gvText = gameVersion.readText()
        var launcherText = launcher.readText()
        var packageManagerText = packageManager.readText()
        var loadingActivityText = loadingActivity.readText()
        var restartActivityText = restartActivity.readText()
        val loadingAccentOld = """        val configuredAccent = PersonalizationManager(this).getAccentColor()
        val accent = if (configuredAccent != 0) configuredAccent else ContextCompat.getColor(this, R.color.primary)"""
        val loadingAccentNew = """        val accent = ContextCompat.getColor(this, R.color.primary)"""
        val restartAccentOld = "        val accent = PersonalizationManager(this).getAccentColor()"
        val restartAccentNew = "        val accent = ContextCompat.getColor(this, R.color.primary)"
        if (loadingActivityText.contains(loadingAccentOld)) loadingActivityText = loadingActivityText.replace(loadingAccentOld, loadingAccentNew)
        if (restartActivityText.contains(restartAccentOld)) restartActivityText = restartActivityText.replace(restartAccentOld, restartAccentNew)
        if (gvText.contains(gameOld)) gvText = gvText.replace(gameOld, gameNew)
        if (launcherText.contains(launcherOld)) launcherText = launcherText.replace(launcherOld, launcherNew)
        if (launcherText.contains(fakeLibOld)) launcherText = launcherText.replace(fakeLibOld, fakeLibNew)
        if (packageManagerText.contains(managerOld)) packageManagerText = packageManagerText.replace(managerOld, managerNew)
        check(gvText.contains(gameNew)) { "Levi GameVersion profile-isolation patch did not apply" }
        check(launcherText.contains(launcherNew)) { "Levi MinecraftLauncher profile-isolation patch did not apply" }
        check(launcherText.contains(fakeLibNew)) { "Levi imported native library path patch did not apply" }
        check(packageManagerText.contains(managerNew)) { "Levi GamePackageManager native library path patch did not apply" }
        check(loadingActivityText.contains(loadingAccentNew)) { "Nexus loading screen accent patch did not apply" }
        check(restartActivityText.contains(restartAccentNew)) { "Nexus launcher return screen accent patch did not apply" }
        gameVersion.writeText(gvText)
        launcher.writeText(launcherText)
        packageManager.writeText(packageManagerText)
        loadingActivity.writeText(loadingActivityText)
        restartActivity.writeText(restartActivityText)
    }
}
tasks.named("preBuild").configure { dependsOn(patchLeviProfileStorage) }
