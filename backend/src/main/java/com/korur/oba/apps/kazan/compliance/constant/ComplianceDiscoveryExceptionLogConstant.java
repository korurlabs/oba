package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Purpose:
 * Holds the log messages the discovery validator writes before it refuses a request on the discovery sources.
 *
 * Bigger picture:
 * Each refusal is logged with the organization it concerns, so a 409 on a manual sync can be traced to the request.
 * Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-07
 * @updated 2026-12-07
 */
public final class ComplianceDiscoveryExceptionLogConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    private ComplianceDiscoveryExceptionLogConstant() {
    }

    // Logged when a sync now is refused because every source set up for the organization was already running.
    public static final String SYNC_NOW_ALL_RUNNING =
            "Compliance discovery sync now refused: every source is already running for organization {}";

    // Logged when a sync now is refused because every source set up for the organization ran too recently.
    public static final String SYNC_NOW_COOLING_DOWN =
            "Compliance discovery sync now refused: every source ran too recently for organization {}, retry in {} s";
}
