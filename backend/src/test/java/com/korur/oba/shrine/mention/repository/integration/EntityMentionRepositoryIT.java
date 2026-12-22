package com.korur.oba.shrine.mention.repository.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Limit;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

// 3. Java SDK
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.mention.constant.MentionConstant;
import com.korur.oba.shrine.mention.entity.EntityMention;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.repository.EntityMentionRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Purpose:
 * Runs the queries of the entity mention repository and its source lock against the migrated PostgreSQL
 * schema.
 *
 * Bigger picture:
 * The mentioned-in list shows the newest mentions of one target first and never leaks a mention of
 * another organization. The order, the tie-break on id, the scoping and the limit are decided by the
 * derived query and the database, so they are proven on real rows. So are the rows of one source, which a
 * sync rebuilds and therefore must not mix with others, and the native lock it takes first. Each test
 * makes its own organizations and random ids, so a database shared with other tests is not disturbed.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-22
 */
@DisplayName("The entity mention repository")
class EntityMentionRepositoryIT extends ObaIntegrationTest {

    private static final Instant OLDEST = Instant.parse("2026-12-21T08:00:00Z");
    private static final Instant MIDDLE = Instant.parse("2026-12-21T09:00:00Z");
    private static final Instant NEWEST = Instant.parse("2026-12-21T10:00:00Z");

    @Autowired
    private EntityMentionRepository entityMentionRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    /**
     * Purpose:
     * Saves a mention of a user target from a new random source and sets its created_at.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization of the mention
     * @param targetId       the mentioned entity
     * @param createdAt      the creation time written to the row
     * @return the id of the saved mention
     */
    private UUID saveMention(UUID organizationId, UUID targetId, Instant createdAt) {
        return saveMention(organizationId, MentionEntityType.USER, targetId, createdAt);
    }

    /**
     * Purpose:
     * Saves a mention of a target of the given type from a new random source and sets its created_at.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization of the mention
     * @param targetType     the type of the mentioned entity
     * @param targetId       the mentioned entity
     * @param createdAt      the creation time written to the row
     * @return the id of the saved mention
     */
    private UUID saveMention(UUID organizationId, MentionEntityType targetType, UUID targetId, Instant createdAt) {
        EntityMention mention = entityMentionRepository.saveAndFlush(EntityMention.builder()
                .organizationId(organizationId)
                .sourceType(MentionEntityType.USER)
                .sourceId(UUID.randomUUID())
                .targetType(targetType)
                .targetId(targetId)
                .build());
        jdbcTemplate.update("UPDATE shrine.entity_mentions SET created_at = ? WHERE id = ?",
                Timestamp.from(createdAt), mention.getId());
        return mention.getId();
    }

    private UUID saveSourceMention(UUID organizationId, MentionEntityType sourceType, UUID sourceId) {
        return entityMentionRepository.saveAndFlush(EntityMention.builder()
                .organizationId(organizationId)
                .sourceType(sourceType)
                .sourceId(sourceId)
                .targetType(MentionEntityType.USER)
                .targetId(UUID.randomUUID())
                .build()).getId();
    }

    private List<UUID> idsOf(List<EntityMention> mentions) {
        List<UUID> ids = new ArrayList<>();
        for (EntityMention mention : mentions) {
            ids.add(mention.getId());
        }
        return ids;
    }

    private List<EntityMention> findMentions(UUID organizationId, UUID targetId, int limit) {
        return entityMentionRepository.findByOrganizationIdAndTargetTypeAndTargetIdOrderByCreatedAtDescIdDesc(
                organizationId, MentionEntityType.USER, targetId, Limit.of(limit));
    }

