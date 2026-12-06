package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;

/**
 * Read service of an organization's evidence.
 */
public interface ComplianceEvidenceQueryService {

    /**
     * Lists the evidence of the organization with its controls and collector. Not
     * paged: an organization holds tens of evidence items.
     *
     * @param organizationId the organization of the request
     * @param query          the optional search, key, type and control filters and the sort
     * @return the matching evidence
     */
    List<ComplianceEvidenceResponse> listEvidence(UUID organizationId, ComplianceEvidenceQueryRequest query);

    /**
     * Builds the response of one evidence item of the organization, with its controls,
     * collector and last editor, for the answer of a write.
     *
     * @param organizationId the organization of the request
     * @param evidence       the evidence
     * @return the response
     */
    ComplianceEvidenceResponse toResponse(UUID organizationId, ComplianceEvidence evidence);

    /**
     * Loads evidence of any organization by ID, for the attachment access check, which
     * compares its organization with the request's afterwards.
     *
     * @param evidenceId the evidence
     * @return the evidence
     */
    ComplianceEvidence getEntityById(UUID evidenceId);

    /**
     * Checks whether evidence of the organization refers to a run of the backup source,
     * so the backup domain can refuse to delete the source, whose runs go with it.
     *
     * @param organizationId the organization of the request
     * @param sourceId       the backup source
     * @return true when at least one evidence item refers to one of its runs
     */
    boolean isBackupSourceInUse(UUID organizationId, UUID sourceId);
}
