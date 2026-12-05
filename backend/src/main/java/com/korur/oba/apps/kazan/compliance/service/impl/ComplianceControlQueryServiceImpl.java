package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlQueryRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceControlMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlQueryService;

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

    @Override
    public List<ComplianceControlResponse> listControls(UUID organizationId, ComplianceControlQueryRequest query) {
        if (query.getKey() != null && !query.getKey().isBlank()) {
            // Keys are stored in upper case and unique per organization, so the
            // filter answers at most one control; the status filter still applies.
            String key = query.getKey().strip().toUpperCase(Locale.ROOT);
            return controlRepository.findByKeyAndOrganizationId(key, organizationId)
                    .filter(control -> query.getStatus() == null || control.getStatus() == query.getStatus())
                    .map(control -> List.of(controlMapper.toResponse(control)))
                    .orElseGet(List::of);
        }
        List<ComplianceControl> controls = query.getStatus() == null
                ? controlRepository.findByOrganizationIdOrderByCategoryAscSortOrderAscNameAsc(organizationId)
                : controlRepository.findByOrganizationIdAndStatusOrderByCategoryAscSortOrderAscNameAsc(
                        organizationId, query.getStatus());
        return controlMapper.toResponses(controls);
    }

}
