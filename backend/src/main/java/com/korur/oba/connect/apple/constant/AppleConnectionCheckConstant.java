package com.korur.oba.connect.apple.constant;

// 3. Java SDK
import java.time.Duration;

/**
 * Schedule and alert lead of the daily check of the Apple connections.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleConnectionCheckConstant {

    private AppleConnectionCheckConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // Before the European working day, so a ticket opened by the run is seen the same day.
    public static final String CHECK_CRON_PROPERTY = "${scheduling.apple-connection-check.cron:0 45 4 * * *}";

    /**
     * How long before its end a credential is alerted on. The push certificate lasts one year and a
     * renewal needs the organization's Apple Account, so a month leaves time to find the person who has it.
     */
    public static final Duration ALERT_LEAD = Duration.ofDays(30);
}
