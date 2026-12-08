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
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.backup.constant.service.BackupRunQueryServiceLogConstant.*;

import com.korur.oba.apps.kazan.backup.dto.request.BackupRunQueryRequest;
import com.korur.oba.apps.kazan.backup.dto.response.BackupRunListResponse;
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.backup.mapper.BackupRunMapper;
import com.korur.oba.apps.kazan.backup.repository.BackupRunRepository;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.apps.kazan.backup.service.BackupRunQueryService;
import com.korur.oba.apps.kazan.backup.specification.BackupRunSpecification;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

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

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(BackupRunQueryServiceImpl.class);

    private final BackupRunRepository runRepository;

    // Takes the source row lock that serializes a run reference with the source delete.
    private final BackupSourceRepository sourceRepository;

    private final BackupRunMapper runMapper;
    private final SortResolver sortResolver;

    // Records each list read.
    private final LoggingService loggingService;

    /**
     * Lists one page of the organization's runs.
     *
     * Step 1 - Read the page:
     * The filters, the page and the sort come from the request; the organization comes from the header, so runs
     * of another organization never show.
     *
     * Step 2 - Turn each run into its row:
     * The page keeps its size and total.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param query          the filters, the page and the sort
     * @return the page of run rows
     */
    @Override
    public Page<BackupRunListResponse> listRuns(UUID organizationId, BackupRunQueryRequest query) {
        // Record which organization asks for runs, and of which source when it names one.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RUNS_LISTING, organizationId, query.getSourceId());
        // The page and its order, as the request asks.
        Pageable pageable = sortResolver.toPageable(query);
        // The organization's runs that match the filters, one page of them.
        Page<BackupRun> runPage =
                runRepository.findAll(BackupRunSpecification.filterBy(organizationId, query), pageable);
        // One row per run, in the same order.
        Page<BackupRunListResponse> runList = runPage.map(runMapper::toListResponse);
        // Record how many runs the page holds and how many match in all.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, RUNS_LISTED, organizationId, runList.getNumberOfElements(),
                runList.getTotalElements());
        return runList;
    }

    /**
     * Purpose:
     * Finds a live run of the organization by ID.
     *
     * Bigger picture:
     * The read other domains use to cite a run; the repository lookup takes the
     * organization, so a run of another organization reads as absent.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param runId          the run
     * @return the run; empty when absent, deleted or of another organization
     */
    @Override
    public Optional<BackupRun> findRun(UUID organizationId, UUID runId) {
        return runRepository.findByIdAndOrganizationId(runId, organizationId);
    }

    /**
     * Purpose:
     * Finds the live runs of the organization among the given IDs.
     *
     * Bigger picture:
     * The batch read other domains use to show the runs they cite; the repository lookup
     * takes the organization, so a run of another organization reads as absent. No IDs
     * answer at once, so no query runs for nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param runIds         the runs
     * @return the runs found, in no particular order
     */
    @Override
    public List<BackupRun> findRunsByIds(UUID organizationId, Collection<UUID> runIds) {
        // An empty IN list is not valid SQL everywhere, and there is nothing to read.
        if (runIds.isEmpty()) {
            return new ArrayList<>();
        }
        return runRepository.findByOrganizationIdAndIdIn(organizationId, runIds);
    }

    /**
     * Background:
     * The source delete and an evidence write that cites a run must not interleave, so
     * both lock the source row first. Compliance reaches the lock through this query
     * service, which is the backup service it already uses for runs.
     *
     * The Problem:
     * The class runs in a read-only transaction, and PostgreSQL refuses SELECT ... FOR
     * UPDATE inside one.
     *
     * Troubleshoot:
     * A backup source service would be the natural owner, but injecting one into the
     * compliance evidence validator closes a bean cycle through the backup source
     * validator, which reads compliance evidence.
     *
     * Solution:
     * The method joins the caller's read-write transaction with MANDATORY propagation,
     * so the lock is held until the caller commits and a call outside a transaction
     * fails at once.
     *
     * @docType PROBLEM
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param sourceId       the source of the run
     * @return true when the source is live and now locked; false when it is deleted or of another organization
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean lockLiveSource(UUID organizationId, UUID sourceId) {
        return sourceRepository.findByIdAndOrganizationIdForUpdate(sourceId, organizationId).isPresent();
    }
}
