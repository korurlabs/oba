package com.korur.oba.shrine.mention.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.mention.entity.EntityMention;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.repository.EntityMentionRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Proves the constraints, indexes and delete rules of the entity mentions table against the migrated
 * PostgreSQL schema, with plain SQL so no application code can hide a gap in the schema.
 */
class EntityMentionMigrationIT extends ObaIntegrationTest {

    private static final String INSERT_MENTION = """
            INSERT INTO shrine.entity_mentions
                (id, source_type, source_id, target_type, target_id, organization_id, created_by_id)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            """;

    @Autowired
    private EntityMentionRepository entityMentionRepository;

    private UUID insertMention(UUID organizationId, String sourceType, UUID sourceId, String targetType,
                               UUID targetId, UUID createdById) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update(INSERT_MENTION, id, sourceType, sourceId, targetType, targetId, organizationId,
                createdById);
        return id;
    }

    private UUID insertUserMention(UUID organizationId, UUID sourceId, UUID targetId) {
        return insertMention(organizationId, "USER", sourceId, "USER", targetId, null);
    }

    @Test
    void insert_validRow_storesWithDefaults() {
        Organization organization = createOrganization();

        UUID id = insertUserMention(organization.getId(), UUID.randomUUID(), UUID.randomUUID());

        assertThat(count("SELECT count(*) FROM shrine.entity_mentions WHERE id = ? AND organization_id = ? "
                + "AND created_at IS NOT NULL AND updated_at IS NOT NULL", id, organization.getId()))
                .isEqualTo(1L);
    }

    @Test
    void insert_duplicate_failsOnUniqueKey() {
        Organization organization = createOrganization();
        UUID sourceId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        insertUserMention(organization.getId(), sourceId, targetId);

        assertThatThrownBy(() -> insertUserMention(organization.getId(), sourceId, targetId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("entity_mentions_uk");
    }

    @Test
    void insert_selfMention_failsOnNotSelfCheck() {
        Organization organization = createOrganization();
        UUID entityId = UUID.randomUUID();

        assertThatThrownBy(() -> insertUserMention(organization.getId(), entityId, entityId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("entity_mentions_not_self_ck");
    }

    @Test
    void insert_samePairInAnotherOrganization_succeeds() {
        UUID sourceId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        insertUserMention(createOrganization().getId(), sourceId, targetId);

        UUID id = insertUserMention(createOrganization().getId(), sourceId, targetId);

        assertThat(id).isNotNull();
    }

    @Test
    void insert_sameIdsWithDifferentTypes_succeeds() {
        Organization organization = createOrganization();
        UUID entityId = UUID.randomUUID();

        UUID id = insertMention(organization.getId(), "USER", entityId, "TICKET", entityId, null);

        assertThat(count("SELECT count(*) FROM shrine.entity_mentions WHERE id = ?", id)).isEqualTo(1L);
    }

    @Test
    void insert_unknownOrganization_failsOnOrganizationForeignKey() {
        assertThatThrownBy(() -> insertUserMention(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("entity_mentions_organization_id_fk");
    }

    @Test
    void insert_unknownCreator_failsOnCreatorForeignKey() {
        Organization organization = createOrganization();

        assertThatThrownBy(() -> insertMention(organization.getId(), "USER", UUID.randomUUID(), "USER",
                UUID.randomUUID(), UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("entity_mentions_created_by_id_fk");
    }

    @Test
    void deleteOrganization_removesItsMentions() {
        Organization organization = createOrganization();
        UUID id = insertUserMention(organization.getId(), UUID.randomUUID(), UUID.randomUUID());

        jdbcTemplate.update("DELETE FROM shrine.organizations WHERE id = ?", organization.getId());

        assertThat(count("SELECT count(*) FROM shrine.entity_mentions WHERE id = ?", id)).isZero();
    }

    @Test
    void deleteCreator_keepsTheMentionAndClearsCreatedBy() {
        User creator = createUser();
        UUID id = insertMention(createOrganization().getId(), "USER", UUID.randomUUID(), "USER",
                UUID.randomUUID(), creator.getId());

        jdbcTemplate.update("DELETE FROM shrine.users WHERE id = ?", creator.getId());

        assertThat(count("SELECT count(*) FROM shrine.entity_mentions WHERE id = ? AND created_by_id IS NULL",
                id)).isEqualTo(1L);
    }

    @Test
    void indexes_targetAndCreatedBy_exist() {
        long found = count("SELECT count(*) FROM pg_indexes WHERE schemaname = 'shrine' "
                + "AND tablename = 'entity_mentions' "
                + "AND indexname IN ('entity_mentions_target_idx', 'entity_mentions_created_by_id_idx')");

        assertThat(found).isEqualTo(2L);
    }

    @Test
    void repository_saveAndFind_roundTripsTheEntity() {
        Organization organization = createOrganization();
        UUID sourceId = UUID.randomUUID();
        UUID targetId = UUID.randomUUID();
        EntityMention built = EntityMention.builder()
                .organizationId(organization.getId())
                .sourceType(MentionEntityType.USER)
                .sourceId(sourceId)
                .targetType(MentionEntityType.USER)
                .targetId(targetId)
                .build();

        EntityMention saved = entityMentionRepository.saveAndFlush(built);

        EntityMention found = entityMentionRepository.findById(saved.getId()).orElseThrow();
        assertThat(found.getSourceType()).isEqualTo(MentionEntityType.USER);
        assertThat(found.getTargetType()).isEqualTo(MentionEntityType.USER);
        assertThat(found.getSourceId()).isEqualTo(sourceId);
        assertThat(found.getTargetId()).isEqualTo(targetId);
        assertThat(jdbcTemplate.queryForObject("SELECT source_type FROM shrine.entity_mentions WHERE id = ?",
                String.class, saved.getId())).isEqualTo("USER");
    }
}
