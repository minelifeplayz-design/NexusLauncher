# Runtime patching model

The runtime is not a thin Gradle dependency. Nexus's development pipeline checks out the
Apache-2.0 LeviLaunchroid Android project at a fixed Git revision, checks out
its native submodules, and applies a small fail-closed patch script. The current
pipeline still builds a separate client APK, but that is transitional scaffolding.
The product target is to merge the Nexus launcher UI, version/profile manager,
BedLoader workspace, and LeviLaunchroid game activity/native loader into **one
Android application ID and one installable APK**. The final launcher must start
the selected internal game profile inside that app, not start a second package.

The patch script deliberately checks every expected source snippet. When upstream
changes, CI fails rather than silently producing an unpatched or partially patched
runtime. Update the pinned revision only after reviewing upstream changes and
revalidating the patches on a physical ARM64 Android device.
