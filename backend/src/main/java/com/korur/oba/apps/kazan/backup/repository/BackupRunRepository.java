package com.korur.oba.apps.kazan.backup.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.backup.enums.BackupRunStatus;
import com.korur.oba.dojo.repository.SoftDeleteRepository;

/**
 * Purpose:
 * Database operations of {@link BackupRun}.
 *
 * Bigger picture:
 * The list of the API goes through
 * {@link com.korur.oba.apps.kazan.backup.specification.BackupRunSpecification}, which
 * scopes it to the organization of the request. Runs are soft deleted, and every query
 * here, derived, JPQL or criteria, leaves deleted runs out through the Hibernate
 * soft-delete restriction; only {@link #softDeleteBySourceId} writes the flag.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-08
 */
@Repository
public interface BackupRunRepository extends SoftDeleteRepository<BackupRun, UUID>,
        JpaSpecificationExecutor<BackupRun> {

    /**
     * Lists the Azure backup names already stored for a source, so a sync inserts only new ones.
     *
     * @param sourceId ID of the source
     * @return the stored names
     */
    @Query("SELECT r.externalName FROM BackupRun r WHERE r.sourceId = :sourceId")
    Set<String> findExternalNamesBySourceId(@Param("sourceId") UUID sourceId);

    /**
     * Purpose:
     * Lists the live runs of a source.
     *
     * Bigger picture:
     * A check of a storage account meets each backup job Azure lists with its stored run by name, so a
     * new job becomes a run and a run in progress takes Azure's later state.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param sourceId ID of the source
     * @return the runs, in no particular order
     */
    List<BackupRun> findBySourceId(UUID sourceId);

    /**
     * Purpose:
     * The finish time of the newest run in the given status stored for a source.
     *
     * Bigger picture:
     * Asked with {@link BackupRunStatus#COMPLETED}, it is the source's latest backup: a failed run or
     * one in progress is no backup, and it stays known after Azure drops older backups. The status is
     * a bound parameter, not a JPQL enum literal, because Hibernate renders such a literal with a cast
     * to a Postgres type named after the Java enum, which does not exist.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-08
     * @param sourceId ID of the source
     * @param status   status of the runs that count
     * @return the newest finish time, or empty when the source has no run in that status
     */
    @Query("SELECT max(r.finishedAt) FROM BackupRun r WHERE r.sourceId = :sourceId AND r.status = :status")
    Optional<Instant> findLatestFinishedAtBySourceIdAndStatus(@Param("sourceId") UUID sourceId,
            @Param("status") BackupRunStatus status);

    /**
     * Purpose:
     * Finds the newest finished run of a source, successful or not.
     *
     * Bigger picture:
     * A failed last copy needs attention even while an older backup is recent enough, so the health
     * of a source reads its newest finished run.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param sourceId ID of the source
     * @return the newest finished run, or empty when no run of the source has finished
     */
    Optional<BackupRun> findFirstBySourceIdAndFinishedAtIsNotNullOrderByFinishedAtDesc(UUID sourceId);

    /**
     * Purpose:
     * Finds a live run of the organization by ID.
     *
     * Bigger picture:
     * Domains that cite a run, such as compliance evidence, read it through this lookup,
     * so a run of another organization or of a deleted source reads as absent.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param id             ID of the run
     * @param organizationId ID of the organization of the request
     * @return the run, or empty when the organization has no such run
     */
    Optional<BackupRun> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Purpose:
     * Finds the live runs of the organization among the given IDs.
     *
     * Bigger picture:
     * Lets a domain that cites runs, such as compliance evidence, read the runs of a whole
     * list in one query; a run of another organization or a deleted one is left out.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId ID of the organization of the request
     * @param ids            IDs of the runs, not empty
     * @return the runs found, in no particular order
     */
    List<BackupRun> findByOrganizationIdAndIdIn(UUID organizationId, Collection<UUID> ids);

    /**
     * Purpose:
     * Marks every live run of a source deleted.
     *
     * Bigger picture:
     * Runs go with their source. The rows stay, so evidence that cited a run and was
     * deleted itself keeps a valid reference. The source delete marks the source first,
     * which waits for a sync that holds the source row, so the runs that sync stored are
     * marked here too.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param sourceId ID of the deleted source
     * @return the number of runs marked deleted
     */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE kazan.backup_runs
            SET deleted = TRUE
            WHERE source_id = :sourceId AND deleted = FALSE
            """, nativeQuery = true)
    int softDeleteBySourceId(@Param("sourceId") UUID sourceId);
}
