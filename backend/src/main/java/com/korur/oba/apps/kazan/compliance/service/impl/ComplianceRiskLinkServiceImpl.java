package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskAssetsRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskRequirementsRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskVulnerabilitiesRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskResponse;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskLinkService;
import com.korur.oba.dojo.exception.internal.infrastructure.NotImplementedException;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Placeholder of the risk link writes: every method answers 501 with GEN_INT_006, so the
 * endpoints exist with their paths, payloads and access rules while their logic
 * is built, and a call never reaches made-up data.
 */
@Service
public class ComplianceRiskLinkServiceImpl implements ComplianceRiskLinkService {

    @Override
    @Transactional
    public ComplianceRiskResponse setRiskAssets(User user, UUID organizationId, UUID riskId,
            ComplianceRiskAssetsRequest request) {
        throw new NotImplementedException();
    }

    @Override
    @Transactional
    public ComplianceRiskResponse setRiskRequirements(User user, UUID organizationId, UUID riskId,
            ComplianceRiskRequirementsRequest request) {
        throw new NotImplementedException();
    }

    @Override
    @Transactional
    public ComplianceRiskResponse setRiskVulnerabilities(User user, UUID organizationId, UUID riskId,
            ComplianceRiskVulnerabilitiesRequest request) {
        throw new NotImplementedException();
    }
}
