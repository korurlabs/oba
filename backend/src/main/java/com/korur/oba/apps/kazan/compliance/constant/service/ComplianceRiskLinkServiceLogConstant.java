package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Purpose:
 * Holds the log messages that {@link
 * com.korur.oba.apps.kazan.compliance.service.impl.ComplianceRiskLinkServiceImpl} writes after the links of a risk
 * are replaced.
 *
 * Bigger picture:
 * The assets, requirements and vulnerabilities of a risk decide its scenario and its treatment controls, so each
 * replace is logged with the new set. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceRiskLinkServiceLogConstant {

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
    private ComplianceRiskLinkServiceLogConstant() {
    }

    // Logged after the asset links of a risk are replaced.
    public static final String RISK_ASSETS_SET = "Risk assets set: riskId={}, organizationId={}, assets={}, "
            + "added={}, removed={}";

    // Logged after the requirement links of a risk in one framework are replaced.
    public static final String RISK_REQUIREMENTS_SET = "Risk requirements set: riskId={}, organizationId={}, "
            + "frameworkKey={}, requirements={}, added={}, removed={}";

    // Logged after the vulnerability links of a risk are replaced.
    public static final String RISK_VULNERABILITIES_SET = "Risk vulnerabilities set: riskId={}, organizationId={}, "
            + "vulnerabilities={}, added={}, removed={}";
}
