# Runtime patching model

The runtime is not a thin Gradle dependency. The manual workflow checks out the
Apache-2.0 LeviLaunchroid Android project at a fixed Git revision, checks out
its native submodules, and applies fail-closed safety patches. It then runs
`scripts/merge_nexus_launcher.py` to copy the Nexus Compose UI, BedLoader
workspace, Kotlin support classes and icon resources into that runtime project.

The merge changes the installed application ID to `com.nexuslauncher`,
registers `com.nexuslauncher.MainActivity` as the APK launcher activity, and
keeps the LeviLaunchroid runtime activity and native loader in the same APK.
The Nexus UI routes imports and runtime launches to that in-app activity; it
must not require a `com.nexuslauncher.client` companion installation.

The workflow is manual-only and stages one `Nexus-Launcher-debug.apk`.
**This build path has not yet been compiled or tested on a physical device.**
Do not claim the merge is functional until the manual workflow passes and a
supported ARM64 device can import, launch, and switch isolated profiles.

The patch script deliberately checks expected upstream snippets. When upstream
changes, CI should fail rather than silently producing an unpatched runtime.
Update the pinned revision only after reviewing upstream changes, preserving
all licence notices, and revalidating on a physical ARM64 Android device.
