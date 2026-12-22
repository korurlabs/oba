package com.korur.oba.connect.apple.mdm.constant.helper;

/**
 * Purpose:
 * Log messages of the configuration profile signer. They name the connection and sizes only, never the
 * signer key or the profile content.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public final class ConfigurationProfileSignerLogConstant {

    private ConfigurationProfileSignerLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String SIGNING_PROFILE = "Signing a configuration profile with Apple connection {}";
    public static final String PROFILE_SIGNED = "Signed a configuration profile with Apple connection {}: {} signed bytes";
    public static final String PROFILE_SIGNING_FAILED =
            "Signing a configuration profile with Apple connection {} failed";
}
