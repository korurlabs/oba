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

@DisplayName("Asking for a notice about an agent's duty")
class AgentDutyNoticeRequestedEventUnitTest {

    @Test
    @DisplayName("A notice without an id is refused, because it would count as a repeat of another one")
    void noticeIdMissing_isRefused() {
        // Act and Assert: the notice cannot be built, and the refusal says what is missing.
        assertThatThrownBy(() -> aNoticeWithId(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(AgentConstant.DUTY_NOTICE_ID_MISSING);
    }

    @Test
    @DisplayName("A notice keeps the id it was given")
    void noticeIdGiven_isKept() {
        // Arrange: the id of what the notice is about.
        UUID noticeId = UUID.randomUUID();

        // Act: a notice with that id is asked for.
        AgentDutyNoticeRequestedEvent notice = aNoticeWithId(noticeId);

        // Assert: the notice carries the same id.
        assertThat(notice.noticeId()).isEqualTo(noticeId);
    }

    private static AgentDutyNoticeRequestedEvent aNoticeWithId(UUID noticeId) {
        return new AgentDutyNoticeRequestedEvent(UUID.randomUUID(), noticeId, UUID.randomUUID(), "Sample text",
                "Sample label", UUID.randomUUID());
    }
}
