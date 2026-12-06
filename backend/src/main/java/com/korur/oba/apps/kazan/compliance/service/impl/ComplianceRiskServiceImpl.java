package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskResponse;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskService;
import com.korur.oba.dojo.exception.internal.infrastructure.NotImplementedException;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Placeholder of the risk writes: every method answers 501 with GEN_INT_006, so the
 * endpoints exist with their paths, payloads and access rules while their logic
 * is built, and a call never reaches made-up data.
 */
@Service
public class ComplianceRiskServiceImpl implements ComplianceRiskService {

    @Override
    @Transactional
    public ComplianceRiskResponse createRisk(User user, UUID organizationId, ComplianceRiskRequest request) {
        throw new NotImplementedException();
    }

    @Override
    @Transactional
    public ComplianceRiskResponse updateRisk(User user, UUID organizationId, UUID riskId,
            ComplianceRiskRequest request) {
        throw new NotImplementedException();
    }

    @Override
    @Transactional
    public void deleteRisk(User user, UUID organizationId, UUID riskId) {
        throw new NotImplementedException();
    }
}
