package com.korur.oba.apps.kazan.backup.service;

// 1. Framework-level
import org.springframework.data.domain.Page;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.dto.request.BackupRunQueryRequest;
import com.korur.oba.apps.kazan.backup.dto.response.BackupRunResponse;
import com.korur.oba.apps.kazan.backup.entity.BackupRun;

/**
 * Read service of the backup runs of an organization's sources.
 */
public interface BackupRunQueryService {

    /**
     * Lists one page of the organization's runs, newest completion first.
     *
     * @param organizationId the organization of the request
     * @param query          the page and the optional source, kind and completion filters
     * @return the page of runs
     */
    Page<BackupRunResponse> listRuns(UUID organizationId, BackupRunQueryRequest query);

    /**
     * Finds a run of the organization, for a domain that references runs, such as
     * compliance evidence.
     *
     * @param organizationId the organization of the request
     * @param runId          the run
     * @return the run; empty when absent or of another organization
     */
    Optional<BackupRun> findRun(UUID organizationId, UUID runId);
}
