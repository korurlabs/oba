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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Set;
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
import com.korur.oba.shrine.agent.dto.AgentWaitingItem;
import com.korur.oba.shrine.agent.enums.AgentWorkPhase;
import com.korur.oba.shrine.agent.event.AgentReminderRequestedEvent;
import com.korur.oba.shrine.agent.exception.ExceptionDomainAgentError;
import com.korur.oba.shrine.identity.entity.User;

@ExtendWith(MockitoExtension.class)
class AgentReminderListenerUnitTest {

    @Mock
    private DailyUpdateValidator dailyUpdateValidator;
    @Mock
    private DailyUpdateService dailyUpdateService;
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private AgentReminderListener listener;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID agentId = UUID.randomUUID();

    private User agent;
    private AgentReminderRequestedEvent reminder;

    @BeforeEach
    void setUp() {
        agent = User.builder().build();
        agent.setId(agentId);
        AgentWaitingItem waitingPlan = new AgentWaitingItem(UUID.randomUUID(), "KZN-7", AgentWorkPhase.PLAN_WAITING,
                "The plan waits for your decision: https://skills.example/runs", "Decider", Set.of(UUID.randomUUID()));
        reminder = new AgentReminderRequestedEvent(organizationId, agentId, List.of(waitingPlan));
    }

    @Nested
    @DisplayName("Posting an agent's morning reminder of its tickets that wait for people")
    class OnAgentReminderRequested {

        /** An agent that may still write in Kazan posts the reminder with the event's waiting tickets. */
        @Test
        @DisplayName("An agent that may still write posts the reminder with the event's waiting tickets")
        void agentMayPost_postsTheReminder() {
            // Arrange: the agent passes the checks.
            when(dailyUpdateValidator.ensureAgentMayPost(organizationId, agentId)).thenReturn(agent);

            // Act: the reminder is delivered.
            listener.onAgentReminderRequested(reminder);

            // Assert: the service posts it in the agent's name with the event's items.
            verify(dailyUpdateService).postAgentReminder(agent, organizationId, reminder.items());
        }

        /**
         * An agent that may no longer write in Kazan, such as one that lost Kazan, posts nothing, and the
         * validator's refusal reaches the scheduler unchanged, which logs it at error and reminds the other agents.
         */
        @Test
        @DisplayName("An agent that may no longer write in Kazan posts nothing, and the refusal reaches the scheduler")
        void agentMayNotPost_throwsTheRefusalAndPostsNothing() {
            // Arrange: the check of the agent refuses it.
            ForbiddenException refusal = new ForbiddenException(ExceptionSecurityError.FORBIDDEN);
            when(dailyUpdateValidator.ensureAgentMayPost(organizationId, agentId)).thenThrow(refusal);

            // Act: the reminder is delivered.
            ForbiddenException escaped = assertThrows(ForbiddenException.class,
                    () -> listener.onAgentReminderRequested(reminder));

            // Assert
            // The refusal leaves the listener as the validator threw it.
            assertThat(escaped).isSameAs(refusal);
            // Nothing is posted.
            verifyNoInteractions(dailyUpdateService);
        }

        /**
         * An agent that left the organization since the scheduler read its tickets has nobody to post in the name
         * of: nothing is posted, and the missing agent reaches the scheduler unchanged, which logs it at error and
         * reminds the other agents.
         */
        @Test
        @DisplayName("An agent that is gone posts nothing, and the missing agent reaches the scheduler")
        void agentGone_throwsNotFoundAndPostsNothing() {
            // Arrange: the agent is no agent of the organization any more.
            NotFoundException agentGone = new NotFoundException(ExceptionDomainAgentError.NOT_AGENT_FOUND);
            when(dailyUpdateValidator.ensureAgentMayPost(organizationId, agentId)).thenThrow(agentGone);

            // Act: the reminder is delivered.
            NotFoundException escaped = assertThrows(NotFoundException.class,
                    () -> listener.onAgentReminderRequested(reminder));

            // Assert
            // The missing agent leaves the listener as the validator threw it.
            assertThat(escaped).isSameAs(agentGone);
            // Nothing is posted.
            verifyNoInteractions(dailyUpdateService);
        }

        /**
         * Any other failure, such as a reply the chat refuses, leaves the listener, so the scheduler that published
         * the event logs it as an error for this agent and goes on with the others.
         */
        @Test
        @DisplayName("Any other failure leaves the listener for the scheduler to log")
        void otherFailure_leavesTheListener() {
            // Arrange: the agent passes the checks, and the chat refuses the reply.
            when(dailyUpdateValidator.ensureAgentMayPost(organizationId, agentId)).thenReturn(agent);
            ValidationException chatRefusal = new ValidationException(ExceptionValidationError.VALIDATION);
            doThrow(chatRefusal).when(dailyUpdateService).postAgentReminder(agent, organizationId, reminder.items());

            // Act and Assert: the refusal reaches the caller unchanged.
            assertThatThrownBy(() -> listener.onAgentReminderRequested(reminder)).isSameAs(chatRefusal);
        }
    }
}
