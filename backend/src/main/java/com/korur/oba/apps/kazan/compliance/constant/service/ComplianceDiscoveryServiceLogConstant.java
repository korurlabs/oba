package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Purpose:
 * Holds the log messages of compliance asset discovery: the sync of a source, the writes of its finds, the list of
 * sources and the review of finds.
 *
 * Bigger picture:
 * A sync runs without a person watching it, so each start, skip, failure and outcome is logged with the source and
 * the organization; that is how a find that looks gone, or a source stuck as running, is traced. Final with a
 * private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
public final class ComplianceDiscoveryServiceLogConstant {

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
    private ComplianceDiscoveryServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // Logged when a sync of one source is asked for, before the source is taken.
    public static final String SYNC_STARTING = "Compliance discovery asked for: source={}, organizationId={}";

    // Logged when a sync is skipped because the source is not set up for the organization.
    public static final String SYNC_SKIPPED_UNAVAILABLE =
            "Compliance discovery skipped: source={} is not set up for organization {}";

    // Logged when a sync is skipped because another run holds the source.
    public static final String SYNC_SKIPPED_RUNNING =
            "Compliance discovery skipped: a sync of source={} is already running for organization {}";

    // Logged once this run holds the source and starts to read the provider.
    public static final String SYNC_STARTED = "Compliance discovery started: source={}, organizationId={}";

    // Logged when the provider refuses or fails, with the error code stored as the source's last error.
    public static final String SYNC_FAILED = "Compliance discovery failed: source={}, organizationId={}, error={}";

    // Logged when the finds could not be stored and the source is released with the failure.
    public static final String SYNC_STORE_FAILED =
            "Compliance discovery could not store its finds: source={}, organizationId={}; the source is released";

    // Logged after the finds of a successful read are stored, with the number the provider listed.
    public static final String SYNC_SUCCEEDED =
            "Compliance discovery succeeded: source={}, organizationId={}, finds={}";

    // Logged when an admin asks to sync every source of the organization now.
    public static final String SYNC_NOW_STARTING = "Compliance discovery sync now asked for: organizationId={}";

    // Logged after a sync now, with the number of sources set up and the number that ran.
    public static final String SYNC_NOW_FINISHED =
            "Compliance discovery sync now finished: organizationId={}, available={}, ran={}";

    // Logged when a run asks to hold a source.
    public static final String SOURCE_CLAIMING = "Compliance discovery claiming source: source={}, organizationId={}";

    // Logged after a run asked to hold a source, with whether it got it.
    public static final String SOURCE_CLAIMED =
            "Compliance discovery claim answered: source={}, organizationId={}, taken={}";

    // Logged when a failed run is ended with its error.
    public static final String FAILURE_RECORDING =
            "Compliance discovery recording failure: source={}, organizationId={}, error={}";

    // Logged after a failed run is ended and the source released.
    public static final String FAILURE_RECORDED =
            "Compliance discovery failure recorded: source={}, organizationId={}";

    // Logged when the finds of a successful read start to be written, with the number the provider listed.
    public static final String FINDS_WRITING =
            "Compliance discovery writing finds: source={}, organizationId={}, listed={}";

    // Logged after the finds are written, split into new, changed and unchanged ones.
    public static final String FINDS_UPSERTED =
            "Compliance discovery wrote finds: source={}, organizationId={}, inserted={}, changed={}, unchanged={}";

    // Logged when the sync state of the sources is asked for.
    public static final String SOURCES_LISTING = "Listing compliance discovery sources: organizationId={}";

    // Logged after the sync state of the sources is read, with the number of sources set up.
    public static final String SOURCES_LISTED = "Compliance discovery sources listed: organizationId={}, count={}";

    // Logged after a review of finds is saved, with how many finds moved to which status.
    public static final String FINDS_REVIEWED =
            "Compliance finds reviewed: organizationId={}, count={}, status={}";

    // Logged when a review moves an unkeyed find into the inventory and gives it a key.
    public static final String ASSET_KEY_ISSUED = "Compliance asset key issued on review: organizationId={}, key={}";
}
