package com.korur.oba.connect.nvd.constant.service;

/**
 * Purpose:
 * Log messages of the read side of the NVD application CVE feed.
 *
 * Bigger picture:
 * Arguments are counts only; the feed is the same for every organization.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class NvdCveQueryServiceLogConstant {

    private NvdCveQueryServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // Logged when the CVEs of every application of the feed are asked for.
    public static final String APPLICATION_CVES_LISTING = "Listing the NVD CVEs of the feed's applications";

    // Logged when they are read, with how many applications and affected versions were found.
    public static final String APPLICATION_CVES_LISTED =
            "Listed the NVD CVEs of the feed's applications: applications={}, affectedVersions={}";

    // Logged when the mapper starts to put the applications and their CVEs together.
    public static final String APPLICATION_CVES_MAPPING =
            "Mapping the NVD CVEs of the feed's applications: applications={}, affectedVersions={}";

    // Logged when the mapper is done, with how many entries it built.
    public static final String APPLICATION_CVES_MAPPED = "Mapped the NVD CVEs of the feed's applications: entries={}";

    // Logged when a step of the mapping starts.
    public static final String STEP_STARTING = "Starting an NVD CVE read step: step={}";

    // Logged when a step of the mapping finishes.
    public static final String STEP_FINISHED = "Finished an NVD CVE read step: step={}";
}
