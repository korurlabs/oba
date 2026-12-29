package com.korur.oba.apps.kazan.dailyupdate.listener;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.dailyupdate.service.DailyUpdateService;
import com.korur.oba.apps.kazan.dailyupdate.validator.DailyUpdateValidator;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.enums.ExceptionValidationError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.event.AgentDutyNoticeRequestedEvent;
import com.korur.oba.shrine.agent.exception.ExceptionDomainAgentError;
import com.korur.oba.shrine.identity.entity.User;

@ExtendWith(MockitoExtension.class)
class AgentDutyNoticeListenerUnitTest {

    @Mock
    private DailyUpdateValidator dailyUpdateValidator;
    @Mock
    private DailyUpdateService dailyUpdateService;
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private AgentDutyNoticeListener listener;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID agentId = UUID.randomUUID();

    private User agent;
    private AgentDutyNoticeRequestedEvent notice;

    @BeforeEach
    void setUp() {
        agent = User.builder().build();
        agent.setId(agentId);
        notice = new AgentDutyNoticeRequestedEvent(organizationId, UUID.randomUUID(), agentId,
                "The run failed: SESSION_FAILED.", "Named person", UUID.randomUUID());
    }

    @Nested
    @DisplayName("Posting the notice about an agent's duty run")
    class OnAgentDutyNoticeRequested {

        /** An agent that may still write in Kazan posts the notice with the event's values. */
        @Test
        @DisplayName("An agent that may still write posts the notice with the event's values")
        void agentMayPost_postsTheNotice() {
            // Arrange: the agent passes the checks.
            when(dailyUpdateValidator.ensureAgentMayPost(organizationId, agentId)).thenReturn(agent);

            // Act: the notice is requested.
            listener.onAgentDutyNoticeRequested(notice);

            // Assert: the service posts it in the agent's name with the event's values.
            verify(dailyUpdateService).postAgentDutyNotice(agent, organizationId, notice.runId(), notice.text(),
                    notice.recipientLabel(), notice.recipientUserId());
        }

        /** An agent that may no longer write in Kazan posts nothing, and the publisher learns of the refusal. */
        @Test
        @DisplayName("A refused agent posts nothing, and the refusal reaches the publisher")
        void agentMayNotPost_throwsTheRefusalAndPostsNothing() {
            // Arrange: the check of the agent refuses it.
            ForbiddenException refusal = new ForbiddenException(ExceptionSecurityError.FORBIDDEN);
            when(dailyUpdateValidator.ensureAgentMayPost(organizationId, agentId)).thenThrow(refusal);

            // Act and Assert: the refusal leaves the listener as the validator threw it.
            assertThatThrownBy(() -> listener.onAgentDutyNoticeRequested(notice)).isSameAs(refusal);
            // Nothing is posted.
            verifyNoInteractions(dailyUpdateService);
        }

        /** An agent that left the organization has nobody to post in the name of. */
        @Test
        @DisplayName("An agent that is gone posts nothing, and the missing agent reaches the publisher")
        void agentGone_throwsNotFoundAndPostsNothing() {
            // Arrange: the agent is no agent of the organization any more.
            NotFoundException agentGone = new NotFoundException(ExceptionDomainAgentError.NOT_AGENT_FOUND);
            when(dailyUpdateValidator.ensureAgentMayPost(organizationId, agentId)).thenThrow(agentGone);

            // Act and Assert: the missing agent leaves the listener as the validator threw it.
            assertThatThrownBy(() -> listener.onAgentDutyNoticeRequested(notice)).isSameAs(agentGone);
            // Nothing is posted.
            verifyNoInteractions(dailyUpdateService);
        }

        /** Only the publisher knows the run, so a notice the service cannot post must reach it. */
        @Test
        @DisplayName("A service error leaves the listener unchanged")
        void serviceError_leavesTheListener() {
            // Arrange: the agent passes the checks, and posting fails.
            when(dailyUpdateValidator.ensureAgentMayPost(organizationId, agentId)).thenReturn(agent);
            ValidationException chatRefusal = new ValidationException(ExceptionValidationError.VALIDATION);
            doThrow(chatRefusal).when(dailyUpdateService).postAgentDutyNotice(agent, organizationId, notice.runId(),
                    notice.text(), notice.recipientLabel(), notice.recipientUserId());

            // Act and Assert: the error reaches the caller unchanged.
            assertThatThrownBy(() -> listener.onAgentDutyNoticeRequested(notice)).isSameAs(chatRefusal);
        }
    }
}
