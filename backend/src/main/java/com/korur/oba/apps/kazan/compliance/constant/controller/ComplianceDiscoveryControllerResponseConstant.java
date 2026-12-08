package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Purpose:
 * Holds the response messages that
 * {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceDiscoveryController} sends with a successful
 * discovery request.
 *
 * Bigger picture:
 * Keeps the discovery endpoints free of inline string literals, so the messages the client shows stay in one
 * place. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
public final class ComplianceDiscoveryControllerResponseConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    private ComplianceDiscoveryControllerResponseConstant() {
    }

    // Sent after a review of discovered assets is saved.
    public static final String RESPONSE_ASSETS_REVIEWED = "Discovered assets reviewed successfully";

    // Sent with the state of the sources.
    public static final String RESPONSE_SOURCES_RETRIEVED = "Discovery sources retrieved successfully";

    // Sent after a manual sync, with the state of the sources.
    public static final String RESPONSE_SYNCED = "Discovery synced successfully";
}
