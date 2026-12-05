package com.korur.oba.apps.kazan.backup.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.BackupRunConstant;
import com.korur.oba.apps.kazan.backup.dto.request.BackupRunQueryRequest;
import com.korur.oba.apps.kazan.backup.dto.response.BackupRunResponse;
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.backup.mapper.BackupRunMapper;
import com.korur.oba.apps.kazan.backup.repository.BackupRunRepository;
import com.korur.oba.apps.kazan.backup.service.BackupRunQueryService;
import com.korur.oba.apps.kazan.backup.specification.BackupRunSpecification;

/**
 * Implementation of backup run read operations.
 *
 * All methods run within a read-only transaction and read only the runs of the request's
 * organization.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BackupRunQueryServiceImpl implements BackupRunQueryService {

    // Newest first; the id keeps runs that completed at the same instant in a stable order across pages.
    private static final Sort LIST_SORT = Sort.by(Sort.Order.desc(BackupRunConstant.FIELD_COMPLETED_AT),
            Sort.Order.desc(BackupRunConstant.FIELD_ID));

    private final BackupRunRepository runRepository;
    private final BackupRunMapper runMapper;

    @Override
    public Page<BackupRunResponse> listRuns(UUID organizationId, BackupRunQueryRequest query) {
        Pageable pageable = PageRequest.of(query.getPage() - 1, query.getAmount(), LIST_SORT);
        Page<BackupRun> page = runRepository.findAll(BackupRunSpecification.filterBy(organizationId, query), pageable);
        return page.map(runMapper::toResponse);
    }
}
