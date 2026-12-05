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
 * Read service of the compliance frameworks.
 */
public interface ComplianceFrameworkQueryService {

    /**
     * Lists the frameworks, each with the organization's readiness computed over all
     * its requirements whatever the filters.
     *
     * @param organizationId the organization of the request
     * @param query          the optional key filter, search and sort
     * @return the matching frameworks
     */
    List<ComplianceFrameworkResponse> listFrameworks(UUID organizationId, ComplianceFrameworkQueryRequest query);
}
