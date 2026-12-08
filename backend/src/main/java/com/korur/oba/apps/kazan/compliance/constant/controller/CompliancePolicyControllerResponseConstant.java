package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Purpose:
 * Holds the messages that {@link com.korur.oba.apps.kazan.compliance.controller.CompliancePolicyController} returns in
 * the standard response after a policy request succeeds.
 *
 * Bigger picture:
 * Keeps the policy endpoints free of inline string literals, so every success message
 * of the policy register is defined in one place. Final with a private constructor,
 * since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public final class CompliancePolicyControllerResponseConstant {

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
    private CompliancePolicyControllerResponseConstant() {
    }

    // Returned with the policy list.
    public static final String RESPONSE_POLICY_LIST_RETRIEVED = "Policies retrieved successfully";

    // Returned with one policy read by its ID.
    public static final String RESPONSE_POLICY_RETRIEVED = "Policy retrieved successfully";

    // Returned after a policy is created.
    public static final String RESPONSE_POLICY_CREATED = "Policy created successfully";

    // Returned after a policy is updated.
    public static final String RESPONSE_POLICY_UPDATED = "Policy updated successfully";

    // Returned after a policy is marked reviewed.
    public static final String RESPONSE_POLICY_REVIEWED = "Policy marked reviewed successfully";

    // Returned after a policy is deleted.
    public static final String RESPONSE_POLICY_DELETED = "Policy deleted successfully";
}
