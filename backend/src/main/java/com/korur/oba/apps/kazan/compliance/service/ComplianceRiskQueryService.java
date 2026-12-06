package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskListResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;

/**
 * Purpose:
 * Read service of an organization's risk register.
 *
 * Bigger picture:
 * Called by {@link com.korur.oba.apps.kazan.compliance.controller.ComplianceRiskController} for the register
 * list, and by {@link ComplianceRiskService} to answer a write with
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
    List<ComplianceRiskListResponse> listRisks(UUID organizationId, ComplianceRiskQueryRequest query);

    /**
     * Purpose:
     * Builds the detail response of one risk of the organization, with its links, derived controls and last
     * editor, for the answer of a write.
     *
     * Bigger picture:
     * Lets a write answer with everything the edit screen needs: the fields of a list row plus
     * its version and the sorted IDs of its assets, requirements and vulnerabilities, so the client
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
}
