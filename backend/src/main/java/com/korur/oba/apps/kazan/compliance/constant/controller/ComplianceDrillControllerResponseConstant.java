package com.korur.oba.apps.kazan.compliance.constant.controller;

/**
 * Purpose:
 * Holds the success messages of the drill endpoints.
 *
 * Bigger picture:
 * Returned in the message of the response envelope by
 * {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceDrillController}. Final with a private
 * constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public final class ComplianceDrillControllerResponseConstant {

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
    private ComplianceDrillControllerResponseConstant() {
    }

    // Returned with the drill list.
    public static final String RESPONSE_DRILL_LIST_RETRIEVED = "Drills retrieved successfully";

    // Returned with one drill read by its ID.
    public static final String RESPONSE_DRILL_RETRIEVED = "Drill retrieved successfully";

    // Returned after a drill is created.
    public static final String RESPONSE_DRILL_CREATED = "Drill created successfully";

    // Returned after a drill is updated.
    public static final String RESPONSE_DRILL_UPDATED = "Drill updated successfully";
}
