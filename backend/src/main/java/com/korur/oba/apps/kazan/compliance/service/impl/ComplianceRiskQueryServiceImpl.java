package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskListResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskQueryService;
import com.korur.oba.dojo.exception.internal.infrastructure.NotImplementedException;

/**
 * Purpose:
 * Implements the risk reads of {@link ComplianceRiskQueryService}.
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
public class ComplianceRiskQueryServiceImpl implements ComplianceRiskQueryService {

    /**
     * Purpose:
     * Answers {@link ComplianceRiskQueryService#listRisks} with 501.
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
     * @param query the optional filters and the sort
     * @return the matching risks
     * @throws NotImplementedException always, until the logic is built
     */
    @Override
    public List<ComplianceRiskListResponse> listRisks(UUID organizationId, ComplianceRiskQueryRequest query) {
        throw new NotImplementedException();
    }

    /**
     * Purpose:
     * Answers {@link ComplianceRiskQueryService#toDetailResponse} with 501.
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
     * @param risk the risk
     * @return the detail response
     * @throws NotImplementedException always, until the logic is built
     */
    @Override
    public ComplianceRiskDetailResponse toDetailResponse(UUID organizationId, ComplianceRisk risk) {
        throw new NotImplementedException();
    }
}
