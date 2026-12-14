package com.korur.oba.connect.alertmanager.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Token parsing, payload keys and input limits of the Alertmanager webhook. Its chain's path and
 * authority are in {@link com.korur.oba.dojo.security.constant.SecurityConstant}, with every other
 * chain's.
 */
public final class AlertmanagerConstant {

    private AlertmanagerConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String BEARER_PREFIX = "Bearer ";

    // Refuses startup: a token without its organization would file alerts in no known organization.
    public static final String TOKEN_WITHOUT_ORGANIZATION =
            "oba.integrations.alertmanager.token or external-token is set, "
                    + "but oba.integrations.alertmanager.organization-id is not";

    // Refuses startup: one value for both tokens could not be revoked for one sender alone.
    public static final String EXTERNAL_TOKEN_EQUALS_TOKEN =
            "oba.integrations.alertmanager.external-token must differ from oba.integrations.alertmanager.token";

    // Refuses startup: an external token must name the one system its alerts are filed under.
    public static final String EXTERNAL_TOKEN_WITHOUT_SYSTEM =
            "oba.integrations.alertmanager.external-token is set, "
                    + "but oba.integrations.alertmanager.external-system is not";

    public static final String STATUS_FIRING = "firing";

    public static final String LABEL_ALERTNAME = "alertname";

    // The label the alert map routes by; set from configuration for an external sender.
    public static final String LABEL_SYSTEM = "system";

    public static final String ANNOTATION_SUMMARY = "summary";
    public static final String ANNOTATION_DESCRIPTION = "description";
    public static final String ANNOTATION_RUNBOOK = "runbook";

    // Bounds the work one notification can cause: the receiver sends at most this
    // many alerts (max_alerts).
    public static final int MAX_ALERTS = 50;

    // The fingerprint becomes the ticket's incident key, a 64-character column.
    public static final int FINGERPRINT_MAX_LENGTH = 64;
}
