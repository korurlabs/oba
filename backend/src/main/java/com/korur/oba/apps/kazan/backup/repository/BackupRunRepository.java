package com.korur.oba.apps.kazan.backup.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.entity.BackupRun;

/**
 * Repository interface for {@link BackupRun} entity database operations.
 *
 * The list of the API goes through
 * {@link com.korur.oba.apps.kazan.backup.specification.BackupRunSpecification}, which scopes it
 * to the organization of the request.
 */
@Repository
public interface BackupRunRepository extends JpaRepository<BackupRun, UUID>, JpaSpecificationExecutor<BackupRun> {

    /**
     * Lists the Azure backup names already stored for a source, so a sync inserts only new ones.
     *
     * @param sourceId ID of the source
     * @return the stored names
     */
    @Query("SELECT r.externalName FROM BackupRun r WHERE r.sourceId = :sourceId")
    Set<String> findExternalNamesBySourceId(@Param("sourceId") UUID sourceId);

    /**
     * The completion time of the newest run stored for a source.
     *
     * @param sourceId ID of the source
     * @return the newest completion time, or empty when the source has no run
     */
    @Query("SELECT max(r.completedAt) FROM BackupRun r WHERE r.sourceId = :sourceId")
    Optional<Instant> findLatestCompletedAtBySourceId(@Param("sourceId") UUID sourceId);

    /**
     * Finds a run of the organization by ID.
     *
     * @param id             ID of the run
     * @param organizationId ID of the organization of the request
     * @return the run, or empty when the organization has no such run
     */
    Optional<BackupRun> findByIdAndOrganizationId(UUID id, UUID organizationId);
}
