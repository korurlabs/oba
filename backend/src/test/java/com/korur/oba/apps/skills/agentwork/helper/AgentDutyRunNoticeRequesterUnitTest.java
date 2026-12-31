package com.korur.oba.apps.skills.agentwork.helper;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

// 3. Java SDK
import java.time.LocalDate;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.entity.AgentRun;
import com.korur.oba.apps.skills.agentwork.enums.AgentDutyRunFailure;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.skills.agentwork.event.AgentDutyDayWithoutRunEvent;
import com.korur.oba.apps.skills.agentwork.event.AgentDutyRunFailedEvent;
import com.korur.oba.apps.skills.duty.entity.Duty;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
@DisplayName("Asking for the notices about a duty")
class AgentDutyRunNoticeRequesterUnitTest {

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private AgentDutyRunNoticeRequester agentDutyRunNoticeRequester;

    @Nested
    @DisplayName("Asking for the notice after a run ended")
    class RequestNoticeOfDutyRun {

        @ParameterizedTest
        @EnumSource(AgentDutyRunFailure.class)
        @DisplayName("A failed duty run asks for one notice with its ids and how it failed")
        void dutyRun_asksForOneNotice(AgentDutyRunFailure failure) {
            // Arrange: a run that works for a duty.
            AgentRun dutyRun = aRun(AgentRunKind.DUTY);

            // Act: the notice of the run is asked for.
            agentDutyRunNoticeRequester.requestNoticeOfDutyRun(dutyRun, failure);

            // Assert: one notice is asked for, and it names the run, its duty and its agent.
            verify(applicationEventPublisher).publishEvent(new AgentDutyRunFailedEvent(dutyRun.getOrganizationId(),
                    dutyRun.getId(), dutyRun.getDutyId(), dutyRun.getAgentUserId(), failure));
            verifyNoMoreInteractions(applicationEventPublisher);
        }

        @ParameterizedTest
        @EnumSource(value = AgentRunKind.class, names = "DUTY", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("A run of any other kind asks for no notice")
        void ticketRun_asksForNothing(AgentRunKind ticketRunKind) {
            // Arrange: a run that works on a ticket.
            AgentRun ticketRun = aRun(ticketRunKind);

            // Act: the notice of the run is asked for.
            agentDutyRunNoticeRequester.requestNoticeOfDutyRun(ticketRun, AgentDutyRunFailure.FAILED);

            // Assert: nothing is asked for.
            verifyNoInteractions(applicationEventPublisher);
        }
    }

    @Nested
    @DisplayName("Asking for the notice of a day without a run")
    class RequestNoticeOfDayWithoutRun {

        @Test
        @DisplayName("Each request publishes one event with the duty, its agent, the day and a notice id of its own")
        void dayWithoutRun_asksForOneNoticePerRequest() {
            // Arrange: a duty of an agent, and a day.
            Duty duty = Duty.builder()
                    .id(UUID.randomUUID())
                    .organizationId(UUID.randomUUID())
                    .agentUserId(UUID.randomUUID())
                    .build();
            LocalDate day = LocalDate.parse("2026-11-30");
            ArgumentCaptor<AgentDutyDayWithoutRunEvent> events =
                    ArgumentCaptor.forClass(AgentDutyDayWithoutRunEvent.class);

            // Act: the notice of the same day is asked for twice.
            agentDutyRunNoticeRequester.requestNoticeOfDayWithoutRun(duty, day);
            agentDutyRunNoticeRequester.requestNoticeOfDayWithoutRun(duty, day);

            // Assert: each request published one event.
            verify(applicationEventPublisher, times(2)).publishEvent(events.capture());
            verifyNoMoreInteractions(applicationEventPublisher);
            AgentDutyDayWithoutRunEvent first = events.getAllValues().get(0);
            AgentDutyDayWithoutRunEvent second = events.getAllValues().get(1);
            // The first names the duty and the day.
            assertThat(first).isEqualTo(new AgentDutyDayWithoutRunEvent(duty.getOrganizationId(), first.noticeId(),
                    duty.getId(), duty.getAgentUserId(), day));
            // Each request has a notice id of its own.
            assertThat(first.noticeId()).isNotNull();
            assertThat(second.noticeId()).isNotNull().isNotEqualTo(first.noticeId());
        }
    }

    private static AgentRun aRun(AgentRunKind kind) {
        return AgentRun.builder()
                .id(UUID.randomUUID())
                .organizationId(UUID.randomUUID())
                .dutyId(UUID.randomUUID())
                .agentUserId(UUID.randomUUID())
                .kind(kind)
                .build();
    }
}
