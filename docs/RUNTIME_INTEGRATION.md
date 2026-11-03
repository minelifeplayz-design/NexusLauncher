# Runtime patching model

The runtime is not a thin Gradle dependency. Nexus's build checks out the
Apache-2.0 LeviLaunchroid Android project at a fixed Git revision, checks out
its native submodules, applies a small fail-closed patch script, and builds its
actual Android game activity/native loader into a dedicated Nexus Bedrock Client APK.

The patch script deliberately checks every expected source snippet. When upstream
changes, CI fails rather than silently producing an unpatched or partially patched
runtime. Update the pinned revision only after reviewing upstream changes and
revalidating the patches on a physical ARM64 Android device.
