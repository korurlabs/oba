package com.korur.oba.apps.kazan.dailyupdate.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.dailyupdate.dto.projection.DailyUpdateFirstPostProjection;
import com.korur.oba.apps.kazan.dailyupdate.entity.DailyUpdate;
import com.korur.oba.dojo.repository.SoftDeleteRepository;

/**
 * Repository interface for DailyUpdate entity database operations.
 *
 * Every read of an update goes through DailyUpdateSpecification, so that
 * visibility to the caller's colleagues is applied to single reads and to the
 * feed alike. Queries exclude soft-deleted updates through the Hibernate
 * soft-delete filter. Ticket lines are saved and removed through
 * DailyUpdate.items, so they have no repository of their own. The posting-time
 * report reads only creation times, never update content.
 */
@Repository
public interface DailyUpdateRepository extends SoftDeleteRepository<DailyUpdate, UUID>,
        JpaSpecificationExecutor<DailyUpdate> {

    /**
     * Finds, per author, the creation time of their first live update within
     * [from, to). Authors without such an update have no row. An edit does not
     * change creation time, so it never moves a post.
     *
     * @param authorIds IDs of the authors, not empty
     * @param from      window start, inclusive
     * @param to        window end, exclusive
     * @return one row per author with an update in the window
     */
    @Query(value = """
            SELECT d.author_id AS authorId,
                   MIN(d.created_at) AS firstPostedAt
            FROM kazan.daily_updates d
            WHERE d.deleted = false
              AND d.author_id IN (:authorIds)
              AND d.created_at >= :from
              AND d.created_at < :to
            GROUP BY d.author_id
            """, nativeQuery = true)
    List<DailyUpdateFirstPostProjection> findFirstPostsByAuthors(@Param("authorIds") Collection<UUID> authorIds,
                                                                 @Param("from") Instant from,
                                                                 @Param("to") Instant to);

    /**
     * Finds an author's first live update in an organization created at or after a moment. For an agent this is
     * its daily update card of the business day that starts at that moment, which its runs write.
     *
     * @param authorId       ID of the author
     * @param organizationId the organization the update was posted in
     * @param from           the start of the business day, inclusive
     * @return the oldest such update, empty when there is none
     */
    Optional<DailyUpdate> findFirstByAuthor_IdAndOrganizationIdAndCreatedAtGreaterThanEqualOrderByCreatedAtAsc(
            UUID authorId, UUID organizationId, Instant from);

    /**
     * Serialises one agent's card writes, notices and reminder until the caller's transaction ends, so two of
     * them at once, on several instances or on the async executor, cannot both find no card and post two cards of
     * one day.
     *
     * @param lockKey the key of the lock, derived from the agent's ID
     * @return always 1
     */
    @Query(value = "SELECT count(*) FROM (SELECT pg_advisory_xact_lock(hashtextextended(:lockKey, 0))) AS card_lock",
            nativeQuery = true)
    long lockAgentCard(@Param("lockKey") String lockKey);
}
