package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;

/**
 * Read service of an organization's risk register.
 */
public interface ComplianceRiskQueryService {

    /**
     * Lists the risks of the organization with their level, assets, requirements,
     * derived controls and vulnerabilities. Not paged: a register holds tens of risks.
     *
     * @param organizationId the organization of the request
     * @param query          the optional filters and the sort
     * @return the matching risks
     */
    List<ComplianceRiskResponse> listRisks(UUID organizationId, ComplianceRiskQueryRequest query);

    /**
     * Builds the response of one risk of the organization, with its links, derived
     * controls and last editor, for the answer of a write.
     *
     * @param organizationId the organization of the request
     * @param risk           the risk
     * @return the response
     */
    ComplianceRiskResponse toResponse(UUID organizationId, ComplianceRisk risk);
}
