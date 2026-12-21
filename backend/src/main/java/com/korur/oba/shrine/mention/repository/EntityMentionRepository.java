package com.korur.oba.shrine.mention.repository;

// 1. Framework-level
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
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
 * @updated 2026-12-21
 */
@Repository
public interface EntityMentionRepository
        extends JpaRepository<EntityMention, UUID>, JpaSpecificationExecutor<EntityMention> {

    /**
     * The mentions of one target within an organization, newest first with the id as tie-break, so
     * the "Mentioned in" list is stable across calls. The limit bounds the rows read for a target
     * that is mentioned very often. Served by the index entity_mentions_target_idx.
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
}
