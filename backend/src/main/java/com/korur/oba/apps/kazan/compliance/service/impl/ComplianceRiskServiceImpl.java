package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskDetailResponse;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskService;
import com.korur.oba.dojo.exception.internal.infrastructure.NotImplementedException;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Implements the risk writes of {@link ComplianceRiskService}.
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
public class ComplianceRiskServiceImpl implements ComplianceRiskService {

    /**
     * Purpose:
     * Answers {@link ComplianceRiskService#createRisk} with 501.
     *
     * Bigger picture:
     * Not implemented yet: answers 501 through {@link NotImplementedException}, so the endpoint keeps its path,
     * access rule and payloads and a call never reaches made-up data.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user the authenticated user, recorded as creator and last editor
     * @param organizationId the organization of the request
     * @param request the fields and assets of the risk
     * @return the created risk
     * @throws NotImplementedException always, until the logic is built
     */
    @Override
    @Transactional
    public ComplianceRiskDetailResponse createRisk(User user, UUID organizationId,
            ComplianceRiskCreateRequest request) {
        throw new NotImplementedException();
    }

    /**
     * Purpose:
     * Answers {@link ComplianceRiskService#updateRisk} with 501.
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
     * @param riskId the risk
     * @param request the new fields, the link sets and the version they are based on
     * @return the updated risk
     * @throws NotImplementedException always, until the logic is built
     */
    @Override
    @Transactional
    public ComplianceRiskDetailResponse updateRisk(User user, UUID organizationId, UUID riskId,
            ComplianceRiskUpdateRequest request) {
        throw new NotImplementedException();
    }

    /**
     * Purpose:
     * Answers {@link ComplianceRiskService#deleteRisk} with 501.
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
     * @param riskId the risk
     * @throws NotImplementedException always, until the logic is built
     */
    @Override
    @Transactional
    public void deleteRisk(User user, UUID organizationId, UUID riskId) {
        throw new NotImplementedException();
    }
}
