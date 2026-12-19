package com.korur.oba.connect.livekit.constant.config;

/**
 * Log messages of the LiveKit integration's configuration.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class LiveKitConfigLogConstant {

    private LiveKitConfigLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String INTEGRATION_ENABLED = "LiveKit integration enabled: voice channels can be joined";
    public static final String INTEGRATION_DISABLED =
            "LiveKit integration disabled: one of the oba.integrations.livekit URLs or the API key is blank or the "
                    + "API secret is shorter than {} bytes, so no voice channel can be joined";
}
