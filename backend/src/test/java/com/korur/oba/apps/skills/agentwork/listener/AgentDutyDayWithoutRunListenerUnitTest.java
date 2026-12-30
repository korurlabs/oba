package com.korur.oba.apps.skills.agentwork.listener;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.event.AgentDutyDayWithoutRunEvent;
import com.korur.oba.apps.skills.delivery.DeliveryProposalProperties;
import com.korur.oba.apps.skills.duty.entity.Duty;
import com.korur.oba.apps.skills.duty.enums.DutyStatus;
import com.korur.oba.apps.skills.duty.service.DutyQueryService;
import com.korur.oba.connect.routine.core.constant.RoutineConstant;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.logging.constant.LoggingConstant;
import com.korur.oba.dojo.logging.mdc.LoggingMdc;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.event.AgentDutyNoticeRequestedEvent;

/**
 * Purpose:
 * Proves that a day without a run is told to the person named for an active duty, with a link and the day, that any
 * other duty tells nobody, and that a failed notice never escapes.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-30
 * @updated 2026-12-30
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Telling the person named for a duty that it had no run on a day")
class AgentDutyDayWithoutRunListenerUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID noticeId = UUID.randomUUID();
    private final UUID dutyId = UUID.randomUUID();
    private final UUID agentId = UUID.randomUUID();
    private final UUID namedPersonId = UUID.randomUUID();
    private final AgentDutyDayWithoutRunEvent event = new AgentDutyDayWithoutRunEvent(organizationId, noticeId, dutyId,
            agentId, LocalDate.parse("2026-11-30"));

    @Mock
    private DutyQueryService dutyQueryService;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;
    @Mock
    private LoggingService loggingService;

    private AgentDutyDayWithoutRunListener listener;

    @BeforeEach
    void setUp() {
        listener = aListenerForTheOrigin("https://skills.example.test");
    }

    // A failing test must not leave its context on the thread for the next one.
    @AfterEach
    void clearLoggingContext() {
        LoggingMdc.clearManagedContext();
    }

    @Nested
    @DisplayName("Publishing the notice after the request is stored")
    class OnDayWithoutRun {

        // The text is written out, because everyone who reads Updates sees exactly these words.
        @ParameterizedTest
        @ValueSource(strings = {"https://skills.example.test", "https://skills.example.test/"})
        @DisplayName("The named person gets one notice with the duty's link and the day, however the origin ends")
        void activeDuty_tellsTheNamedPerson(String webUrl) {
            // Arrange: an active duty, and the configured origin of the web app.
            aDutyInStatus(DutyStatus.ACTIVE);

            // Act: the request is handled.
            aListenerForTheOrigin(webUrl).onDayWithoutRun(event);

            // Assert: one notice is asked for, under the request's notice id and in the agent's name.
            verify(applicationEventPublisher).publishEvent(new AgentDutyNoticeRequestedEvent(organizationId, noticeId,
                    agentId, "[This duty](https://skills.example.test/duties/" + dutyId + ") had no run on 2026-11-30 "
                    + "(UTC). An ADMIN or an OWNER can open it in the Agents app.", "Named person", namedPersonId));
            verifyNoMoreInteractions(applicationEventPublisher);
        }

        @ParameterizedTest
        @EnumSource(value = DutyStatus.class, names = "ACTIVE", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("A duty that is no longer active tells nobody")
        void dutyNotActive_tellsNobody(DutyStatus status) {
            // Arrange: the duty was stopped or paused in the meantime.
            aDutyInStatus(status);

            // Act: the request is handled.
            listener.onDayWithoutRun(event);

            // Assert: nobody is told.
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A duty that is gone names nobody, so no notice is sent")
        void dutyGone_tellsNobody() {
            // Arrange: the duty no longer exists.
            when(dutyQueryService.findDuty(organizationId, dutyId)).thenReturn(Optional.empty());

            // Act: the request is handled.
            listener.onDayWithoutRun(event);

            // Assert: nobody is told.
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A duty that cannot be read gives no notice and never throws")
        void dutyReadFails_tellsNobody() {
            // Arrange: reading the duty fails.
            when(dutyQueryService.findDuty(organizationId, dutyId))
                    .thenThrow(new IllegalStateException("database unavailable"));

            // Act and Assert: the failure does not escape.
            assertThatCode(() -> listener.onDayWithoutRun(event)).doesNotThrowAnyException();

            // Assert: nobody is told.
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A refused notice never throws")
        void noticeRefused_doesNotEscape() {
            // Arrange: the notice of an active duty is refused.
            aDutyInStatus(DutyStatus.ACTIVE);
            doThrow(new TooManyRequestsException()).when(applicationEventPublisher)
                    .publishEvent(any(AgentDutyNoticeRequestedEvent.class));

            // Act and Assert: the refusal does not escape.
            assertThatCode(() -> listener.onDayWithoutRun(event)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("The log context is set during the notice and cleared after it")
        void loggingContext_isSetDuringTheNoticeAndClearedAfterIt() {
            // Arrange: the notice is refused, and the context is noted while it is being sent.
            aDutyInStatus(DutyStatus.ACTIVE);
            List<String> requestIds = new ArrayList<>();
            List<String> organizations = new ArrayList<>();
            doAnswer((InvocationOnMock invocation) -> {
                requestIds.add(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID));
                organizations.add(LoggingMdc.get(LoggingConstant.KEY_ORGANIZATION_ID));
                throw new TooManyRequestsException();
            }).when(applicationEventPublisher).publishEvent(any(AgentDutyNoticeRequestedEvent.class));

            // Act: the request is handled.
            listener.onDayWithoutRun(event);

            // Assert: the notice was sent under a request id and the duty's organization.
            assertThat(requestIds).hasSize(1).doesNotContainNull();
            assertThat(organizations).containsExactly(organizationId.toString());
            // The next task on this thread starts without a context.
            assertThat(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID)).isNull();
            assertThat(LoggingMdc.get(LoggingConstant.KEY_ORGANIZATION_ID)).isNull();
        }

        // Before the commit or on the publisher's thread, a failed notice could undo the finding or hold its locks.
        @Test
        @DisplayName("The notice is sent only after the request is stored, and on the routine executor")
        void notice_isSentAfterTheCommitOnTheRoutineExecutor() throws NoSuchMethodException {
            // Act: the method that handles the request is looked up.
            Method method = AgentDutyDayWithoutRunListener.class.getMethod("onDayWithoutRun",
                    AgentDutyDayWithoutRunEvent.class);

            // Assert: it runs after the commit and on that executor.
            assertThat(method.getAnnotation(TransactionalEventListener.class).phase())
                    .isEqualTo(TransactionPhase.AFTER_COMMIT);
            assertThat(method.getAnnotation(Async.class).value()).isEqualTo(RoutineConstant.EXECUTOR_BEAN_NAME);
        }
    }

    // The properties are a record, so the listener is built by hand.
    private AgentDutyDayWithoutRunListener aListenerForTheOrigin(String webUrl) {
        return new AgentDutyDayWithoutRunListener(dutyQueryService, new DeliveryProposalProperties(webUrl),
                applicationEventPublisher, loggingService);
    }

    // The builder's default status is STOPPED, so every test says the status it needs.
    private void aDutyInStatus(DutyStatus status) {
        when(dutyQueryService.findDuty(organizationId, dutyId)).thenReturn(Optional.of(
                Duty.builder().id(dutyId).namedUserId(namedPersonId).status(status).build()));
    }
}
