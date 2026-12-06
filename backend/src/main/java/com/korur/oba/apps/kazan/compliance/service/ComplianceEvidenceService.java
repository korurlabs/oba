package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceControlsRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Write service of an organization's evidence. The organization ADMIN role is checked by the access
 * interceptor before these methods run.
 *
 * Bigger picture:
 * Called by {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceEvidenceController}. Evidence is
 * what proves to an auditor that a control works, so each item points at its source in Kazan (a pull request
 * share, ticket or backup run) or carries uploaded files. Answers go through {@link
 * ComplianceEvidenceQueryService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public interface ComplianceEvidenceService {

    /**
     * Purpose:
     * Creates evidence with the next evidence number of the organization and the evidence key prefix in
     * force, collected by the caller. Exactly the source of the type is set: a pull request share, ticket
     * or backup run of the organization, or none for FILE, whose files are attached afterwards through the
     * shrine attachments API. valid_until is never before collected_at.
     *
     * Bigger picture:
     * The number and key come from the organization's compliance setting counter, so a key is never handed
     * out twice. The source must belong to the same organization, so evidence never points at another
     * tenant's data.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the authenticated user, recorded as collector, creator and last editor
     * @param organizationId the organization of the request
     * @param request the fields of the evidence
     * @return the created evidence
     */
    ComplianceEvidenceResponse createEvidence(User user, UUID organizationId, ComplianceEvidenceCreateRequest request);

    /**
     * Purpose:
     * Replaces the fields of evidence of the organization, with the same source rules as a create. Number,
     * key and collector never change.
     *
     * Bigger picture:
     * Number, key and collector identify the item in audit records, so an edit keeps them. The version the
     * client read must be the stored one, so an edit from an older screen is refused with 409 instead of
     * overwriting a newer change.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the authenticated user, recorded as last editor
     * @param organizationId the organization of the request
     * @param evidenceId the evidence
     * @param request the new fields and the version they are based on
     * @return the updated evidence
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException if the evidence changed since the
     *         client read it
     */
    ComplianceEvidenceResponse updateEvidence(User user, UUID organizationId, UUID evidenceId,
                                              ComplianceEvidenceUpdateRequest request);

    /**
     * Purpose:
     * Soft deletes evidence of the organization. The number is never handed out again.
     *
     * Bigger picture:
     * Evidence is soft deleted, so its number and key stay taken and an audit trail that cited it still
     * resolves; its control links stay in place but are no longer read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the authenticated user
     * @param organizationId the organization of the request
     * @param evidenceId the evidence
     */
    void deleteEvidence(User user, UUID organizationId, UUID evidenceId);

    /**
     * Purpose:
     * Replaces the controls evidence of the organization proves; a link holds only the two IDs, and an
     * empty list unlinks them all. Every control must belong to the organization.
     *
     * Bigger picture:
     * One item may prove several controls; replacing the whole list keeps the client's view and the stored
     * links equal. A link change bumps the evidence's version, so a replace based on another version than the
     * stored one is refused with 409 instead of dropping links someone added meanwhile.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the authenticated user, recorded as the evidence's last editor
     * @param organizationId the organization of the request
     * @param evidenceId the evidence
     * @param request the control IDs
     * @return the evidence with its new controls
     */
    ComplianceEvidenceResponse setEvidenceControls(User user, UUID organizationId, UUID evidenceId,
                                                   ComplianceEvidenceControlsRequest request);
}
