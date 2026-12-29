package com.korur.oba.apps.kaya.agentwork.helper;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.helper.AgentDutyRunNoticeRequesterLogConstant;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentDutyRunFailure;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.event.AgentDutyRunFailedEvent;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
@DisplayName("Asking for the notice of a failed duty run")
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
            // This line is the only trace of a notice that is lost before it is handled.
            verify(loggingService).info(any(), eq(LogLayer.HELPER),
                    eq(AgentDutyRunNoticeRequesterLogConstant.NOTICE_REQUESTED), eq(dutyRun.getId()),
                    eq(dutyRun.getDutyId()), eq(failure));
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