    /**
     * Purpose:
     * Groups the checks of the mentions-of-a-target query.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    @Nested
    @DisplayName("Finding the mentions of a target")
    class FindByOrganizationIdAndTargetTypeAndTargetIdOrderByCreatedAtDescIdDesc {

        @Test
        @DisplayName("The mentions of the target come back newest first")
        void severalMentions_areOrderedNewestFirst() {
            // Arrange: three mentions of one target, saved out of order.
            Organization organization = createOrganization();
            UUID targetId = UUID.randomUUID();
            UUID middleId = saveMention(organization.getId(), targetId, MIDDLE);
            UUID newestId = saveMention(organization.getId(), targetId, NEWEST);
            UUID oldestId = saveMention(organization.getId(), targetId, OLDEST);

            // Act
            List<EntityMention> found = findMentions(organization.getId(), targetId, 10);

            // Assert: the newest mention is first and the oldest last.
            assertThat(idsOf(found)).containsExactly(newestId, middleId, oldestId);
        }

        @Test
        @DisplayName("Mentions created at the same time are ordered by id, highest first")
        void sameCreatedAt_areOrderedByIdDescending() {
            // Arrange: two mentions of one target with the same creation time.
            Organization organization = createOrganization();
            UUID targetId = UUID.randomUUID();
            UUID firstId = saveMention(organization.getId(), targetId, MIDDLE);
            UUID secondId = saveMention(organization.getId(), targetId, MIDDLE);
            List<UUID> expected = jdbcTemplate.queryForList(
                    "SELECT id FROM shrine.entity_mentions WHERE organization_id = ? AND target_id = ? "
                            + "ORDER BY id DESC", UUID.class, organization.getId(), targetId);

            // Act
            List<EntityMention> found = findMentions(organization.getId(), targetId, 10);

            // Assert: the order is the database's descending id order, so the tie-break is stable.
            assertThat(expected).containsExactlyInAnyOrder(firstId, secondId);
            assertThat(idsOf(found)).containsExactlyElementsOf(expected);
        }

        @Test
        @DisplayName("A mention of the same target in another organization is not returned")
        void sameTargetInAnotherOrganization_isExcluded() {
            // Arrange: one target mentioned in two organizations.
            Organization organization = createOrganization();
            Organization otherOrganization = createOrganization();
            UUID targetId = UUID.randomUUID();
            UUID ownId = saveMention(organization.getId(), targetId, MIDDLE);
            saveMention(otherOrganization.getId(), targetId, NEWEST);

            // Act
            List<EntityMention> found = findMentions(organization.getId(), targetId, 10);

            // Assert: only the mention of the asked organization is returned.
            assertThat(idsOf(found)).containsExactly(ownId);
        }

        @Test
        @DisplayName("A mention of another target is not returned")
        void anotherTargetId_isExcluded() {
            // Arrange: two targets mentioned in one organization.
            Organization organization = createOrganization();
            UUID targetId = UUID.randomUUID();
            UUID ownId = saveMention(organization.getId(), targetId, MIDDLE);
            saveMention(organization.getId(), UUID.randomUUID(), NEWEST);

            // Act
            List<EntityMention> found = findMentions(organization.getId(), targetId, 10);

            // Assert: only the mention of the asked target is returned.
            assertThat(idsOf(found)).containsExactly(ownId);
        }

        @Test
        @DisplayName("A mention of another target type with the same id is not returned")
        void sameIdOfAnotherTargetType_isExcluded() {
            // Arrange: one id mentioned once as a user and once as a ticket in one organization.
            Organization organization = createOrganization();
            UUID targetId = UUID.randomUUID();
            UUID userMentionId = saveMention(organization.getId(), MentionEntityType.USER, targetId, MIDDLE);
            saveMention(organization.getId(), MentionEntityType.TICKET, targetId, NEWEST);

            // Act: the user mentions of the id are asked for.
            List<EntityMention> found = findMentions(organization.getId(), targetId, 10);

            // Assert: only the user mention is returned.
            assertThat(idsOf(found)).containsExactly(userMentionId);
        }

        @Test
        @DisplayName("The limit keeps the newest mentions")
        void limitBelowRowCount_keepsTheNewestMentions() {
            // Arrange: three mentions of one target.
            Organization organization = createOrganization();
            UUID targetId = UUID.randomUUID();
            saveMention(organization.getId(), targetId, OLDEST);
            UUID newestId = saveMention(organization.getId(), targetId, NEWEST);
            UUID middleId = saveMention(organization.getId(), targetId, MIDDLE);

            // Act: two rows are asked for.
            List<EntityMention> found = findMentions(organization.getId(), targetId, 2);

            // Assert: the two newest mentions are returned, in order.
            assertThat(idsOf(found)).containsExactly(newestId, middleId);
        }

        @Test
        @DisplayName("A target nobody mentions has no mentions")
        void unknownTarget_returnsEmptyList() {
            // Arrange: an organization with no mentions.
            Organization organization = createOrganization();

            // Act
            List<EntityMention> found = findMentions(organization.getId(), UUID.randomUUID(), 10);

            // Assert
            assertThat(found).isEmpty();
        }
    }

    /**
     * Purpose:
     * Groups the checks of the mentions-of-a-source query.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @Nested
    @DisplayName("Finding the mentions of a source")
    class FindByOrganizationIdAndSourceTypeAndSourceId {

        @Test
        @DisplayName("Only the rows of that source, source type and organization are found")
        void rowsOfTheSource_areFoundWithoutOtherSourcesTypesOrOrganizations() {
            // Arrange: two rows of the source, and one each that differs in source, type or organization.
            UUID organizationId = createOrganization().getId();
            UUID sourceId = UUID.randomUUID();
            UUID firstId = saveSourceMention(organizationId, MentionEntityType.TICKET, sourceId);
            UUID secondId = saveSourceMention(organizationId, MentionEntityType.TICKET, sourceId);
            saveSourceMention(organizationId, MentionEntityType.TICKET, UUID.randomUUID());
            saveSourceMention(organizationId, MentionEntityType.USER, sourceId);
            saveSourceMention(createOrganization().getId(), MentionEntityType.TICKET, sourceId);

            // Act
            List<EntityMention> found = entityMentionRepository.findByOrganizationIdAndSourceTypeAndSourceId(
                    organizationId, MentionEntityType.TICKET, sourceId);

            // Assert: the two rows of the source, in any order.
            assertThat(idsOf(found)).containsExactlyInAnyOrder(firstId, secondId);
        }
    }

    /**
     * Purpose:
     * Groups the checks of the lock that serialises the syncs of one source.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @Nested
    @DisplayName("Locking a source")
    class LockSource {

        @Test
        @DisplayName("The lock of a source is taken inside a transaction, before any row of it exists")
        void sourceLock_isTakenInsideATransaction() {
            // Arrange: the key of a source that has no mentions.
            String lockKey = MentionConstant.SYNC_LOCK_KEY.formatted(
                    UUID.randomUUID(), MentionEntityType.TICKET, UUID.randomUUID());
            TransactionTemplate transaction = new TransactionTemplate(transactionManager);

            // Act
            Long locked = transaction.execute((TransactionStatus status) ->
                    entityMentionRepository.lockSource(lockKey));

            // Assert
            assertThat(locked).isEqualTo(1L);
        }
    }
}
