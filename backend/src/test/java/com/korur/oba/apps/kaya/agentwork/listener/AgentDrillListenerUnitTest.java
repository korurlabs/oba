package com.korur.oba.apps.kaya.agentwork.listener;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionalEventListener;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunService;
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.shrine.agent.event.AgentDrillRunCancelledEvent;
import com.korur.oba.shrine.agent.event.AgentDrillRunRequestedEvent;

@ExtendWith(MockitoExtension.class)
class AgentDrillListenerUnitTest {

    @Mock
    private AgentRunService agentRunService;

    @InjectMocks
    private AgentDrillListener listener;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID drillRunId = UUID.randomUUID();
    private final UUID agentId = UUID.randomUUID();

    @Nested
    @DisplayName("onAgentDrillRunRequested: queue the agent run of a started drill run")
    class OnAgentDrillRunRequested {

        @Test
        @DisplayName("A started drill run passes its organization, drill run and agent to the DRILL enqueue")
        void drillRunStarted_queuesTheDrillRunForItsAgent() {
            // Arrange
            AgentDrillRunRequestedEvent event = new AgentDrillRunRequestedEvent(organizationId, drillRunId, agentId);

            // Act
            listener.onAgentDrillRunRequested(event);

            // Assert
            verify(agentRunService).enqueueDrill(organizationId, drillRunId, agentId);
        }

        @Test
        @DisplayName("A refused DRILL run is thrown back unchanged, so the Start rolls back")
        void runRefused_throwsTheRefusal() {
            // Arrange
            ValidationException refusal = new ValidationException(ExceptionDomainKayaError.AGW_RUN_AGENT_NOT_STARTABLE,
                    Map.of(AgentRunConstant.FIELD_DRILL_RUN_ID, drillRunId.toString()));
            when(agentRunService.enqueueDrill(organizationId, drillRunId, agentId)).thenThrow(refusal);
            AgentDrillRunRequestedEvent event = new AgentDrillRunRequestedEvent(organizationId, drillRunId, agentId);

            // Act and Assert
            assertThatThrownBy(() -> listener.onAgentDrillRunRequested(event)).isSameAs(refusal);
        }
    }

    @Nested
    @DisplayName("onAgentDrillRunCancelled: cancel the agent run of a cancelled drill run")
    class OnAgentDrillRunCancelled {

        @Test
        @DisplayName("A cancelled drill run cancels its open agent run with the reason DRILL_RUN_CANCELLED")
        void drillRunCancelled_cancelsItsAgentRun() {
            // Arrange
            AgentDrillRunCancelledEvent event = new AgentDrillRunCancelledEvent(organizationId, drillRunId);

            // Act
            listener.onAgentDrillRunCancelled(event);

            // Assert
            verify(agentRunService).cancelDrillRuns(organizationId, drillRunId,
                    AgentRunConstant.REASON_DRILL_RUN_CANCELLED);
        }
    }

    @Nested
    @DisplayName("Handlers: run inside the compliance app's transaction")
    class Handlers {

        @Test
        @DisplayName("Every handler is a plain event listener, neither transactional-after-commit nor asynchronous")
        void everyHandler_runsSynchronously() throws NoSuchMethodException {
            // Arrange
            List<Method> handlers = List.of(
                    AgentDrillListener.class.getMethod("onAgentDrillRunRequested", AgentDrillRunRequestedEvent.class),
                    AgentDrillListener.class.getMethod("onAgentDrillRunCancelled", AgentDrillRunCancelledEvent.class));

            // Act and Assert
            for (Method method : handlers) {
                assertThat(method.getAnnotation(EventListener.class)).as(method.getName()).isNotNull();
                assertThat(method.getAnnotation(TransactionalEventListener.class)).as(method.getName()).isNull();
                assertThat(method.getAnnotation(Async.class)).as(method.getName()).isNull();
            }
        }
    }
}
