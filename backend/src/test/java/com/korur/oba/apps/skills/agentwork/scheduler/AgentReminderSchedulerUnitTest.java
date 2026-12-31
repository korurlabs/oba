package com.korur.oba.apps.skills.agentwork.scheduler;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.dto.AgentWaitingTicket;
import com.korur.oba.apps.skills.agentwork.helper.AgentRunTicketReporter;
import com.korur.oba.apps.skills.agentwork.service.AgentRunQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.enums.AgentWorkPhase;

@ExtendWith(MockitoExtension.class)
class AgentReminderSchedulerUnitTest {

    @Mock
    private AgentRunQueryService agentRunQueryService;
    @Mock
    private AgentRunTicketReporter agentRunTicketReporter;
    @Mock
    private LoggingService loggingService;

    private AgentReminderScheduler scheduler;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID firstAgentId = UUID.randomUUID();
    private final UUID secondAgentId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        scheduler = new AgentReminderScheduler(agentRunQueryService, agentRunTicketReporter, loggingService);
    }

    @Nested
    @DisplayName("Reminding the people the agents' waiting tickets wait for")
    class RemindWaitingTickets {

        /**
         * The waiting tickets of two agents are grouped per agent in the order they were listed, and each agent
         * asks for one reminder with all its tickets.
         */
        @Test
        @DisplayName("Each agent asks for one reminder with all its waiting tickets, in the listed order")
        void ticketsOfTwoAgents_oneReminderPerAgentWithItsTickets() {
            // Arrange: the first agent has a plan and a run to retry waiting, the second a waiting build.
            AgentWaitingTicket firstPlan = aWaitingTicket(firstAgentId, AgentWorkPhase.PLAN_WAITING);
            AgentWaitingTicket secondBuild = aWaitingTicket(secondAgentId, AgentWorkPhase.BUILD_WAITING);
            AgentWaitingTicket firstRetry = aWaitingTicket(firstAgentId, AgentWorkPhase.BACK_TO_TODO);
            when(agentRunQueryService.listWaitingTickets()).thenReturn(List.of(firstPlan, secondBuild, firstRetry));

            // Act: the morning run reminds the agents.
            scheduler.remindWaitingTickets();

            // Assert: one reminder per agent, each with its own tickets in the listed order.
            verify(agentRunTicketReporter).requestReminder(organizationId, firstAgentId,
                    List.of(firstPlan, firstRetry));
            verify(agentRunTicketReporter).requestReminder(organizationId, secondAgentId, List.of(secondBuild));
        }

        /**
         * Without waiting tickets, no reminder is asked for.
         */
        @Test
        @DisplayName("Without waiting tickets nobody is reminded")
        void noWaitingTickets_asksForNoReminder() {
            // Arrange: no ticket waits for people.
            when(agentRunQueryService.listWaitingTickets()).thenReturn(List.of());

            // Act: the morning run reminds the agents.
            scheduler.remindWaitingTickets();

            // Assert: no reminder is asked for.
            verifyNoInteractions(agentRunTicketReporter);
        }

        /**
         * When one agent's reminder fails, the scheduler does not throw and the next agent is still reminded.
         */
        @Test
        @DisplayName("A reminder that fails for one agent stops no other agent's reminder")
        void oneAgentFails_theOtherAgentIsStillReminded() {
            // Arrange: the first agent's reminder cannot be posted.
            AgentWaitingTicket firstPlan = aWaitingTicket(firstAgentId, AgentWorkPhase.PLAN_WAITING);
            AgentWaitingTicket secondBuild = aWaitingTicket(secondAgentId, AgentWorkPhase.BUILD_WAITING);
            when(agentRunQueryService.listWaitingTickets()).thenReturn(List.of(firstPlan, secondBuild));
            doThrow(new QueryTimeoutException("statement timeout")).when(agentRunTicketReporter)
                    .requestReminder(organizationId, firstAgentId, List.of(firstPlan));

            // Act: the morning run reminds the agents.
            scheduler.remindWaitingTickets();

            // Assert: the second agent is still reminded.
            verify(agentRunTicketReporter).requestReminder(organizationId, secondAgentId, List.of(secondBuild));
        }

        /**
         * When the waiting tickets cannot be read, the scheduler does not throw and asks for no reminder.
         */
        @Test
        @DisplayName("Waiting tickets that cannot be read remind nobody")
        void ticketsCannotBeRead_asksForNoReminder() {
            // Arrange: the waiting tickets cannot be read.
            when(agentRunQueryService.listWaitingTickets()).thenThrow(new QueryTimeoutException("statement timeout"));

            // Act: the morning run reminds the agents.
            scheduler.remindWaitingTickets();

            // Assert: no reminder is asked for.
            verifyNoInteractions(agentRunTicketReporter);
        }

        /**
         * The job runs at 09:00 in the business zone on workdays only: after a Friday run, the next run is on
         * Monday at 09:00 in Istanbul.
         */
        @Test
        @DisplayName("The reminder runs at 09:00 Istanbul time on workdays only")
        void schedule_runsAtNineOnWorkdaysInIstanbul() throws NoSuchMethodException {
            // Arrange
            // The job's schedule as declared on it, and a Friday morning before nine in Istanbul.
            Scheduled scheduled = AgentReminderScheduler.class.getMethod("remindWaitingTickets")
                    .getAnnotation(Scheduled.class);
            CronExpression cron = CronExpression.parse(scheduled.cron());
            ZonedDateTime fridayMorning = ZonedDateTime.parse("2026-12-11T08:00:00+03:00[Europe/Istanbul]");

            // Act
            // The run of that Friday, and the run after it.
            ZonedDateTime friday = cron.next(fridayMorning);
            ZonedDateTime next = cron.next(friday);

            // Assert
            // The job runs in the business zone, which is Istanbul.
            assertThat(scheduled.zone()).isEqualTo(BusinessCalendar.ZONE_ID).isEqualTo("Europe/Istanbul");
            // It runs that Friday at nine, and next on Monday at nine, skipping the weekend.
            assertThat(friday).isEqualTo(ZonedDateTime.parse("2026-12-11T09:00:00+03:00[Europe/Istanbul]"));
            assertThat(next).isEqualTo(ZonedDateTime.parse("2026-12-14T09:00:00+03:00[Europe/Istanbul]"));
        }
    }

    /** A waiting ticket of the agent in the organization, in the phase. */
    private AgentWaitingTicket aWaitingTicket(UUID agentUserId, AgentWorkPhase phase) {
        UUID ticketId = UUID.randomUUID();
        AgentTicketView ticket = new AgentTicketView(ticketId, "KZN-1", "Title", "Description", AgentTicketStage.TODO,
                false, UUID.randomUUID(), organizationId, false);
        return new AgentWaitingTicket(organizationId, agentUserId, ticket, phase);
    }
}
