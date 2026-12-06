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
 * Implementation of control read operations.
 *
 * All methods run within a read-only transaction and read only the controls of
 * the request's organization.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ComplianceControlQueryServiceImpl implements ComplianceControlQueryService {

    private final ComplianceControlRepository controlRepository;
    private final ComplianceControlMapper controlMapper;
    private final SortResolver sortResolver;

    @Override
    public List<ComplianceControlResponse> listControls(UUID organizationId, ComplianceControlQueryRequest query) {
        List<ComplianceControl> controls = controlRepository.findAll(
                ComplianceControlSpecification.filterBy(organizationId, query), sortResolver.toSort(query));
        return controlMapper.toResponses(controls);
    }
}
