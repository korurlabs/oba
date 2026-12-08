package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Purpose:
 * Holds the log messages that {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceApplicabilityServiceImpl} writes when an
 * organization decides whether a requirement applies.
 *
 * Bigger picture:
 * The applicability decision feeds the Statement of Applicability, so each change is
 * logged with the requirement, the organization and the decision. Final with a private
 * constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
public final class ComplianceApplicabilityServiceLogConstant {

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
     * @updated 2026-12-06
     */
    private ComplianceApplicabilityServiceLogConstant() {
    }

    // Logged when an admin starts to save an applicability decision, before any check.
    public static final String APPLICABILITY_SETTING = "Setting requirement applicability: userId={}, "
            + "requirementId={}, organizationId={}, applicable={}";

    // Logged after an organization's applicability decision on a requirement is saved.
    public static final String APPLICABILITY_SET = "Requirement applicability set: requirementId={}, "
            + "organizationId={}, applicable={}";
}
