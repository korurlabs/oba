package com.korur.oba.connect.eurooffice.constant;

// 3. Java SDK
import java.time.Duration;

/**
 * Settings of the Euro Office editor protocol: the property prefix, the token rules and the default file
 * size limit.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class EuroOfficeConstant {

    private EuroOfficeConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String PROPERTIES_PREFIX = "oba.integrations.euro-office";

    // HS256 needs a key of at least 256 bits; a shorter secret leaves the integration off.
    public static final int MIN_SECRET_BYTES = 32;

    // A signed editor config is used once, right after it is fetched, so it lives only minutes.
    public static final Duration TOKEN_LIFETIME = Duration.ofMinutes(5);

    // The editor server's and Oba's clocks may differ a little; an expiry is read with this tolerance.
    public static final Duration CLOCK_SKEW = Duration.ofMinutes(1);

    public static final long DEFAULT_MAX_FILE_BYTES = 100L * 1024 * 1024;
}
