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
 * @updated 2026-12-21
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

    // Logged when policies are searched for a mention, never with the search text.
    public static final String POLICIES_SEARCHING = "Searching policies: organizationId={}, amount={}";

    // Logged after policies are searched for a mention, with the number found.
    public static final String POLICIES_SEARCHED = "Policies searched: organizationId={}, found={}";

    // Logged when policies are read by their IDs, with the number of IDs asked for.
    public static final String POLICIES_BY_IDS_READING = "Reading policies by ids: organizationId={}, requested={}";

    // Logged after policies are read by their IDs, with the number that are live policies of the organization.
    public static final String POLICIES_BY_IDS_READ = "Policies by ids read: organizationId={}, found={}";

    // Logged when an admin starts to create a policy.
    public static final String POLICY_CREATING = "Creating policy: userId={}, organizationId={}";

    // Logged after a new policy is saved with its key and number of controls.
    public static final String POLICY_CREATED = "Policy created: id={}, organizationId={}, key={}, controls={}";

    // Logged when an admin starts to edit a policy.
    public static final String POLICY_UPDATING = "Updating policy: id={}, userId={}, organizationId={}";

    // Logged after the fields and controls of a policy are saved, with the number of controls.
    public static final String POLICY_UPDATED = "Policy updated: id={}, organizationId={}, controls={}";

    // Logged when an admin starts to delete a policy.
    public static final String POLICY_DELETING = "Deleting policy: id={}, userId={}, organizationId={}";

    // Logged after a policy is marked deleted.
    public static final String POLICY_DELETED = "Policy deleted: id={}, organizationId={}";
}
