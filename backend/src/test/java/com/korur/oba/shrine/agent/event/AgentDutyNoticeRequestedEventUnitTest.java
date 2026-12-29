package com.korur.oba.shrine.agent.event;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.agent.constant.AgentConstant;

@DisplayName("Asking for a notice about an agent's duty run")
class AgentDutyNoticeRequestedEventUnitTest {

    @Test
    @DisplayName("A notice without the id of its run is refused, because it would count as a repeat of another one")
    void runIdMissing_isRefused() {
        // Act and Assert: the notice cannot be built, and the refusal says what is missing.
        assertThatThrownBy(() -> aNoticeAbout(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(AgentConstant.DUTY_NOTICE_RUN_ID_MISSING);
    }

    @Test
    @DisplayName("A notice keeps the id of the run it is about")
    void runIdGiven_isKept() {
        // Arrange: a duty run.
        UUID runId = UUID.randomUUID();

        // Act: a notice about the run is asked for.
        AgentDutyNoticeRequestedEvent notice = aNoticeAbout(runId);

        // Assert: the notice names the run.
        assertThat(notice.runId()).isEqualTo(runId);
    }

    private static AgentDutyNoticeRequestedEvent aNoticeAbout(UUID runId) {
        return new AgentDutyNoticeRequestedEvent(UUID.randomUUID(), runId, UUID.randomUUID(), "Sample text",
                "Sample label", UUID.randomUUID());
    }
}
