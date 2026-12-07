package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Log messages of compliance asset discovery: the sync, its writes and the review of finds.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class ComplianceDiscoveryServiceLogConstant {

    private ComplianceDiscoveryServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String SYNC_SKIPPED_UNAVAILABLE =
            "Compliance discovery skipped: source={} is not set up for organization {}";
    public static final String SYNC_SKIPPED_RUNNING =
            "Compliance discovery skipped: a sync of source={} is already running for organization {}";
    public static final String SYNC_STARTED = "Compliance discovery started: source={}, organizationId={}";
    public static final String SYNC_FAILED = "Compliance discovery failed: source={}, organizationId={}, error={}";
    public static final String SYNC_STORE_FAILED =
            "Compliance discovery could not store its finds: source={}, organizationId={}; the source is released";
    public static final String SYNC_SUCCEEDED =
            "Compliance discovery succeeded: source={}, organizationId={}, finds={}";
    public static final String SYNC_NOW_ALL_RUNNING =
            "Compliance discovery sync now refused: every source is already running for organization {}";
    public static final String FINDS_WRITING =
            "Compliance discovery writing finds: source={}, organizationId={}, listed={}";
    public static final String FINDS_UPSERTED =
            "Compliance discovery wrote finds: source={}, organizationId={}, inserted={}, changed={}, unchanged={}";
    public static final String FINDS_REVIEWED =
            "Compliance finds reviewed: organizationId={}, count={}, status={}";
    public static final String ASSET_KEY_ISSUED = "Compliance asset key issued on review: organizationId={}, key={}";
}
