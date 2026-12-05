package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceControlConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceControlMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlQueryService;
import com.korur.oba.apps.kazan.compliance.specification.ComplianceControlSpecification;

/**
 * Implementation of control read operations.
 *
 * All methods run within a read-only transaction and read only the controls of
 * the request's organization.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceControlQueryServiceImpl implements ComplianceControlQueryService {

    // The display order of findByOrganizationIdOrderByCategoryAscSortOrderAscNameAsc: PostgreSQL orders
    // the category enum as declared, and an ascending sort puts null, the uncategorized controls, last.
    private static final Sort LIST_SORT = Sort.by(ComplianceControlConstant.FIELD_CATEGORY,
            ComplianceControlConstant.FIELD_SORT_ORDER, ComplianceControlConstant.FIELD_NAME);

    private final ComplianceControlRepository controlRepository;
    private final ComplianceControlMapper controlMapper;

    @Override
    public List<ComplianceControlResponse> listControls(UUID organizationId, ComplianceControlQueryRequest query) {
        List<ComplianceControl> controls = controlRepository.findAll(
                ComplianceControlSpecification.filterBy(organizationId, query), LIST_SORT);
        return controlMapper.toResponses(controls);
    }
}
