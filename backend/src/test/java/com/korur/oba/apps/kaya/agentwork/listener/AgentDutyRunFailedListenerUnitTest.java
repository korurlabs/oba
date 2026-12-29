package com.korur.oba.apps.kaya.agentwork.listener;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.listener.AgentRunListenerLogConstant;
import com.korur.oba.apps.kaya.agentwork.enums.AgentDutyRunFailure;
import com.korur.oba.apps.kaya.agentwork.event.AgentDutyRunFailedEvent;
import com.korur.oba.apps.kaya.duty.entity.Duty;
import com.korur.oba.apps.kaya.duty.service.DutyQueryService;
import com.korur.oba.connect.routine.core.constant.RoutineConstant;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.logging.constant.LoggingConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.mdc.LoggingMdc;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.event.AgentDutyNoticeRequestedEvent;
import com.korur.oba.shrine.agent.exception.ExceptionDomainAgentError;

@ExtendWith(MockitoExtension.class)
@DisplayName("Telling the person named for a duty that its run failed")
class AgentDutyRunFailedListenerUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID runId = UUID.randomUUID();
    private final UUID dutyId = UUID.randomUUID();
    private final UUID agentId = UUID.randomUUID();
    private final UUID namedPersonId = UUID.randomUUID();

    @Mock
    private DutyQueryService dutyQueryService;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private AgentDutyRunFailedListener listener;

    // A failing test must not leave its context on the thread for the next one.
    @AfterEach
    void clearLoggingContext() {
        LoggingMdc.clearManagedContext();
    }

    @Nested
    @DisplayName("Publishing the notice after the run's end is stored")
    class OnDutyRunFailed {

        // The label and the texts are written out, because everyone who reads Updates sees exactly these words.
        @ParameterizedTest
        @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
                "FAILED | The run failed. An ADMIN, an OWNER or the agent's owner can see it under Runs in the "
                        + "Agents app.",
                "TIMED_OUT | The run did not finish before its deadline. An ADMIN, an OWNER or the agent's owner can "
                        + "see it under Runs in the Agents app.",
                "NEVER_STARTED | The run ended before it started. An ADMIN, an OWNER or the agent's owner can see it "
                        + "under Runs in the Agents app."
        })
        @DisplayName("Each kind of failure gives the named person one notice with its own text")
        void failedRun_tellsTheNamedPerson(AgentDutyRunFailure failure, String noticeText) {
            // Arrange: the duty names a person.
            aDutyWithANamedPerson();

            // Act: the failed end of the run is handled.
            listener.onDutyRunFailed(aFailedRun(failure));

            // Assert: one notice about the run is asked for, in the agent's name and for that person.
            verify(applicationEventPublisher).publishEvent(new AgentDutyNoticeRequestedEvent(organizationId, runId,
                    agentId, noticeText, "Named person", namedPersonId));
            verifyNoMoreInteractions(applicationEventPublisher);
        }

        @ParameterizedTest
        @MethodSource("com.korur.oba.apps.kaya.agentwork.listener.AgentDutyRunFailedListenerUnitTest#noticeRefusals")
        @DisplayName("A notice that is refused never throws and is logged as an error with the run")
        void noticeRefused_isLoggedWithTheRun(RuntimeException refusal) {
            // Arrange: the duty names a person, and the notice is refused.
            aDutyWithANamedPerson();
            doThrow(refusal).when(applicationEventPublisher).publishEvent(any(AgentDutyNoticeRequestedEvent.class));

            // Act and Assert: the refusal does not escape.
            assertThatCode(() -> listener.onDutyRunFailed(aFailedRun(AgentDutyRunFailure.FAILED)))
                    .doesNotThrowAnyException();

            // Assert: the error names the run.
            verify(loggingService).error(any(), eq(LogLayer.HANDLER),
                    eq(AgentRunListenerLogConstant.DUTY_NOTICE_FAILED), eq(refusal), eq(runId), eq(dutyId),
                    eq(AgentDutyRunFailure.FAILED));
        }

        @Test
        @DisplayName("A duty that cannot be read gives no notice and is logged as an error with the run")
        void dutyReadFails_isLoggedWithTheRun() {
            // Arrange: reading the duty fails.
            IllegalStateException readFailure = new IllegalStateException("database unavailable");
            when(dutyQueryService.findDuty(organizationId, dutyId)).thenThrow(readFailure);

            // Act and Assert: the failure does not escape.
            assertThatCode(() -> listener.onDutyRunFailed(aFailedRun(AgentDutyRunFailure.TIMED_OUT)))
                    .doesNotThrowAnyException();

            // Assert: nobody is told, and the error names the run.
            verifyNoInteractions(applicationEventPublisher);
            verify(loggingService).error(any(), eq(LogLayer.HANDLER),
                    eq(AgentRunListenerLogConstant.DUTY_NOTICE_FAILED), eq(readFailure), eq(runId), eq(dutyId),
                    eq(AgentDutyRunFailure.TIMED_OUT));
        }

        @Test
        @DisplayName("A duty that is gone names nobody, so no notice is sent and an error names the run")
        void dutyGone_isLoggedWithTheRun() {
            // Arrange: the duty no longer exists.
            when(dutyQueryService.findDuty(organizationId, dutyId)).thenReturn(Optional.empty());

            // Act: the failed end of the run is handled.
            listener.onDutyRunFailed(aFailedRun(AgentDutyRunFailure.NEVER_STARTED));

            // Assert: nobody is told, and the error names the run.
            verifyNoInteractions(applicationEventPublisher);
            verify(loggingService).error(any(), eq(LogLayer.HANDLER),
                    eq(AgentRunListenerLogConstant.DUTY_NOTICE_DUTY_GONE), eq(runId), eq(dutyId),
                    eq(AgentDutyRunFailure.NEVER_STARTED));
        }

        @Test
        @DisplayName("A notice logs under a request id and the organization, and a failed one leaves neither behind")
        void loggingContext_isSetDuringTheNoticeAndClearedAfterIt() {
            // Arrange: the notice fails, and the context is noted while it is being sent.
            aDutyWithANamedPerson();
            List<String> requestIds = new ArrayList<>();
            List<String> organizations = new ArrayList<>();
            doAnswer((InvocationOnMock invocation) -> {
                requestIds.add(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID));
                organizations.add(LoggingMdc.get(LoggingConstant.KEY_ORGANIZATION_ID));
                throw new TooManyRequestsException();
            }).when(applicationEventPublisher).publishEvent(any(AgentDutyNoticeRequestedEvent.class));

            // Act: the failed end of the run is handled.
            listener.onDutyRunFailed(aFailedRun(AgentDutyRunFailure.FAILED));

            // Assert: the notice was sent under a request id and the duty's organization.
            assertThat(requestIds).hasSize(1).doesNotContainNull();
            assertThat(organizations).containsExactly(organizationId.toString());
            // The next task on this thread starts without a context.
            assertThat(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID)).isNull();
            assertThat(LoggingMdc.get(LoggingConstant.KEY_ORGANIZATION_ID)).isNull();
        }

        // In the ending transaction or on its thread, a failed notice could undo the end or hold its locks longer.
        @Test
        @DisplayName("The notice is sent only after the end is stored, and on the routine executor")
        void notice_isSentAfterTheCommitOnTheRoutineExecutor() throws NoSuchMethodException {
            // Act: the method that handles the failed end is looked up.
            Method method = AgentDutyRunFailedListener.class.getMethod("onDutyRunFailed",
                    AgentDutyRunFailedEvent.class);

            // Assert: it runs after the commit and on that executor.
            assertThat(method.getAnnotation(TransactionalEventListener.class).phase())
                    .isEqualTo(TransactionPhase.AFTER_COMMIT);
            assertThat(method.getAnnotation(Async.class).value()).isEqualTo(RoutineConstant.EXECUTOR_BEAN_NAME);
        }
    }

    // The agent may not post, and the chat limit is reached.
    static List<RuntimeException> noticeRefusals() {
        return List.of(new ForbiddenException(ExceptionDomainAgentError.SEC_AGENT_ACTION_REFUSED),
                new TooManyRequestsException());
    }

    private void aDutyWithANamedPerson() {
        when(dutyQueryService.findDuty(organizationId, dutyId)).thenReturn(Optional.of(
                Duty.builder().id(dutyId).namedUserId(namedPersonId).build()));
    }

    private AgentDutyRunFailedEvent aFailedRun(AgentDutyRunFailure failure) {
        return new AgentDutyRunFailedEvent(organizationId, runId, dutyId, agentId, failure);
    }
}
