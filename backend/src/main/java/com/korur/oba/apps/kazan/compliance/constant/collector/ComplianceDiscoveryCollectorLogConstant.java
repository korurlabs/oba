package com.korur.oba.apps.kazan.compliance.constant.collector;

/**
 * Purpose:
 * Holds the log messages of the compliance discovery collectors.
 *
 * Bigger picture:
 * Each run logs how much it found, so a sync that adds less than expected can be traced to the
 * provider. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
public final class ComplianceDiscoveryCollectorLogConstant {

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
    private ComplianceDiscoveryCollectorLogConstant() {
    }

    // Logged when Resource Graph returns a row of a type discovery does not map; the row is left out.
    public static final String AZURE_TYPE_UNKNOWN =
            "Resource Graph returned a resource of a type discovery does not list; left out. Connection: {}";

    // Logged after the Azure collector has read every connection of the organization.
    public static final String AZURE_COLLECTED =
            "Collected {} Azure finds through {} connections of organization {}";

    // Logged after the GitHub collector has read every repository the App can see.
    public static final String GITHUB_COLLECTED =
            "Collected {} GitHub finds of organization {}";

    // Logged after the Ulak collector has read every enrolled Mac of the organization.
    public static final String ULAK_COLLECTED =
            "Collected {} Ulak finds of organization {}";
}
