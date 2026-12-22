package com.korur.oba.shrine.mention.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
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
 * Purpose:
 * Proves the constraints, indexes and delete rules of the entity mentions table against the migrated
 * PostgreSQL schema, with plain SQL so no application code can hide a gap in the schema.
 *
 * Bigger picture:
 * Mentions are rebuilt from the source text and hard deleted, so the database alone keeps a source from
 * mentioning a target twice or itself, and removes or keeps mentions when their organization or author
 * goes. The snapshot columns must also accept rows written without them, as a release that does not know
 * them writes. Each test makes its own organization and random ids, so a database shared with other tests
 * is not disturbed.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@DisplayName("The entity mentions table in the migrated schema")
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

    /**
     * Purpose:
     * Groups the checks of the defaults, the unique key and the check constraint of a mention row.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Storing a mention under the table's constraints")
    class Constraints {

        @Test
        @DisplayName("A valid mention is stored with its organization and both timestamps filled in")
        void validRow_isStoredWithDefaults() {
            // Arrange: an organization the mention belongs to.
            Organization organization = createOrganization();

            // Act: a user mentions another user in that organization.
            UUID id = insertUserMention(organization.getId(), UUID.randomUUID(), UUID.randomUUID());

            // Assert: the row exists with its organization, and created_at and updated_at are set.
            assertThat(count("SELECT count(*) FROM shrine.entity_mentions WHERE id = ? AND organization_id = ? "
                    + "AND created_at IS NOT NULL AND updated_at IS NOT NULL", id, organization.getId()))
                    .isEqualTo(1L);
        }

        @Test
        @DisplayName("A source cannot mention the same target twice within an organization")
        void duplicate_isRefusedByTheUniqueKey() {
            // Arrange
            // An organization where a source already mentions a target.
            Organization organization = createOrganization();
            UUID sourceId = UUID.randomUUID();
            UUID targetId = UUID.randomUUID();
            insertUserMention(organization.getId(), sourceId, targetId);

            // Act and Assert: the same mention is stored again and the unique key refuses it.
            assertThatThrownBy(() -> insertUserMention(organization.getId(), sourceId, targetId))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("entity_mentions_uk");
        }

        @Test
        @DisplayName("An entity cannot mention itself")
        void selfMention_isRefusedByTheNotSelfCheck() {
            // Arrange: an organization and one entity.
            Organization organization = createOrganization();
            UUID entityId = UUID.randomUUID();

            // Act and Assert: the entity mentions itself and the check constraint refuses it.
            assertThatThrownBy(() -> insertUserMention(organization.getId(), entityId, entityId))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("entity_mentions_not_self_ck");
        }

        @Test
        @DisplayName("The same source and target may be mentioned again in another organization")
        void samePairInAnotherOrganization_isStored() {
            // Arrange
            // A source already mentions a target in one organization.
            UUID sourceId = UUID.randomUUID();
            UUID targetId = UUID.randomUUID();
            insertUserMention(createOrganization().getId(), sourceId, targetId);

            // Act: the same pair is stored in a second organization.
            UUID id = insertUserMention(createOrganization().getId(), sourceId, targetId);

            // Assert: the second mention is stored.
            assertThat(id).isNotNull();
        }

        @Test
        @DisplayName("The same id as source and target is not a self mention when the types differ")
        void sameIdsWithDifferentTypes_isStored() {
            // Arrange: an organization and one id used for two kinds of entity.
            Organization organization = createOrganization();
            UUID entityId = UUID.randomUUID();

            // Act: a user mentions a ticket that shares its id.
            UUID id = insertMention(organization.getId(), "USER", entityId, "TICKET", entityId, null);

            // Assert: the mention is stored.
            assertThat(count("SELECT count(*) FROM shrine.entity_mentions WHERE id = ?", id)).isEqualTo(1L);
        }
    }

    /**
     * Purpose:
     * Groups the checks of the broadcast flag, label and position that a mention row keeps.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @Nested
    @DisplayName("Keeping the snapshot of a mention")
    class SnapshotColumns {

        @Test
        @DisplayName("A row written without the snapshot columns is direct, unlabelled and at position 0")
        void rowWithoutSnapshotColumns_getsTheDefaults() {
            // Arrange: an organization the mention belongs to.
            Organization organization = createOrganization();

            // Act: the row is inserted without naming the three columns.
            UUID id = insertUserMention(organization.getId(), UUID.randomUUID(), UUID.randomUUID());

            // Assert: the database filled the defaults.
            assertThat(count("SELECT count(*) FROM shrine.entity_mentions WHERE id = ? AND via_broadcast = FALSE "
                    + "AND target_label IS NULL AND position = 0", id)).isEqualTo(1L);
        }

        @Test
        @DisplayName("A negative position is refused")
        void negativePosition_isRefusedByThePositionCheck() {
            // Arrange: a stored mention.
            UUID id = insertUserMention(createOrganization().getId(), UUID.randomUUID(), UUID.randomUUID());

            // Act and Assert: its position is set below zero and the check constraint refuses it.
            assertThatThrownBy(() -> jdbcTemplate.update(
                    "UPDATE shrine.entity_mentions SET position = -1 WHERE id = ?", id))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("entity_mentions_position_ck");
        }

        @Test
        @DisplayName("A label of 600 characters is stored")
        void labelOf600Characters_isStored() {
            // Arrange: a stored mention and the longest label the column takes.
            UUID id = insertUserMention(createOrganization().getId(), UUID.randomUUID(), UUID.randomUUID());
            String label = "a".repeat(600);

            // Act
            jdbcTemplate.update("UPDATE shrine.entity_mentions SET target_label = ? WHERE id = ?", label, id);

            // Assert: nothing was cut.
            assertThat(jdbcTemplate.queryForObject("SELECT target_label FROM shrine.entity_mentions WHERE id = ?",
                    String.class, id)).isEqualTo(label);
        }

        @Test
        @DisplayName("A label of 601 characters is refused")
        void labelOf601Characters_isRefused() {
            // Arrange: a stored mention and a label one character too long.
            UUID id = insertUserMention(createOrganization().getId(), UUID.randomUUID(), UUID.randomUUID());
            String label = "a".repeat(601);

            // Act and Assert: the column refuses the label instead of cutting it.
            assertThatThrownBy(() -> jdbcTemplate.update(
                    "UPDATE shrine.entity_mentions SET target_label = ? WHERE id = ?", label, id))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("character varying(600)");
        }

        @Test
        @DisplayName("The broadcast flag, label and position saved on an entity read back unchanged")
        void savedSnapshotFields_readBackThroughTheRepository() {
            // Arrange: a mention with all three fields away from their defaults.
            EntityMention built = EntityMention.builder()
                    .organizationId(createOrganization().getId())
                    .sourceType(MentionEntityType.USER)
                    .sourceId(UUID.randomUUID())
                    .targetType(MentionEntityType.USER)
                    .targetId(UUID.randomUUID())
                    .viaBroadcast(true)
                    .targetLabel("Ada Lovelace")
                    .position(3)
                    .build();

            // Act: the mention is saved and read again from the database.
            EntityMention saved = entityMentionRepository.saveAndFlush(built);
            EntityMention found = entityMentionRepository.findById(saved.getId()).orElseThrow();

            // Assert
            assertThat(found.isViaBroadcast()).isTrue();
            assertThat(found.getTargetLabel()).isEqualTo("Ada Lovelace");
            assertThat(found.getPosition()).isEqualTo(3);
        }
    }

    /**
     * Purpose:
     * Groups the checks of the foreign keys to the organization and the author, and what deleting each
     * does to a mention.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Linking a mention to its organization and author")
    class ForeignKeysAndDeleteRules {

        @Test
        @DisplayName("A mention in an organization that does not exist is refused")
        void unknownOrganization_isRefusedByTheOrganizationForeignKey() {
            // Arrange: no organization is created, so a random id names none.
            UUID unknownOrganizationId = UUID.randomUUID();

            // Act and Assert: the mention is stored and the organization foreign key refuses it.
            assertThatThrownBy(() -> insertUserMention(unknownOrganizationId, UUID.randomUUID(), UUID.randomUUID()))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("entity_mentions_organization_id_fk");
        }

        @Test
        @DisplayName("A mention written by a user who does not exist is refused")
        void unknownCreator_isRefusedByTheCreatorForeignKey() {
            // Arrange: an organization, and a random author id that names no user.
            Organization organization = createOrganization();

            // Act and Assert: the mention is stored and the author foreign key refuses it.
            assertThatThrownBy(() -> insertMention(organization.getId(), "USER", UUID.randomUUID(), "USER",
                    UUID.randomUUID(), UUID.randomUUID()))
                    .isInstanceOf(DataIntegrityViolationException.class)
                    .hasMessageContaining("entity_mentions_created_by_id_fk");
        }

        @Test
        @DisplayName("Deleting an organization removes its mentions")
        void organizationDeleted_removesItsMentions() {
            // Arrange: an organization with one mention.
            Organization organization = createOrganization();
            UUID id = insertUserMention(organization.getId(), UUID.randomUUID(), UUID.randomUUID());

            // Act: the organization is deleted.
            jdbcTemplate.update("DELETE FROM shrine.organizations WHERE id = ?", organization.getId());

            // Assert: the mention is gone with it.
            assertThat(count("SELECT count(*) FROM shrine.entity_mentions WHERE id = ?", id)).isZero();
        }

        @Test
        @DisplayName("Deleting the author keeps the mention and clears who wrote it")
        void creatorDeleted_keepsTheMentionAndClearsCreatedBy() {
            // Arrange: a mention written by a user.
            User creator = createUser();
            UUID id = insertMention(createOrganization().getId(), "USER", UUID.randomUUID(), "USER",
                    UUID.randomUUID(), creator.getId());

            // Act: the author is deleted.
            jdbcTemplate.update("DELETE FROM shrine.users WHERE id = ?", creator.getId());

            // Assert: the mention remains, with no author.
            assertThat(count("SELECT count(*) FROM shrine.entity_mentions WHERE id = ? AND created_by_id IS NULL",
                    id)).isEqualTo(1L);
        }
    }

    /**
     * Purpose:
     * Groups the checks of the indexes that serve the lookups by target and by author.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Finding mentions by target and by author")
    class Indexes {

        @Test
        @DisplayName("The table has an index on the target and one on the author")
        void targetAndCreatedByIndexes_exist() {
            // Arrange: the migration has run, so the indexes are already in the schema.

            // Act: the two indexes are looked up in the catalog.
            long foundIndexes = count("SELECT count(*) FROM pg_indexes WHERE schemaname = 'shrine' "
                    + "AND tablename = 'entity_mentions' "
                    + "AND indexname IN ('entity_mentions_target_idx', 'entity_mentions_created_by_id_idx')");

            // Assert: both exist.
            assertThat(foundIndexes).isEqualTo(2L);
        }
    }

    /**
     * Purpose:
     * Groups the checks of the JPA mapping of {@link EntityMention} onto the migrated table.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Saving and reading a mention through the repository")
    class JpaMapping {

        @Test
        @DisplayName("A saved mention reads back with its types and ids, and its type is stored as text")
        void savedMention_readsBackWithItsTypesAndIds() {
            // Arrange: a user mention in an organization, built as an entity.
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

            // Act: the mention is saved through the repository.
            EntityMention saved = entityMentionRepository.saveAndFlush(built);

            // Assert
            // The mention reads back with the same types and ids.
            EntityMention found = entityMentionRepository.findById(saved.getId()).orElseThrow();
            assertThat(found.getSourceType()).isEqualTo(MentionEntityType.USER);
            assertThat(found.getTargetType()).isEqualTo(MentionEntityType.USER);
            assertThat(found.getSourceId()).isEqualTo(sourceId);
            assertThat(found.getTargetId()).isEqualTo(targetId);
            // The type column holds the enum name as text.
            assertThat(jdbcTemplate.queryForObject("SELECT source_type FROM shrine.entity_mentions WHERE id = ?",
                    String.class, saved.getId())).isEqualTo("USER");
        }
    }
}
