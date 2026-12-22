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
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.dto.response.MentionSourceResponse;
import com.korur.oba.shrine.mention.dto.response.MentionTargetResponse;
import com.korur.oba.shrine.mention.enums.MentionEntityType;

/**
 * Purpose:
 * Pins that the mapper copies every field of a provider summary and derives the app from the type.
 *
 * Bigger picture:
 * The mention responses reach the caller through this mapper, so a dropped field would show as a blank link.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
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
}
