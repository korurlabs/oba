package com.korur.oba.shrine.mention.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.mention.dto.internal.MentionRow;
import com.korur.oba.shrine.mention.dto.internal.MentionSyncCommand;
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.dto.response.MentionSourceResponse;
import com.korur.oba.shrine.mention.dto.response.MentionTargetResponse;
import com.korur.oba.shrine.mention.entity.EntityMention;
import com.korur.oba.shrine.mention.enums.MentionEntityType;

/**
 * Purpose:
 * Pins that the mapper copies every field of a provider summary and derives the app from the type, and that a
 * new mention row takes its fields from the sync command and the target, and that a stored mention is copied whole.
 *
 * Bigger picture:
 * The mention responses and new rows are built by this mapper, so a dropped field would show as a blank link.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Mapping entity mentions")
class EntityMentionMapperUnitTest {

    // Takes the logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The mapper under test.
    private EntityMentionMapper mapper;

    @BeforeEach
    void setUp() {
        mapper = new EntityMentionMapper(loggingService);
    }

    @Nested
    @DisplayName("Mapping a target")
    class ToTargetResponse {

        @Test
        @DisplayName("A user summary keeps its type, id, label and path and has no app")
        void userSummary_copiesEveryFieldWithNullApp() {
            // Arrange
            UUID id = UUID.randomUUID();
            MentionTargetSummary summary = new MentionTargetSummary(MentionEntityType.USER, id, "Ada Lovelace", "");

            // Act
            MentionTargetResponse response = mapper.toTargetResponse(summary);

            // Assert
            assertThat(response.type()).isEqualTo(MentionEntityType.USER);
            assertThat(response.id()).isEqualTo(id);
            assertThat(response.label()).isEqualTo("Ada Lovelace");
            assertThat(response.app()).isNull();
            assertThat(response.path()).isEmpty();
        }

        @Test
        @DisplayName("A compliance policy summary keeps its type, id, label and path and belongs to Kazan")
        void compliancePolicySummary_copiesEveryFieldWithAppKazan() {
            // Arrange
            // A policy belongs to an app, unlike a user, and its provider gave it a page to open.
            UUID id = UUID.randomUUID();
            MentionTargetSummary summary = new MentionTargetSummary(MentionEntityType.COMPLIANCE_POLICY, id,
                    "Data retention", "/policies/data-retention");

            // Act: the policy is mapped to what the caller sees.
            MentionTargetResponse response = mapper.toTargetResponse(summary);

            // Assert: nothing the provider gave is lost, and the app comes from the type.
            assertThat(response.type()).isEqualTo(MentionEntityType.COMPLIANCE_POLICY);
            assertThat(response.id()).isEqualTo(id);
            assertThat(response.label()).isEqualTo("Data retention");
            assertThat(response.app()).isEqualTo(App.KAZAN);
            assertThat(response.path()).isEqualTo("/policies/data-retention");
        }
    }

    @Nested
    @DisplayName("Mapping a source")
    class ToSourceResponse {

        @Test
        @DisplayName("A source row wraps the mapped target and carries the time of the mention")
        void summaryAndTime_buildsSourceWithTargetAndTime() {
            // Arrange
            UUID id = UUID.randomUUID();
            Instant mentionedAt = Instant.parse("2026-12-20T09:00:00Z");
            MentionTargetSummary summary = new MentionTargetSummary(MentionEntityType.USER, id, "Grace Hopper", "/p");

            // Act
            MentionSourceResponse response = mapper.toSourceResponse(summary, mentionedAt);

            // Assert
            assertThat(response.mentionedAt()).isEqualTo(mentionedAt);
            assertThat(response.source().type()).isEqualTo(MentionEntityType.USER);
            assertThat(response.source().id()).isEqualTo(id);
            assertThat(response.source().label()).isEqualTo("Grace Hopper");
            assertThat(response.source().app()).isNull();
            assertThat(response.source().path()).isEqualTo("/p");
        }
    }

    @Nested
    @DisplayName("Mapping a new mention row")
    class ToEntity {

        @Test
        @DisplayName("A new row takes the source and author from the command and the target and label from the summary")
        void commandAndTarget_fillEveryField() {
            // Arrange: a saved source and a target that its author can read.
            MentionSyncCommand command = new MentionSyncCommand(UUID.randomUUID(), MentionEntityType.TICKET,
                    UUID.randomUUID(), UUID.randomUUID(), "text", List.of(), Set.of());
            MentionTargetSummary target = new MentionTargetSummary(MentionEntityType.USER, UUID.randomUUID(),
                    "Ada Lovelace", "");

            // Act
            EntityMention mention = mapper.toEntity(command, target);

            // Assert: every field of the command and the target is copied.
            assertThat(mention.getOrganizationId()).isEqualTo(command.organizationId());
            assertThat(mention.getSourceType()).isEqualTo(MentionEntityType.TICKET);
            assertThat(mention.getSourceId()).isEqualTo(command.sourceId());
            assertThat(mention.getCreatedById()).isEqualTo(command.actorId());
            assertThat(mention.getTargetType()).isEqualTo(MentionEntityType.USER);
            assertThat(mention.getTargetId()).isEqualTo(target.id());
            assertThat(mention.getTargetLabel()).isEqualTo("Ada Lovelace");
            // The caller sets these two, because they depend on the other targets of the text.
            assertThat(mention.getPosition()).isZero();
            assertThat(mention.isViaBroadcast()).isFalse();
        }
    }

    @Nested
    @DisplayName("Mapping a stored mention")
    class ToRow {

        @Test
        @DisplayName("A stored mention keeps its target, label, position, broadcast flag and time")
        void storedMention_copiesEveryField() {
            // Arrange: a stored mention in which no field has its default value.
            UUID targetId = UUID.randomUUID();
            Instant createdAt = Instant.parse("2026-12-20T09:00:00Z");
            EntityMention mention = EntityMention.builder()
                    .targetType(MentionEntityType.USER)
                    .targetId(targetId)
                    .targetLabel("Ada Lovelace")
                    .position(3)
                    .viaBroadcast(true)
                    .createdAt(createdAt)
                    .build();

            // Act
            MentionRow row = mapper.toRow(mention);

            // Assert: every field of the row comes from the stored mention.
            assertThat(row.targetType()).isEqualTo(MentionEntityType.USER);
            assertThat(row.targetId()).isEqualTo(targetId);
            assertThat(row.targetLabel()).isEqualTo("Ada Lovelace");
            assertThat(row.position()).isEqualTo(3);
            assertThat(row.viaBroadcast()).isTrue();
            assertThat(row.createdAt()).isEqualTo(createdAt);
        }
    }
}
