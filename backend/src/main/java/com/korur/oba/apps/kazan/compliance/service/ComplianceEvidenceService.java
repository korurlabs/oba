package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceControlsRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Write service of an organization's evidence. The organization ADMIN role is
 * checked by the access interceptor before these methods run.
 */
public interface ComplianceEvidenceService {

    /**
     * Creates evidence with the next evidence number of the organization and the
     * evidence key prefix in force, collected by the caller. Exactly the source of
     * the type is set: a pull request share, ticket or backup run of the
     * organization, or none for FILE, whose files are attached afterwards through the
     * shrine attachments API. valid_until is never before collected_at.
     *
     * @param user           the authenticated user, recorded as collector, creator and last editor
     * @param organizationId the organization of the request
     * @param request        the fields of the evidence
     * @return the created evidence
     */
    ComplianceEvidenceResponse createEvidence(User user, UUID organizationId, ComplianceEvidenceRequest request);

    /**
     * Replaces the fields of evidence of the organization, with the same source rules
     * as a create. Number, key and collector never change.
     *
     * @param user           the authenticated user, recorded as last editor
     * @param organizationId the organization of the request
     * @param evidenceId     the evidence
     * @param request        the new fields
     * @return the updated evidence
     */
    ComplianceEvidenceResponse updateEvidence(User user, UUID organizationId, UUID evidenceId,
                                              ComplianceEvidenceRequest request);

    /**
     * Deletes evidence of the organization with its control links and attachments.
     * The number is never handed out again.
     *
     * @param user           the authenticated user
     * @param organizationId the organization of the request
     * @param evidenceId     the evidence
     */
    void deleteEvidence(User user, UUID organizationId, UUID evidenceId);

    /**
     * Replaces the controls evidence of the organization proves; a link holds only the
     * two IDs, and an empty list unlinks them all. Every control must belong to
     * the organization.
     *
     * @param user           the authenticated user, recorded as the evidence's last editor
     * @param organizationId the organization of the request
     * @param evidenceId     the evidence
     * @param request        the control IDs
     * @return the evidence with its new controls
     */
    ComplianceEvidenceResponse setEvidenceControls(User user, UUID organizationId, UUID evidenceId,
                                                   ComplianceEvidenceControlsRequest request);
}
