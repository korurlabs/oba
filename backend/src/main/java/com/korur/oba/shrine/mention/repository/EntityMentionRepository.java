package com.korur.oba.shrine.mention.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.mention.entity.EntityMention;

/**
 * Repository interface for {@link EntityMention} entity database operations.
 *
 * A source mentions a target once within an organization, enforced by the unique constraint
 * entity_mentions_uk.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Repository
public interface EntityMentionRepository
        extends JpaRepository<EntityMention, UUID>, JpaSpecificationExecutor<EntityMention> {
}
