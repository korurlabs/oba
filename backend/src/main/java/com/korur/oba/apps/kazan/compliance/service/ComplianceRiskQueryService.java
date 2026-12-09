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
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskListResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;

/**
 * Purpose:
 * Read service of an organization's risk register.
 *
 * Bigger picture:
 * Called by {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceRiskController} for the register
 * list and the single read, and by {@link ComplianceRiskService} to answer a write with
 * the {@link com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskDetailResponse} an edit screen needs.
 * Reads only.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public interface ComplianceRiskQueryService {

    /**
     * Purpose:
     * Lists the risks of the organization with their level, assets, controls, derived requirements and
     * vulnerabilities. Not paged: a register holds tens of risks.
     *
     * Bigger picture:
     * Feeds the risk register; the level is derived from the score, and the requirements from the
     * controls chosen to treat the risk.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param query the optional filters and the sort
     * @return the matching risks
     */
    List<ComplianceRiskListResponse> listRisks(UUID organizationId, ComplianceRiskQueryRequest query);

    /**
     * Purpose:
     * Builds the detail response of one risk of the organization, with its links, derived requirements and
     * last editor, for the answer of a write.
     *
     * Bigger picture:
     * Lets a write answer with everything the edit screen needs: the fields of a list row plus
     * its version and the sorted IDs of its assets, controls and vulnerabilities, so the client
     * can send its next update without reading the risk again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param risk the risk
     * @return the detail response
     */
    ComplianceRiskDetailResponse toDetailResponse(UUID organizationId, ComplianceRisk risk);

    /**
     * Purpose:
     * Reads one risk of the organization with its version and the IDs of its assets,
     * controls and vulnerabilities.
     *
     * Bigger picture:
     * Feeds the edit screen of a risk, which sends the version and the ID lists of the
     * {@link ComplianceRiskDetailResponse} back with its update. A risk of another
     * organization or a deleted one reads as missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param riskId         the risk
     * @return the risk's detail
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the organization has
     *         no live risk with the ID
     */
    ComplianceRiskDetailResponse getRisk(UUID organizationId, UUID riskId);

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

    /**
     * Purpose:
     * Reads the live risks of the organization among the given IDs, by risk number.
     *
     * Bigger picture:
     * Lets the ticket domain check and link the risks a DRILL ticket proves: an ID that is missing from the answer
     * is no live risk of the organization. Performs no access check.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param ids the risk IDs; empty answers without a query
     * @return the live risks of the organization found, by number; a deleted, foreign or unknown ID is absent
     */
    List<ComplianceRisk> getEntitiesByIds(UUID organizationId, Collection<UUID> ids);
}
