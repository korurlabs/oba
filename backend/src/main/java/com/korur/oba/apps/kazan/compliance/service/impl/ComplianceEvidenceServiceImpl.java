package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceDetailResponse;
import com.korur.oba.apps.kazan.compliance.service.ComplianceEvidenceService;
import com.korur.oba.dojo.exception.internal.infrastructure.NotImplementedException;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Implements the evidence writes of {@link ComplianceEvidenceService}.
 *
 * Bigger picture:
 * Not implemented yet: answers 501 through {@link NotImplementedException}, so the endpoint keeps its path,
 * access rule and payloads and a call never reaches made-up data. The contract of every method is on
 * the interface.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Service
public class ComplianceEvidenceServiceImpl implements ComplianceEvidenceService {

    /**
     * Purpose:
     * Answers {@link ComplianceEvidenceService#createEvidence} with 501.
     *
     * Bigger picture:
     * Not implemented yet: answers 501 through {@link NotImplementedException}, so the endpoint keeps its path,
     * access rule and payloads and a call never reaches made-up data.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the authenticated user, recorded as collector, creator and last editor
     * @param organizationId the organization of the request
     * @param request the fields of the evidence
     * @return the created evidence
     * @throws NotImplementedException always, until the logic is built
     */
    @Override
    @Transactional
    public ComplianceEvidenceDetailResponse createEvidence(User user, UUID organizationId,
            ComplianceEvidenceCreateRequest request) {
        throw new NotImplementedException();
    }

    /**
     * Purpose:
     * Answers {@link ComplianceEvidenceService#updateEvidence} with 501.
     *
     * Bigger picture:
     * Not implemented yet: answers 501 through {@link NotImplementedException}, so the endpoint keeps its path,
     * access rule and payloads and a call never reaches made-up data.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the authenticated user, recorded as last editor
     * @param organizationId the organization of the request
     * @param evidenceId the evidence
     * @param request the new fields and the IDs of the controls the evidence proves
     * @return the updated evidence
     * @throws NotImplementedException always, until the logic is built
     */
    @Override
    @Transactional
    public ComplianceEvidenceDetailResponse updateEvidence(User user, UUID organizationId, UUID evidenceId,
            ComplianceEvidenceUpdateRequest request) {
        throw new NotImplementedException();
    }

    /**
     * Purpose:
     * Answers {@link ComplianceEvidenceService#deleteEvidence} with 501.
     *
     * Bigger picture:
     * Not implemented yet: answers 501 through {@link NotImplementedException}, so the endpoint keeps its path,
     * access rule and payloads and a call never reaches made-up data.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the authenticated user
     * @param organizationId the organization of the request
     * @param evidenceId the evidence
     * @throws NotImplementedException always, until the logic is built
     */
    @Override
    @Transactional
    public void deleteEvidence(User user, UUID organizationId, UUID evidenceId) {
        throw new NotImplementedException();
    }
}
