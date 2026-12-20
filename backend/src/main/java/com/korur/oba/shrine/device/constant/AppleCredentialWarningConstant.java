package com.korur.oba.shrine.device.constant;

// 3. Java SDK
import java.util.List;

/**
 * Thresholds and email variables of the warnings that an Apple credential ends.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AppleCredentialWarningConstant {

    private AppleCredentialWarningConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    /**
     * Days before the end a warning is emailed, smallest first; 0 means the credential has ended. The
     * first warning comes with the daily check's alert lead of 30 days, the second a week ahead for an
     * admin who let the first pass, the last once Macs are already affected.
     */
    public static final List<Integer> THRESHOLD_DAYS = List.of(0, 7, 30);

    // ── Email ───────────────────────────────────────────────────────────────
    public static final String EMAIL_VARIABLE_CREDENTIAL_NAME = "credentialName";
    public static final String EMAIL_VARIABLE_END_DATE = "endDate";
    public static final String EMAIL_VARIABLE_CONSEQUENCE = "consequence";
    public static final String EMAIL_VARIABLE_ACTION = "action";
    public static final String EMAIL_VARIABLE_STATE = "state";
    // The state line of the email: the credential still works or Macs are already affected.
    public static final String EMAIL_STATE_ENDING = "ends on";
    public static final String EMAIL_STATE_ENDED = "ended on";
    // The email names the day in UTC, as the stored end is in UTC and recipients may sit in any zone.
    public static final String EMAIL_DATE_ZONE_SUFFIX = " (UTC)";
}
