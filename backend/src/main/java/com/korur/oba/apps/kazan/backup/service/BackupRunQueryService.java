package com.korur.oba.apps.kazan.backup.service;

// 1. Framework-level
import org.springframework.data.domain.Page;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.dto.request.BackupRunQueryRequest;
import com.korur.oba.apps.kazan.backup.dto.response.BackupRunResponse;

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
}
