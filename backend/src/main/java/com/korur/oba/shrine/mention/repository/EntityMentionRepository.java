package com.korur.oba.shrine.mention.repository;

// 1. Framework-level
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.mention.constant.MentionConstant;
import com.korur.oba.shrine.mention.entity.EntityMention;
import com.korur.oba.shrine.mention.enums.MentionEntityType;

/**
 * Repository interface for {@link EntityMention} entity database operations.
 *
 * A source mentions a target once within an organization, enforced by the unique constraint
 * entity_mentions_uk.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@Repository
public interface EntityMentionRepository
        extends JpaRepository<EntityMention, UUID>, JpaSpecificationExecutor<EntityMention> {

    /**
     * Mentions of one target in an organization, newest first, then by id, bounded; uses entity_mentions_target_idx.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization the target belongs to
     * @param targetType     the kind of entity that is mentioned
     * @param targetId       the entity that is mentioned
     * @param limit          the maximum number of rows to return
     * @return the mentions of the target, newest first
     */
    List<EntityMention> findByOrganizationIdAndTargetTypeAndTargetIdOrderByCreatedAtDescIdDesc(
            UUID organizationId, MentionEntityType targetType, UUID targetId, Limit limit);

    /**
     * Every mention that one source of an organization holds, in no particular order; uses entity_mentions_uk.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization the source belongs to
     * @param sourceType     the kind of entity whose text holds the mentions
     * @param sourceId       the entity whose text holds the mentions
     * @return the mentions of the source, empty when it has none
     */
    List<EntityMention> findByOrganizationIdAndSourceTypeAndSourceId(
            UUID organizationId, MentionEntityType sourceType, UUID sourceId);

    /**
     * Every mention that the given sources of an organization hold, by position; uses entity_mentions_uk. A
     * position counts per target type, so the target type and the id only keep the order stable.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization the sources belong to
     * @param sourceType     the kind of entity whose text holds the mentions
     * @param sourceIds      the entities whose text holds the mentions, bounded by the caller
     * @return the mentions of all the sources together, empty when they have none
     */
    List<EntityMention> findByOrganizationIdAndSourceTypeAndSourceIdInOrderByPositionAscTargetTypeAscIdAsc(
            UUID organizationId, MentionEntityType sourceType, Collection<UUID> sourceIds);

    /**
     * Serialises the syncs of one source until the caller's transaction ends, so parallel saves of the
     * same source cannot both rebuild its mentions from the same old rows. Works before any row exists.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param lockKey the key of the lock, built from {@link MentionConstant#SYNC_LOCK_KEY}
     * @return always 1
     */
    @Query(value = "SELECT count(*) FROM (SELECT pg_advisory_xact_lock(hashtextextended(:lockKey, 0))) AS sync_lock",
            nativeQuery = true)
    long lockSource(@Param("lockKey") String lockKey);
}
