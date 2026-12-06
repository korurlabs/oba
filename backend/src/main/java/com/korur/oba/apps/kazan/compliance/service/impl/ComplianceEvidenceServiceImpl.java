package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceControlsRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceEvidenceResponse;
import com.korur.oba.apps.kazan.compliance.service.ComplianceEvidenceService;
import com.korur.oba.dojo.exception.internal.infrastructure.NotImplementedException;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Placeholder of the evidence writes: every method answers 501 with GEN_INT_006, so the
 * endpoints exist with their paths, payloads and access rules while their logic
 * is built, and a call never reaches made-up data.
 */
@Service
public class ComplianceEvidenceServiceImpl implements ComplianceEvidenceService {

    @Override
    @Transactional
    public ComplianceEvidenceResponse createEvidence(User user, UUID organizationId,
            ComplianceEvidenceRequest request) {
        throw new NotImplementedException();
    }

    @Override
    @Transactional
    public ComplianceEvidenceResponse updateEvidence(User user, UUID organizationId, UUID evidenceId,
            ComplianceEvidenceRequest request) {
        throw new NotImplementedException();
    }

    @Override
    @Transactional
    public void deleteEvidence(User user, UUID organizationId, UUID evidenceId) {
        throw new NotImplementedException();
    }

    @Override
    @Transactional
    public ComplianceEvidenceResponse setEvidenceControls(User user, UUID organizationId, UUID evidenceId,
            ComplianceEvidenceControlsRequest request) {
        throw new NotImplementedException();
    }
}
