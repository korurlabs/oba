package com.korur.oba.apps.kaya.agentwork.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.enums.AgentDrillSessionEnd;
import com.korur.oba.shrine.agent.event.AgentDrillRunSessionEndedEvent;
import com.korur.oba.shrine.agent.service.AgentDrillRunReader;

@ExtendWith(MockitoExtension.class)
class AgentRunDrillReporterUnitTest {

    @Mock
    private AgentDrillRunReader agentDrillRunReader;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private AgentRunDrillReporter reporter;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID drillRunId = UUID.randomUUID();

    private AgentRun runOf(AgentRunKind kind, UUID runDrillRunId) {
        return AgentRun.builder()
                .id(UUID.randomUUID())
                .organizationId(organizationId)
                .drillRunId(runDrillRunId)
                .agentUserId(UUID.randomUUID())
                .agentOwnerUserId(UUID.randomUUID())
                .kind(kind)
                .state(AgentRunState.RUNNING)
                .build();
    }

    @Nested
    @DisplayName("lockDrillRun: take the drill run row before the agent run row")
    class LockDrillRun {

        @Test
        @DisplayName("A DRILL run locks its drill run")
        void drillRun_locksItsDrillRun() {
            // Arrange
            AgentRun run = runOf(AgentRunKind.DRILL, drillRunId);

            // Act
            reporter.lockDrillRun(run);

            // Assert
            verify(agentDrillRunReader).lock(organizationId, drillRunId);
        }

        @Test
        @DisplayName("A ticket run locks no drill run")
        void ticketRun_locksNothing() {
            // Arrange
            AgentRun run = runOf(AgentRunKind.BUILD, null);

            // Act
            reporter.lockDrillRun(run);

            // Assert
            verifyNoInteractions(agentDrillRunReader);
        }
    }

    @Nested
    @DisplayName("reportEnd: tell the compliance app that a DRILL run ended")
    class ReportEnd {

        @Test
        @DisplayName("A DRILL run that timed out publishes the session end with TIMED_OUT and its reason")
        void drillRunTimedOut_publishesTheSessionEnd() {
            // Arrange
            AgentRun run = runOf(AgentRunKind.DRILL, drillRunId);

            // Act
            reporter.reportEnd(run, AgentRunState.TIMED_OUT, "DEADLINE_PASSED", null);

            // Assert
            verify(applicationEventPublisher).publishEvent(new AgentDrillRunSessionEndedEvent(organizationId,
                    drillRunId, AgentDrillSessionEnd.TIMED_OUT, "DEADLINE_PASSED", null));
        }

        @Test
        @DisplayName("A ticket run publishes nothing")
        void ticketRun_publishesNothing() {
            // Arrange
            AgentRun run = runOf(AgentRunKind.PLAN, null);

            // Act
            reporter.reportEnd(run, AgentRunState.FAILED, "VERIFICATION_FAILED", null);

            // Assert
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A DRILL run whose drill run row was removed publishes nothing")
        void drillRunGone_publishesNothing() {
            // Arrange
            AgentRun run = runOf(AgentRunKind.DRILL, null);

            // Act
            reporter.reportEnd(run, AgentRunState.CANCELLED, "DRILL_RUN_CLOSED", null);

            // Assert
            verify(applicationEventPublisher, never()).publishEvent(any(Object.class));
        }
    }
}
