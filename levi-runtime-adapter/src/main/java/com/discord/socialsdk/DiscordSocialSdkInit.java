package com.discord.socialsdk;

import android.app.Activity;

/**
 * Optional Discord Social SDK bridge. Nexus does not bundle Discord's proprietary SDK;
 * the runtime checks for the Discord service and treats this no-op bridge as unavailable.
 */
public final class DiscordSocialSdkInit {
    private DiscordSocialSdkInit() {}

    public static void setEngineActivity(Activity activity) {
        // Rich presence is disabled unless the proprietary SDK is supplied by the build owner.
    }
}
