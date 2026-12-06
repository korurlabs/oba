package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceFrameworkQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceFrameworkResponse;

/**
 * Purpose:
 * Read service of the compliance frameworks.
 *
 * Bigger picture:
 * Feeds the framework overview, where each framework shows how ready the
 * organization is for it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
public interface ComplianceFrameworkQueryService {

    /**
     * Purpose:
     * Lists the frameworks, each with the organization's readiness.
     *
     * Bigger picture:
     * The readiness is computed over all requirements of the framework whatever the
     * filters, so a search never changes the figure shown.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param query          the optional key filter, search and sort
     * @return the matching frameworks
     */
    List<ComplianceFrameworkResponse> listFrameworks(UUID organizationId, ComplianceFrameworkQueryRequest query);
}
