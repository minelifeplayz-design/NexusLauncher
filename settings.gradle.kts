pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
        maven("https://repo.opencollab.dev/maven-snapshots")
        maven("https://repo.opencollab.dev/maven-releases")
    }
}
rootProject.name = "NexusLauncher"
include(":app", ":minecraft", ":pojav_controls", ":levi_runtime")
project(":levi_runtime").projectDir = file("levi-runtime-adapter")
project(":minecraft").projectDir = file("levi-runtime/minecraft")
project(":pojav_controls").projectDir = file("levi-runtime/pojav_controls")
