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
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlDetailResponse;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlListResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceControlMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlQueryService;
import com.korur.oba.apps.kazan.compliance.specification.ComplianceControlSpecification;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceControlValidator;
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

    // Maps the controls to the list rows and the single control to its detail.
    private final ComplianceControlMapper controlMapper;

    // Loads one control of the organization and answers a missing or foreign one with 404.
    private final ComplianceControlValidator controlValidator;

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
     * @return the matching controls, as {@link ComplianceControlListResponse} rows
     */
    @Override
    public List<ComplianceControlListResponse> listControls(UUID organizationId, ComplianceControlQueryRequest query) {
        List<ComplianceControl> controls = controlRepository.findAll(
                ComplianceControlSpecification.filterBy(organizationId, query), sortResolver.toSort(query));
        return controlMapper.toListResponses(controls);
    }

    /**
     * Purpose:
     * Reads one control of the organization with its version and requirement IDs.
     *
     * Bigger picture:
     * Backs GET /kazan/compliance/controls/{controlId}, which an edit screen calls before
     * it shows the form. {@link ComplianceControlValidator#ensureControlExists} scopes the
     * read to the organization, and {@link ComplianceControlMapper#toDetailResponse} reads
     * the requirement IDs from the control's own link set inside this read-only
     * transaction.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param controlId      the control
     * @return the control's {@link ComplianceControlDetailResponse}
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the organization has
     *         no control with the ID
     */
    @Override
    public ComplianceControlDetailResponse getControl(UUID organizationId, UUID controlId) {
        ComplianceControl control = controlValidator.ensureControlExists(organizationId, controlId);
        return controlMapper.toDetailResponse(control);
    }
}
