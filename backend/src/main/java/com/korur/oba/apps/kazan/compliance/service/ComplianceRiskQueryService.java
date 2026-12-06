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
 * Purpose:
 * Read service of an organization's risk register.
 *
 * Bigger picture:
 * Called by {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceRiskController} for the register
 * list, and by {@link ComplianceRiskService} and {@link ComplianceRiskLinkService} to answer a write with the
 * same shape the list shows. Reads only.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public interface ComplianceRiskQueryService {

    /**
     * Purpose:
     * Lists the risks of the organization with their level, assets, requirements, derived controls and
     * vulnerabilities. Not paged: a register holds tens of risks.
     *
     * Bigger picture:
     * Feeds the risk register; the level is derived from the score, and the controls from the linked
     * requirements.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param query the optional filters and the sort
     * @return the matching risks
     */
    List<ComplianceRiskResponse> listRisks(UUID organizationId, ComplianceRiskQueryRequest query);

    /**
     * Purpose:
     * Builds the response of one risk of the organization, with its links, derived controls and last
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
     * @param risk the risk
     * @return the response
     */
    ComplianceRiskResponse toResponse(UUID organizationId, ComplianceRisk risk);

    /**
     * Purpose:
     * Reads the IDs of the vulnerabilities linked to a risk of the organization, for the riskId filter of the
     * vulnerability list.
     *
     * Bigger picture:
     * Lets the vulnerability domain filter by risk through this query service instead of joining the compliance tables.
     * This service depends on no vulnerability service, so the two domains never form a bean cycle.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param riskId the risk
     * @return the linked vulnerability IDs; empty for a risk of no or another organization
     */
    List<UUID> getVulnerabilityIds(UUID organizationId, UUID riskId);

    /**
     * Purpose:
     * Reads the risks linked to each of these vulnerabilities of the organization, by risk number, for the risks list
     * of the vulnerability response.
     *
     * Bigger picture:
     * Feeds the risks shown on each vulnerability in one query for the whole page, so the number of queries does not
     * grow with the page size.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param vulnerabilityIds the vulnerabilities
     * @return the risk summaries per vulnerability ID; a vulnerability without risks has no entry
     */
    Map<UUID, List<ComplianceRiskSummaryResponse>> getRisksByVulnerabilityIds(UUID organizationId,
                                                                             Collection<UUID> vulnerabilityIds);
}
