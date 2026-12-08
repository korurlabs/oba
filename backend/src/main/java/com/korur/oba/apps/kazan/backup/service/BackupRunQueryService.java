package com.korur.oba.apps.kazan.backup.service;

// 1. Framework-level
import org.springframework.data.domain.Page;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.dto.request.BackupRunQueryRequest;
import com.korur.oba.apps.kazan.backup.dto.response.BackupRunListResponse;
import com.korur.oba.apps.kazan.backup.entity.BackupRun;

/**
 * Read service of the backup runs of an organization's sources.
 */
public interface BackupRunQueryService {

    /**
     * Lists one page of the organization's runs, newest start first unless the request sorts otherwise.
     *
     * @param organizationId the organization of the request
     * @param query          the page and the optional source, started-by, status and start filters
     * @return the page of runs
     */
    Page<BackupRunListResponse> listRuns(UUID organizationId, BackupRunQueryRequest query);

    /**
     * Purpose:
     * Finds a live run of the organization, for a domain that references runs, such as
     * compliance evidence.
     *
     * Bigger picture:
     * Other domains read runs only through this service, never through the backup
     * repositories, so a run of another organization or of a deleted source is absent
     * for them as well.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param runId          the run
     * @return the run; empty when absent or of another organization
     */
    Optional<BackupRun> findRun(UUID organizationId, UUID runId);

    /**
     * Purpose:
     * Finds the live runs of the organization among the given IDs.
     *
     * Bigger picture:
     * The batch form of {@link #findRun}: a domain that shows the runs it cites, such as
     * the compliance evidence register, reads them for a whole list in one query instead
     * of one per row. A run of another organization or a deleted one is absent.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param runIds         the runs; empty returns an empty list
     * @return the runs found, in no particular order
     */
    List<BackupRun> findRunsByIds(UUID organizationId, Collection<UUID> runIds);

    /**
     * Purpose:
     * Locks the row of a live source of the organization until the caller's transaction
     * ends, and tells whether the source is still live.
     *
     * Bigger picture:
     * A domain that writes a reference to a run, such as compliance evidence, takes this
     * lock before it checks the run again. The source delete takes the same lock before
     * its evidence check, so the two never interleave and live evidence never points at
     * a run that the delete hid. Must run inside a read-write transaction of the caller.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the organization of the request
     * @param sourceId       the source of the run
     * @return true when the source is live and now locked; false when it is deleted or of another organization
     */
    boolean lockLiveSource(UUID organizationId, UUID sourceId);
}
