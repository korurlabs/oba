package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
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

    /**
     * Reads the IDs of the vulnerabilities linked to a risk of the organization, for
     * the riskId filter of the vulnerability list.
     *
     * @param organizationId the organization of the request
     * @param riskId         the risk
     * @return the linked vulnerability IDs; empty for a risk of no or another organization
     */
    List<UUID> getVulnerabilityIds(UUID organizationId, UUID riskId);

    /**
     * Reads the risks linked to each of these vulnerabilities of the organization, by
     * risk number, for the risks list of the vulnerability response.
     *
     * @param organizationId   the organization of the request
     * @param vulnerabilityIds the vulnerabilities
     * @return the risk summaries per vulnerability ID; a vulnerability without risks has no entry
     */
    Map<UUID, List<ComplianceRiskSummaryResponse>> getRisksByVulnerabilityIds(UUID organizationId,
                                                                             Collection<UUID> vulnerabilityIds);
}
