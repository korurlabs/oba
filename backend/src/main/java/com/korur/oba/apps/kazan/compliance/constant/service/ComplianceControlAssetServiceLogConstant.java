package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Purpose:
 * Holds the log message that {@link
 * com.korur.oba.apps.kazan.compliance.service.impl.ComplianceControlAssetServiceImpl} writes after the assets of a
 * control are replaced.
 *
 * Bigger picture:
 * Which assets a control protects is part of the control evidence, so each replace is logged with the new asset
 * set. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceControlAssetServiceLogConstant {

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
    private ComplianceControlAssetServiceLogConstant() {
    }

    // Logged after the asset links of a control are replaced.
    public static final String CONTROL_ASSETS_SET = "Control assets set: controlId={}, organizationId={}, assets={}, "
            + "added={}, removed={}";
}
