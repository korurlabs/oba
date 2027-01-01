package com.korur.oba.apps.kaya.agentwork.dto.response;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunUnapprovedActionOutcome;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionKind;

/**
 * Purpose:
 * Pins that the texts of a refused action are never printed with the brief that serves them.
 *
 * Bigger picture:
 * A record prints all its values by default, and the texts may repeat what a customer wrote.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2027-01-01
 * @updated 2027-01-01
 */
@DisplayName("An unapproved action in a brief")
class AgentRunUnapprovedActionRefUnitTest {

    @Nested
    @DisplayName("Describing the action for a log")
    class ToString {

        @Test
        @DisplayName("The description holds no value name, no value and neither of the two reasons")
        void description_leavesOutTheTexts() {
            // Arrange: a refused action with two values, a reason and a refusal reason.
            AgentRunUnapprovedActionRef action = new AgentRunUnapprovedActionRef(UUID.randomUUID(),
                    Instant.parse("2026-12-01T07:00:00Z"), DutyActionKind.SOCIAL_POST_PUBLISH,
                    Map.of("network", "Sample network", "text", "Sample post"), "Sample reason",
                    AgentRunUnapprovedActionOutcome.REFUSED, "Sample refusal", Instant.parse("2026-12-01T08:00:00Z"));

            // Act: the action is described as a log line would print it.
            String description = action.toString();

            // Assert: the description names the type, and no text is in it.
            assertThat(description)
                    .contains("AgentRunUnapprovedActionRef")
                    .doesNotContain("network", "Sample network", "text", "Sample post", "Sample reason",
                            "Sample refusal");
        }
    }
}
