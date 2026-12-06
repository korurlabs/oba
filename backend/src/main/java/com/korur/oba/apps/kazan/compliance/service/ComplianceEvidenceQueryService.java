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
 * Purpose:
 * Read service of an organization's evidence.
 *
 * Bigger picture:
 * Called by {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceEvidenceController} for the evidence
 * list, and by {@link ComplianceEvidenceService} to answer a write with the same shape the list shows. Reads
 * only.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public interface ComplianceEvidenceQueryService {

    /**
     * Purpose:
     * Lists the evidence of the organization with its controls and collector. Not paged: an organization
     * holds tens of evidence items.
     *
     * Bigger picture:
     * Feeds the evidence register, where an auditor sees which controls each item proves.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param query the optional search, key, type and control filters and the sort
     * @return the matching evidence
     */
    List<ComplianceEvidenceResponse> listEvidence(UUID organizationId, ComplianceEvidenceQueryRequest query);

    /**
     * Purpose:
     * Builds the response of one evidence item of the organization, with its controls, collector and last
     * editor, for the answer of a write.
     *
     * Bigger picture:
     * Lets a write answer with the same shape as one row of the list, so the client can replace the row
     * without reading the list again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param evidence the evidence
     * @return the response
     */
    ComplianceEvidenceResponse toResponse(UUID organizationId, ComplianceEvidence evidence);

    /**
     * Purpose:
     * Loads an evidence item of any organization by ID; the caller compares its organization with the one of the
     * request afterwards.
     *
     * Bigger picture:
     * Used by the shared attachment access check for an EVIDENCE entity. A deleted item reads as missing, so its files
     * can no longer be listed, uploaded or deleted.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param evidenceId the evidence
     * @return the evidence
     */
    ComplianceEvidence getEntityById(UUID evidenceId);

    /**
     * Purpose:
     * Checks whether live evidence of the organization cites a run of the backup source, so the backup domain can
     * refuse to delete the source, whose runs go with it.
     *
     * Bigger picture:
     * Lets the backup domain ask the compliance domain through its query service instead of reading the evidence table.
     * Deleted evidence does not count, since it no longer proves anything.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param sourceId the backup source
     * @return true when at least one evidence item refers to one of its runs
     */
    boolean isBackupSourceInUse(UUID organizationId, UUID sourceId);
}
