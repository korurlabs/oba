package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskApprovalCreateRequest;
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
     * linked to the assets of the request. A risk needs at least one asset of the organization and starts as a
     * DRAFT, since only its owner approves it; the treatment ACCEPTANCE needs a justification.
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
     * one of the organization; an empty control or vulnerability set unlinks them all. Number and key never change.
     * A change to the likelihood, impact, treatment, treatment plan, residual level or owner of an APPROVED risk
     * moves it to IN_REVIEW, keeping its approval day and approver; other edits keep the approval.
     *
     * Bigger picture:
     * Number and key identify the risk in audit records, so an edit keeps them. The owner approved one assessment
     * (ISO/IEC 27001 6.1.3 f), so a changed assessment waits for the owner's new approval. Fields and links come in one {@link ComplianceRiskUpdateRequest}, so one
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
     * Records a reassessment of a risk of the organization, CHANGED or NO_CHANGE: the risk's last and next review
     * days follow the review and its approval stays as it is.
     *
     * Bigger picture:
     * ISO/IEC 27001 8.2 asks for risk assessment at planned intervals. Reviews are never changed or deleted, so they
     * form the risk's audit history. Only the risk owner approves, with {@link #approveRisk}. The review is checked
     * against the risk's version like an edit, and bumps it, so an edit screen opened before the review is refused
     * instead of overwriting the review days it set.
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
     * Records the risk owner's approval of a risk of the organization: an APPROVED review dated today by the owner,
     * and the risk APPROVED today by the owner, with its last and next review days. Only the owner may approve, and
     * approving an approved risk again is allowed.
     *
     * Bigger picture:
     * ISO/IEC 27001 6.1.3 f) asks for the risk owner's approval of the treatment plan and acceptance of the residual
     * risk, and ISO/IEC 27000 makes the owner the person accountable for the risk, so the owner approving is the
     * control itself. Re-approval at planned intervals is the reassessment 8.2 asks for. The approval is checked
     * against the risk's version like an edit, so the owner approves the assessment they read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param user the authenticated member, who must own the risk
     * @param organizationId the organization of the request
     * @param riskId the risk
     * @param request the next review, an optional note and the risk version the approval is based on
     * @return the approved risk with its new version and review history
     */
    ComplianceRiskDetailResponse approveRisk(User user, UUID organizationId, UUID riskId,
                                             ComplianceRiskApprovalCreateRequest request);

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
