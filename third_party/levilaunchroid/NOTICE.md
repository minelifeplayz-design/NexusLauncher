# Third-party notices

## LeviLaunchroid / LeviLauncher Android runtime

Nexus Bedrock Client's game runtime is built from the Apache-2.0-licensed
[LiteLDev/LeviLaunchroid](https://github.com/LiteLDev/LeviLaunchroid).

Pinned upstream source revision:
`cc5c7bc6eac48f1e82adf705b8b5f63ba0883247` (2026-11-03 snapshot).

Copyright and attribution remain with LeviMC and the original contributors.
The upstream source is licensed under the Apache License, Version 2.0; a copy
is included beside this notice.

Nexus's CI build applies local modifications to the temporary upstream checkout:
- Rebrands the application label and launcher icon as Nexus Bedrock Client.
- Uses the Nexus application ID `com.nexuslauncher.client`.
- Disables the upstream LeviLauncher update feed.
- Verifies imported base and split APK signing certificates against the
  certificate lineage of the Play Store Minecraft installation already on device.
- Removes the upstream hard rejection of pre-1.21.80 versions, but flags these
  launches as experimental because the native runtime/mod compatibility has
  not been validated for every legacy release.

The upstream source itself is not copied into this repository; the build workflow
checks out the pinned revision and applies `scripts/prepare_nexus_runtime.py`.
