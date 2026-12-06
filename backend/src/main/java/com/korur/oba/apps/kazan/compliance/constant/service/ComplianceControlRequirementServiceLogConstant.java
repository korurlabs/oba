package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Purpose:
 * Holds the log messages that {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceControlRequirementServiceImpl} writes when a
 * control's requirement links are replaced.
 *
 * Bigger picture:
 * A replace adds and removes links within one framework at once, so the log line
 * records both counts to show what changed. Final with a private constructor, since
 * it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceControlRequirementServiceLogConstant {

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
    private ComplianceControlRequirementServiceLogConstant() {
    }

    // Logged after a control's links within one framework are replaced, with how many were added and removed.
    public static final String CONTROL_REQUIREMENTS_SET = "Control requirements replaced: controlId={}, "
            + "organizationId={}, frameworkKey={}, added={}, removed={}";
}
