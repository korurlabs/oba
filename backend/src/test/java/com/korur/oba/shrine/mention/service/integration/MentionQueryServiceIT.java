package com.korur.oba.shrine.mention.service.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.mention.dto.internal.MentionRow;
import com.korur.oba.shrine.mention.entity.EntityMention;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.repository.EntityMentionRepository;
import com.korur.oba.shrine.mention.service.MentionQueryService;
import com.korur.oba.support.AbstractTenantIT;
import com.korur.oba.support.RequestStatements;

/**
 * Purpose:
 * Reads the stored mentions of several sources from the migrated PostgreSQL schema.
 *
 * Bigger picture:
 * The derived query and the database decide the order, the filters and the number of statements, so only real
 * rows prove them. Each test makes its own organizations and sources, so a database shared with other tests is
 * not disturbed.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@DisplayName("Reading stored mentions")
class MentionQueryServiceIT extends AbstractTenantIT {

    @Autowired
    private MentionQueryService mentionQueryService;

    @Autowired
    private EntityMentionRepository entityMentionRepository;

    private UUID organizationId;
    // The asked source is a ticket by id only: a mention row has no foreign key to its source.
    private UUID sourceId;

    @BeforeEach
    void setUp() {
        organizationId = newTenant().organization().getId();
        sourceId = UUID.randomUUID();
    }

    @Nested
    @DisplayName("Reading the stored mentions of several sources")
    class ListBySources {

        @Test
        @DisplayName("Mentions come in position order, and by target type where two share a position")
        void mentionsSavedOutOfOrder_comeInPositionOrder() {
            // Arrange: positions count per target type, so a ticket and a user both have position 0.
            UUID thirdUser = aMention(organizationId, MentionEntityType.TICKET, sourceId, MentionEntityType.USER, 2);
            UUID firstUser = aMention(organizationId, MentionEntityType.TICKET, sourceId, MentionEntityType.USER, 0);
            UUID secondUser = aMention(organizationId, MentionEntityType.TICKET, sourceId, MentionEntityType.USER, 1);
            UUID ticket = aMention(organizationId, MentionEntityType.TICKET, sourceId, MentionEntityType.TICKET, 0);

            // Act
            Map<UUID, List<MentionRow>> mentions = listTickets(List.of(sourceId));

            // Assert
            assertThat(mentions).containsOnlyKeys(sourceId);
            assertThat(mentions.get(sourceId)).extracting(MentionRow::targetId)
                    .containsExactly(ticket, firstUser, secondUser, thirdUser);
        }

        @Test
        @DisplayName("Mentions of another organization, another source type or a source not asked for are left out")
        void otherOrganizationTypeAndSource_areLeftOut() {
            // Arrange
            // The asked source has one mention.
            UUID target = aMention(organizationId, MentionEntityType.TICKET, sourceId, MentionEntityType.USER, 0);
            // Three more rows each differ from it in one way: organization, source type or source.
            aMention(newTenant().organization().getId(), MentionEntityType.TICKET, sourceId,
                    MentionEntityType.USER, 0);
            aMention(organizationId, MentionEntityType.USER, sourceId, MentionEntityType.USER, 0);
            aMention(organizationId, MentionEntityType.TICKET, UUID.randomUUID(), MentionEntityType.USER, 0);

            // Act
            Map<UUID, List<MentionRow>> mentions = listTickets(List.of(sourceId));

            // Assert
            assertThat(mentions).containsOnlyKeys(sourceId);
            assertThat(mentions.get(sourceId)).extracting(MentionRow::targetId).containsExactly(target);
        }

        @Test
        @DisplayName("The mentions of several sources are read with one statement")
        void severalSources_areReadWithOneStatement() throws Exception {
            // Arrange: two sources have a mention and a third has none.
            UUID secondSource = UUID.randomUUID();
            aMention(organizationId, MentionEntityType.TICKET, sourceId, MentionEntityType.USER, 0);
            aMention(organizationId, MentionEntityType.TICKET, secondSource, MentionEntityType.USER, 0);
            Map<UUID, List<MentionRow>> mentions = new HashMap<>();

            // Act
            List<String> statements = RequestStatements.ranBy(() -> {
                mentions.putAll(listTickets(List.of(sourceId, secondSource, UUID.randomUUID())));
                return null;
            });

            // Assert
            assertThat(statements).hasSize(1);
            assertThat(mentions).containsOnlyKeys(sourceId, secondSource);
        }
    }

    private Map<UUID, List<MentionRow>> listTickets(List<UUID> sourceIds) {
        return mentionQueryService.listBySources(organizationId, MentionEntityType.TICKET, sourceIds);
    }

    // Stores a mention of a new target and returns the id of that target.
    private UUID aMention(UUID organization, MentionEntityType sourceType, UUID source,
                          MentionEntityType targetType, int position) {
        UUID targetId = UUID.randomUUID();
        entityMentionRepository.saveAndFlush(EntityMention.builder()
                .organizationId(organization)
                .sourceType(sourceType)
                .sourceId(source)
                .targetType(targetType)
                .targetId(targetId)
                .position(position)
                .build());
        return targetId;
    }
}
