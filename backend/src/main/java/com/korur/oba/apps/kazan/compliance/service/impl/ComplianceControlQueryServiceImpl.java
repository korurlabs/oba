package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceControlMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlQueryService;
import com.korur.oba.apps.kazan.compliance.specification.ComplianceControlSpecification;
import com.korur.oba.dojo.dto.SortResolver;

/**
 * Purpose:
 * Implements {@link ComplianceControlQueryService}: reads an organization's controls.
 *
 * Bigger picture:
 * All methods run within a read-only transaction and read only the controls of
 * the request's organization, through {@link ComplianceControlSpecification}, so one
 * organization never sees another's controls. The organization role is checked once
 * per request by the access interceptor
 * ({@link com.korur.oba.dojo.security.interceptor.RequiredUserAccessInterceptor}).
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceControlQueryServiceImpl implements ComplianceControlQueryService {

    // Reads the controls that match the filters.
    private final ComplianceControlRepository controlRepository;

    // Maps the controls to the response rows.
    private final ComplianceControlMapper controlMapper;

    // Turns the request's sortBy and sortDirection into a whitelisted sort.
    private final SortResolver sortResolver;

    /**
     * Purpose:
     * Lists the organization's controls that match the query, in the requested order.
     *
     * Bigger picture:
     * Backs the Controls page and the CLI control list. The filters come from
     * {@link ComplianceControlSpecification#filterBy}, which always scopes the query to
     * the organization, and the sort from the whitelisting {@link SortResolver}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param query          the optional status and key filters, search and sort
     * @return the matching controls
     */
    @Override
    public List<ComplianceControlResponse> listControls(UUID organizationId, ComplianceControlQueryRequest query) {
        List<ComplianceControl> controls = controlRepository.findAll(
                ComplianceControlSpecification.filterBy(organizationId, query), sortResolver.toSort(query));
        return controlMapper.toResponses(controls);
    }
}
