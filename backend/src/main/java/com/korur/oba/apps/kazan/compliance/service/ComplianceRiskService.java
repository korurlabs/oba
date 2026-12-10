package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskReviewCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskDetailResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Write service of an organization's risk register. The organization ADMIN role is checked by the
 * access interceptor before these methods run.
 *
 * Bigger picture:
 * Called by {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceRiskController}. The risk register
 * records the risk assessment of ISO/IEC 27001 6.1.2 and the treatment of 6.1.3. The links to assets,
 * controls and vulnerabilities are written together with the fields, and answers go through
 * {@link ComplianceRiskQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public interface ComplianceRiskService {

    /**
     * Purpose:
     * Creates a risk with the next risk number of the organization and the risk key prefix in force,
     * linked to the assets of the request. A risk needs at least one asset of the organization; an
     * approved risk needs its date and approvers, a draft neither; the treatment ACCEPTANCE needs a
     * justification.
     *
     * Bigger picture:
     * The number and key come from the organization's compliance setting counter, so a key is never handed
     * out twice. The approval and acceptance rules mirror ISO/IEC 27001 6.1.3, where the risk owner
     * approves the treatment and accepts the residual risk.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the authenticated user, recorded as creator and last editor
     * @param organizationId the organization of the request
     * @param request the fields and assets of the risk
     * @return the created risk
     */
    ComplianceRiskDetailResponse createRisk(User user, UUID organizationId, ComplianceRiskCreateRequest request);

    /**
     * Purpose:
     * Replaces the fields of a risk of the organization, with the same rules as a create, and its full sets
     * of assets, controls and vulnerabilities. The asset set must name at least one asset of the
     * organization, every control must be one of the organization and every vulnerability must be a live
     * one of the organization; an empty control or vulnerability set unlinks them all. Number and key never change;
     * the approval is not reset by a change of the assessment.
     *
     * Bigger picture:
     * Number and key identify the risk in audit records, so an edit keeps them; the approval stays until
     * the owner records a new one. Fields and links come in one {@link ComplianceRiskUpdateRequest}, so one
     * write is checked against one version: the edit is refused with 409 and the stored version when the
     * risk changed since, so two admins cannot overwrite each other unseen.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the authenticated user, recorded as last editor
     * @param organizationId the organization of the request
     * @param riskId the risk
     * @param request the new fields, the link sets and the version they are based on
     * @return the updated risk with its new version
     */
    ComplianceRiskDetailResponse updateRisk(User user, UUID organizationId, UUID riskId,
                                            ComplianceRiskUpdateRequest request);

    /**
     * Purpose:
     * Records a review of a risk of the organization by its owners and applies it to the risk: the risk's last and
     * next review days follow the review, and a review that approves the treatment plan or accepts the residual risk
     * approves the risk on the review day, with the reviewers as approvers.
     *
     * Bigger picture:
     * ISO/IEC 27001 asks for a dated record that the risk owners approved the treatment plan and accepted the
     * residual risk, and for risk assessment at planned intervals. Reviews are never changed or deleted, so they form
     * the risk's audit history. The review is checked against the risk's version like an edit, and bumps it, so an
     * edit screen opened before the review is refused instead of overwriting the approval it set.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param user the authenticated user, recorded as the review's creator and the risk's last editor
     * @param organizationId the organization of the request
     * @param riskId the risk
     * @param request the review and the risk version it is based on
     * @return the reviewed risk with its new version and review history
     */
    ComplianceRiskDetailResponse reviewRisk(User user, UUID organizationId, UUID riskId,
                                            ComplianceRiskReviewCreateRequest request);

    /**
     * Purpose:
     * Soft deletes a risk of the organization. The number is never handed out again.
     *
     * Bigger picture:
     * Risks are soft deleted, so the number and key stay taken and the register's history stays complete;
     * the links stay in place but are no longer read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the authenticated user
     * @param organizationId the organization of the request
     * @param riskId the risk
     */
    void deleteRisk(User user, UUID organizationId, UUID riskId);
}
