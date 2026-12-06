package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceListResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.service.ComplianceEvidenceQueryService;
import com.korur.oba.dojo.exception.internal.infrastructure.NotImplementedException;

/**
 * Purpose:
 * Implements the evidence reads of {@link ComplianceEvidenceQueryService}.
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
@Transactional(readOnly = true)
public class ComplianceEvidenceQueryServiceImpl implements ComplianceEvidenceQueryService {

    /**
     * Purpose:
     * Answers {@link ComplianceEvidenceQueryService#listEvidence} with 501.
     *
     * Bigger picture:
     * Not implemented yet: answers 501 through {@link NotImplementedException}, so the endpoint keeps its path,
     * access rule and payloads and a call never reaches made-up data.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param query the optional search, key, type and control filters and the sort
     * @return the matching evidence
     * @throws NotImplementedException always, until the logic is built
     */
    @Override
    public List<ComplianceEvidenceListResponse> listEvidence(UUID organizationId,
            ComplianceEvidenceQueryRequest query) {
        throw new NotImplementedException();
    }

    /**
     * Purpose:
     * Answers {@link ComplianceEvidenceQueryService#toDetailResponse} with 501.
     *
     * Bigger picture:
     * Not implemented yet: answers 501 through {@link NotImplementedException}, so the endpoint keeps its path,
     * access rule and payloads and a call never reaches made-up data.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param evidence the evidence
     * @return the detail response
     * @throws NotImplementedException always, until the logic is built
     */
    @Override
    public ComplianceEvidenceDetailResponse toDetailResponse(UUID organizationId, ComplianceEvidence evidence) {
        throw new NotImplementedException();
    }
}
