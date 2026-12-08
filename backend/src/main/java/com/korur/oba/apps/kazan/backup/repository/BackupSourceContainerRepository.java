package com.korur.oba.apps.kazan.backup.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.dto.projection.BackupSourceContainerCountProjection;
import com.korur.oba.apps.kazan.backup.entity.BackupSourceContainer;

/**
 * Purpose:
 * Database operations of {@link BackupSourceContainer}.
 *
 * Bigger picture:
 * The containers of a source are replaced as a whole by each successful check, so they are hard
 * deleted and inserted again; reads go through the source, which the caller has already scoped to
 * the organization of the request.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Repository
public interface BackupSourceContainerRepository extends JpaRepository<BackupSourceContainer, UUID>,
        JpaSpecificationExecutor<BackupSourceContainer> {

    /**
     * Purpose:
     * Lists the containers of a source by name.
     *
     * Bigger picture:
     * The source detail shows the containers the last check found, each with whether the vault
     * copies it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param sourceId ID of the source
     * @return the containers, by name
     */
    List<BackupSourceContainer> findBySourceIdOrderByNameAsc(UUID sourceId);

    /**
     * Purpose:
     * Counts the containers of each of the given sources.
     *
     * Bigger picture:
     * The source list shows how many containers each storage account has, in one grouped query for
     * the whole list. A source without containers has no row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param sourceIds IDs of the sources, not empty
     * @return one count per source that has containers
     */
    @Query("SELECT c.sourceId AS sourceId, count(c) AS containerCount FROM BackupSourceContainer c "
            + "WHERE c.sourceId IN :sourceIds GROUP BY c.sourceId")
    List<BackupSourceContainerCountProjection> countBySourceIdIn(@Param("sourceIds") Collection<UUID> sourceIds);

    /**
     * Purpose:
     * Deletes every container of a source.
     *
     * Bigger picture:
     * A check replaces the containers as a whole. The old rows are deleted in the database before
     * the new ones are inserted, so the inserts never meet the unique source and name of an old row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param sourceId ID of the source
     * @return the number of containers deleted
     */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("DELETE FROM BackupSourceContainer c WHERE c.sourceId = :sourceId")
    int deleteBySourceId(@Param("sourceId") UUID sourceId);
}
