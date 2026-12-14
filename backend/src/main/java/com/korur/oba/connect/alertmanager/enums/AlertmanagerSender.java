package com.korur.oba.connect.alertmanager.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.dojo.security.constant.SecurityLogConstant;

/**
 * Which configured token an Alertmanager webhook call matched. Each sender has a token of its own,
 * so either can be rotated or revoked without touching the other, and the authentication log names
 * the one that called.
 */
public enum AlertmanagerSender {

    // The Alertmanager in the API's own cluster, which calls the in-cluster Service.
    IN_CLUSTER(SecurityLogConstant.OUTCOME_AUTHENTICATED),

    // An Alertmanager in another cluster, which calls over the public route.
    EXTERNAL(SecurityLogConstant.OUTCOME_AUTHENTICATED_EXTERNAL);

    private final String logOutcome;

    AlertmanagerSender(String logOutcome) {
        this.logOutcome = logOutcome;
    }

    /**
     * Returns the outcome the authentication filter logs for a call of this sender.
     *
     * @return the log outcome
     */
    public String logOutcome() {
        return logOutcome;
    }
}
