package com.korur.oba.apps.kazan.backup.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.dto.request.BackupRunQueryRequest;
import com.korur.oba.apps.kazan.backup.dto.response.BackupRunResponse;
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.backup.mapper.BackupRunMapper;
import com.korur.oba.apps.kazan.backup.repository.BackupRunRepository;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.apps.kazan.backup.service.BackupRunQueryService;
import com.korur.oba.apps.kazan.backup.specification.BackupRunSpecification;
import com.korur.oba.dojo.dto.SortResolver;

/**
 * Implementation of backup run read operations.
 *
 * All methods run within a read-only transaction and read only the runs of the request's
 * organization.
 *
 * The sort comes from the request, which offers only some fields and breaks ties by id
 * descending; see BackupRunQueryRequest.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BackupRunQueryServiceImpl implements BackupRunQueryService {

    private final BackupRunRepository runRepository;
    // Takes the source row lock that serializes a run reference with the source delete.
    private final BackupSourceRepository sourceRepository;
    private final BackupRunMapper runMapper;
    private final SortResolver sortResolver;

    @Override
    public Page<BackupRunResponse> listRuns(UUID organizationId, BackupRunQueryRequest query) {
        Pageable pageable = sortResolver.toPageable(query);
        Page<BackupRun> page = runRepository.findAll(BackupRunSpecification.filterBy(organizationId, query), pageable);
        return page.map(runMapper::toResponse);
    }

    @Override
    public Optional<BackupRun> findRun(UUID organizationId, UUID runId) {
        return runRepository.findByIdAndOrganizationId(runId, organizationId);
    }

    /**
     * Runs in the caller's read-write transaction because PostgreSQL refuses FOR UPDATE
     * inside the read-only transaction of this class.
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean lockLiveSource(UUID organizationId, UUID sourceId) {
        return sourceRepository.findByIdAndOrganizationIdForUpdate(sourceId, organizationId).isPresent();
    }
}
