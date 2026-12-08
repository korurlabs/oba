package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Purpose:
 * Holds the log messages that
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceFrameworkQueryServiceImpl} and
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceRequirementQueryServiceImpl} write
 * when the frameworks, their readiness and the Statement of Applicability rows are read.
 *
 * Bigger picture:
 * Each read logs what was asked at its start and what came back at its end, so a slow
 * or surprising answer can be traced to its request. Final with a private constructor,
 * since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-07
 * @updated 2026-12-07
 */
public final class ComplianceFrameworkServiceLogConstant {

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
    private ComplianceFrameworkServiceLogConstant() {
    }

    // Logged when the framework list with the organization's readiness is asked for.
    public static final String FRAMEWORKS_LISTING = "Listing compliance frameworks: organizationId={}";

    // Logged after the framework list is built, with how many frameworks matched.
    public static final String FRAMEWORKS_LISTED = "Compliance frameworks listed: organizationId={}, count={}";

    // Logged when the Statement of Applicability rows are asked for.
    public static final String REQUIREMENTS_LISTING = "Listing compliance requirements: organizationId={}";

    // Logged after the Statement of Applicability rows are built, with how many matched.
    public static final String REQUIREMENTS_LISTED = "Compliance requirements listed: organizationId={}, count={}";

    // Logged when the detail of one requirement is built for the organization.
    public static final String REQUIREMENT_DETAIL_BUILDING = "Building compliance requirement detail: "
            + "requirementId={}, organizationId={}";

    // Logged after the detail of one requirement is built.
    public static final String REQUIREMENT_DETAIL_BUILT = "Compliance requirement detail built: requirementId={}, "
            + "organizationId={}";

    // Logged when the statuses of a set of requirements are asked for, with how many.
    public static final String REQUIREMENT_STATUSES_DERIVING = "Deriving compliance requirement statuses: "
            + "organizationId={}, requirements={}";

    // Logged after the statuses of a set of requirements are derived.
    public static final String REQUIREMENT_STATUSES_DERIVED = "Compliance requirement statuses derived: "
            + "organizationId={}, statuses={}";
}
