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
 * @updated 2026-12-07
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
            + "controls={}, vulnerabilities={}";

    // Logged after a risk is marked deleted.
    public static final String RISK_DELETED = "Risk deleted: id={}, organizationId={}";

    // Logged when an admin starts to create a risk.
    public static final String RISK_CREATING = "Creating risk: userId={}, organizationId={}";

    // Logged when an admin starts to edit a risk.
    public static final String RISK_UPDATING = "Updating risk: id={}, userId={}, organizationId={}";

    // Logged when an admin starts to delete a risk.
    public static final String RISK_DELETING = "Deleting risk: id={}, userId={}, organizationId={}";

    // Logged when an admin starts to record a review of a risk.
    public static final String RISK_REVIEWING = "Recording risk review: id={}, userId={}, organizationId={}";

    // Logged after a review is stored and the risk's review dates are set; the approval is logged as it stands.
    public static final String RISK_REVIEWED = "Risk reviewed: id={}, organizationId={}, reviewId={}, outcome={}, "
            + "reviewers={}, approval={}, nextReviewOn={}";

    // Logged when the owner starts to approve a risk.
    public static final String RISK_APPROVING = "Approving risk: id={}, userId={}, organizationId={}";

    // Logged after the owner's approval is stored as a review and set on the risk.
    public static final String RISK_APPROVED = "Risk approved by its owner: id={}, organizationId={}, reviewId={}, "
            + "approvedOn={}, nextReviewOn={}";

    // Logged when a change of the assessment sends an approved risk back to the owner's review.
    public static final String RISK_APPROVAL_RESET = "Risk assessment changed, approval back to IN_REVIEW: id={}, "
            + "organizationId={}, approvedOn={}";

    // Logged when the risk register is asked for.
    public static final String RISKS_LISTING = "Listing risks: organizationId={}";

    // Logged after the risk register is read, with the number of rows.
    public static final String RISKS_LISTED = "Risks listed: organizationId={}, count={}";

    // Logged when one risk is asked for.
    public static final String RISK_READING = "Reading risk: id={}, organizationId={}";

    // Logged after one risk is read.
    public static final String RISK_READ = "Risk read: id={}, organizationId={}";

    // Logged when the detail of a risk is put together.
    public static final String RISK_DETAIL_BUILDING = "Building risk detail: id={}, organizationId={}";

    // Logged after the detail of a risk is put together, with the size of each link set.
    public static final String RISK_DETAIL_BUILT = "Risk detail built: id={}, organizationId={}, assets={}, "
            + "controls={}, vulnerabilities={}";

    // Logged when the vulnerability list asks which vulnerabilities a risk names.
    public static final String RISK_VULNERABILITIES_READING = "Reading vulnerabilities of risk: id={}, organizationId={}";

    // Logged after the vulnerabilities a risk names are read.
    public static final String RISK_VULNERABILITIES_READ = "Vulnerabilities of risk read: id={}, organizationId={}, "
            + "count={}";

    // Logged when the vulnerability list asks for the risks behind a page of vulnerabilities.
    public static final String VULNERABILITY_RISKS_READING = "Reading risks of vulnerabilities: organizationId={}, "
            + "vulnerabilities={}";

    // Logged after the risks behind a page of vulnerabilities are read.
    public static final String VULNERABILITY_RISKS_READ = "Risks of vulnerabilities read: organizationId={}, "
            + "vulnerabilitiesWithRisks={}";

    // Logged when another domain asks for the live risks among a set of IDs.
    public static final String RISKS_BY_IDS_READING = "Reading risks by IDs: organizationId={}, ids={}";

    // Logged after the live risks among a set of IDs are read.
    public static final String RISKS_BY_IDS_READ = "Risks by IDs read: organizationId={}, found={}";
}
