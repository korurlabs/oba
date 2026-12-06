package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Purpose:
 * Holds the log messages that {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceRiskServiceImpl}
 * writes after a write to the risk register.
 *
 * Bigger picture:
 * Each create, update and delete is logged with the risk, its score and its assets, so changes to the risk
 * assessment can be traced. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public final class ComplianceRiskServiceLogConstant {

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
    private ComplianceRiskServiceLogConstant() {
    }

    // Logged after a new risk is saved with its key, score and assets.
    public static final String RISK_CREATED = "Risk created: id={}, organizationId={}, key={}, score={}, assets={}";

    // Logged after the fields and links of a risk are saved, with its new score and the size of each link set.
    public static final String RISK_UPDATED = "Risk updated: id={}, organizationId={}, score={}, assets={}, "
            + "requirements={}, vulnerabilities={}";

    // Logged after a risk is marked deleted.
    public static final String RISK_DELETED = "Risk deleted: id={}, organizationId={}";
}
