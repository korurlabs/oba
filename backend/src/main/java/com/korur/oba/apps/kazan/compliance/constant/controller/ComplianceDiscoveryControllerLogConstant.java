package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Purpose:
 * Holds the log messages that
 * {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceDiscoveryController} writes when a discovery
 * request arrives and when it completes.
 *
 * Bigger picture:
 * Keeps the discovery endpoints free of inline string literals, and gives every endpoint a matching request and
 * completion line so a request can be traced from start to end. Final with a private constructor, since it only
 * holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
public final class ComplianceDiscoveryControllerLogConstant {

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
    private ComplianceDiscoveryControllerLogConstant() {
    }

    // Logged when a review of discovered assets arrives.
    public static final String REVIEW_REQUEST = "Received request to review discovered assets";

    // Logged when a review of discovered assets completes.
    public static final String REVIEW_COMPLETED = "Review discovered assets request completed";

    // Logged when a request for the state of the sources arrives.
    public static final String SOURCES_REQUEST = "Received request to list discovery sources";

    // Logged when a request for the state of the sources completes.
    public static final String SOURCES_COMPLETED = "List discovery sources request completed";

    // Logged when a manual sync request arrives.
    public static final String SYNC_REQUEST = "Received request to sync discovery now";

    // Logged when a manual sync request completes.
    public static final String SYNC_COMPLETED = "Sync discovery now request completed";
}
