package com.korur.oba.apps.kazan.alertroute.constant.service;

/**
 * Log messages of the incidents oba reports itself: routing and the missing system actor.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ObaIncidentServiceLogConstant {

    private ObaIncidentServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String SYSTEM_ACTOR_MISSING = "Oba incident {} not reported: no {} system actor exists";
    public static final String SYSTEM_NOT_ROUTED = "Oba incident {} of system {} has no alert route, sent to the default board";
    public static final String BOARD_NOT_CONFIGURED = "Oba incident {} not reported: no alert route and no default board match system {}";
    public static final String INCIDENT_REPORTED = "Oba incident {} of system {} on board {}: {}";
}
