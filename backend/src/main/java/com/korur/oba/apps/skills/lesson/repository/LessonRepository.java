package com.korur.oba.apps.skills.lesson.repository;

// 1. Framework-level
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.lesson.dto.projection.LessonDeliveryProjection;
import com.korur.oba.apps.skills.lesson.dto.projection.LessonDeliveryStateProjection;
import com.korur.oba.apps.skills.lesson.entity.Lesson;
import com.korur.oba.apps.skills.lesson.enums.LessonStatus;

@Repository
public interface LessonRepository extends JpaRepository<Lesson, UUID>, JpaSpecificationExecutor<Lesson> {

    Optional<Lesson> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /**
     * Bounds every later statement of the current transaction in PostgreSQL itself. set_config with
     * true as its last argument is SET LOCAL in a form that takes a parameter: the setting ends with
     * the transaction, commit or rollback, so it never stays on a pooled connection. PostgreSQL
     * cancels a statement past the limit with SQLSTATE 57014, the same cancel as the JDBC time limit.
     * The setting holds for the rest of the transaction it runs in, so it belongs at the start of a
     * read that opens its own transaction.
     *
     * @param timeout the limit as statement_timeout reads it, such as 5s
     * @return the setting as PostgreSQL now holds it
     */
    @Query(value = "SELECT set_config('statement_timeout', :timeout, true)", nativeQuery = true)
    String limitStatementTime(@Param("timeout") String timeout);

    /** The repositories that have lessons, for the list's filter options. */
    @Query("SELECT DISTINCT l.repositoryId FROM Lesson l WHERE l.organizationId = :organizationId AND l.repositoryId IS NOT NULL")
    List<UUID> findDistinctRepositoryIds(@Param("organizationId") UUID organizationId);

    /** The authors of lessons, for the list's filter options. */
    @Query("SELECT DISTINCT l.userId FROM Lesson l WHERE l.organizationId = :organizationId")
    List<UUID> findDistinctUserIds(@Param("organizationId") UUID organizationId);

    /**
     * One page of the lessons a checkout reads, newest first with the id as tie-breaker and without
     * its body, so that the text of each lesson never travels at session start. The order is part of
     * the query, so the pageable passed in carries only the page and its size.
     *
     * It filters on the status exactly as {@link #findDeliveryState} does, so the count and the ETag
     * always describe the lessons the pages hold.
     *
     * @param organizationId the organization of the machine token
     * @param repositoryId   the repository of the checkout, or null when the remote is unknown
     * @param status         the status delivered, always {@link LessonStatus#APPROVED}
     * @param page           the page and its size, unsorted
     * @return the page of the lessons of the repository and the organization-wide ones
     */
    @Query("""
            SELECT l.id AS id, l.title AS title, l.repositoryId AS repositoryId, l.updatedAt AS updatedAt
            FROM Lesson l
            WHERE l.organizationId = :organizationId
              AND (l.repositoryId = :repositoryId OR l.repositoryId IS NULL)
              AND l.status = :status
            ORDER BY l.createdAt DESC, l.id DESC
            """)
    List<LessonDeliveryProjection> findDeliveryLessons(@Param("organizationId") UUID organizationId,
            @Param("repositoryId") UUID repositoryId, @Param("status") LessonStatus status, Pageable page);

    /**
     * Counts the lessons a checkout reads and digests them in the database, so that the ETag of
     * every page costs one row on the wire instead of every lesson. The digest is the SHA-256 of one
     * line per lesson, its id and the epoch of its updatedAt, ordered by id: an add or a delete
     * changes the lines, and an edit or a move changes updatedAt. The epoch keeps the text the same
     * whatever time zone the connection uses. An approval or a retirement adds or removes a line, so
     * it changes the digest like an add or a delete.
     *
     * It filters on the status exactly as {@link #findDeliveryLessons} does.
     *
     * @param organizationId the organization of the machine token
     * @param repositoryId   the repository of the checkout, or null when the remote is unknown
     * @param status         the name of the status delivered, always {@link LessonStatus#APPROVED}
     * @return the count and the 64 lower-case hex digest; an empty set digests the empty text
     */
    @Query(value = """
            SELECT COUNT(*) AS total,
                   encode(sha256(convert_to(COALESCE(string_agg(
                       CAST(l.id AS text) || ':' || CAST(extract(epoch FROM l.updated_at) AS text),
                       chr(10) ORDER BY l.id), ''), 'UTF8')), 'hex') AS digest
            FROM skills.lessons l
            WHERE l.organization_id = :organizationId
              AND (l.repository_id = :repositoryId OR l.repository_id IS NULL)
              AND l.status = CAST(:status AS lesson_lesson_status_enum)
            """, nativeQuery = true)
    LessonDeliveryStateProjection findDeliveryState(@Param("organizationId") UUID organizationId,
            @Param("repositoryId") UUID repositoryId, @Param("status") String status);
}
