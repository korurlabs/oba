package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Purpose:
 * Holds the log messages of the policy services of the compliance domain.
 *
 * Bigger picture:
 * Policies are what an auditor reads first, so every read is logged with the policy and
 * the organization, never with the policy text. Final with a private constructor, since
 * it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public final class CompliancePolicyServiceLogConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    private CompliancePolicyServiceLogConstant() {
    }

    // Logged when the policy register is asked for.
    public static final String POLICIES_LISTING = "Listing policies: organizationId={}";

    // Logged after the policy register is read, with the number of rows.
    public static final String POLICIES_LISTED = "Policies listed: organizationId={}, count={}";

    // Logged when one policy is asked for.
    public static final String POLICY_READING = "Reading policy: id={}, organizationId={}";

    // Logged after one policy is read.
    public static final String POLICY_READ = "Policy read: id={}, organizationId={}";

    // Logged when the detail of a policy is put together.
    public static final String POLICY_DETAIL_BUILDING = "Building policy detail: id={}, organizationId={}";

    // Logged after the detail of a policy is put together, with the number of controls it backs.
    public static final String POLICY_DETAIL_BUILT = "Policy detail built: id={}, organizationId={}, controls={}";
}
