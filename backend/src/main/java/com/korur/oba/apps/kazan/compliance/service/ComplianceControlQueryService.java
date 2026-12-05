package com.korur.oba.apps.kazan.compliance.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlResponse;

/**
 * Read service of an organization's controls.
 */
public interface ComplianceControlQueryService {

    /**
     * Lists the organization's controls in display order: category in declaration
     * order with uncategorized controls last, then sort order, then name. The list
     * is not paged, because an organization has tens of controls.
     *
     * @param organizationId the organization of the request
     * @param query          the optional status filter
     * @return the matching controls
     */
    List<ComplianceControlResponse> listControls(UUID organizationId, ComplianceControlQueryRequest query);

    /**
     * Returns one control of the organization by its key, case ignored.
     *
     * @param organizationId the organization of the request
     * @param key            the key, such as KCTL-23 or kctl-23
     * @return the control
     */
    ComplianceControlResponse getControlByKey(UUID organizationId, String key);
}
