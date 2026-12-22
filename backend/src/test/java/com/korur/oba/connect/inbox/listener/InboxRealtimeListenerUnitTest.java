package com.korur.oba.connect.inbox.listener;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.messaging.MessageDeliveryException;

// 2. Third-party
import org.mockito.Mock;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.inbox.dto.signal.InboxUnreadSignal;
import com.korur.oba.connect.inbox.event.InboxChangedEvent;
import com.korur.oba.connect.inbox.service.InboxQueryService;
import com.korur.oba.connect.realtime.service.RealtimeSignalBus;
import com.korur.oba.dojo.logging.constant.LoggingConstant;
import com.korur.oba.dojo.logging.mdc.LoggingMdc;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Proves that each member whose inbox changed gets their own unread count, that a failure for one
 * member does not reach the next, and that the logging context lasts only as long as the work.
 *
 * Bigger picture:
 * The listener is called directly, so running after the commit and on another thread is not
 * covered here.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
class InboxRealtimeListenerUnitTest {

    // Clients subscribe to this name, so the test spells it out.
    private static final String INBOX_QUEUE = "/queue/inbox";

    private final UUID organizationId = UUID.randomUUID();
    private final UUID anna = UUID.randomUUID();
    private final UUID bram = UUID.randomUUID();

    @Mock
    private InboxQueryService inboxQueryService;

    @Mock
    private RealtimeSignalBus realtimeSignalBus;

    @Mock
    private LoggingService loggingService;

    private InboxRealtimeListener listener;

    @BeforeEach
    void setUp() {
        // No context of an earlier test on this thread may hide a missing one.
        LoggingMdc.clearManagedContext();
        listener = new InboxRealtimeListener(inboxQueryService, realtimeSignalBus, loggingService);
    }

    @AfterEach
    void tearDown() {
        // A failed test leaves no context behind for the next one.
        LoggingMdc.clearManagedContext();
    }

    private InboxChangedEvent aChangeOfTheInboxOf(UUID... members) {
        return new InboxChangedEvent(organizationId, List.of(members));
    }

    @Nested
    @DisplayName("Telling members their unread count after their inbox changed")
    class OnInboxChanged {

        @Test
        @DisplayName("Each member receives their own unread count, in the organization whose inbox changed")
        void severalUsers_eachReceivesTheirOwnCount() {
            // Arrange
            // Anna has two unread notifications.
            when(inboxQueryService.countUnread(organizationId, anna)).thenReturn(2);
            // Bram has five.
            when(inboxQueryService.countUnread(organizationId, bram)).thenReturn(5);

            // Act: the inbox of both has changed.
            listener.onInboxChanged(aChangeOfTheInboxOf(anna, bram));

            // Assert
            // Anna is told two and Bram five.
            verify(realtimeSignalBus).publishToUser(anna, organizationId, INBOX_QUEUE, InboxUnreadSignal.of(2));
            verify(realtimeSignalBus).publishToUser(bram, organizationId, INBOX_QUEUE, InboxUnreadSignal.of(5));
            // Nobody is told anything else.
            verifyNoMoreInteractions(realtimeSignalBus);
        }

        @Test
        @DisplayName("When one member's notifications cannot be counted, the next member is still told")
        void failingCount_nextUserIsStillSignalled() {
            // Arrange
            // Anna's unread notifications cannot be counted.
            when(inboxQueryService.countUnread(organizationId, anna))
                    .thenThrow(new IllegalStateException("database down"));
            // Bram has five unread notifications.
            when(inboxQueryService.countUnread(organizationId, bram)).thenReturn(5);

            // Act: the inbox of both has changed.
            Throwable failure = catchThrowable(() -> listener.onInboxChanged(aChangeOfTheInboxOf(anna, bram)));

            // Assert
            // The failure stays inside the listener.
            assertThat(failure).isNull();
            // Only Bram is told, because there is no count to tell Anna.
            verify(realtimeSignalBus).publishToUser(bram, organizationId, INBOX_QUEUE, InboxUnreadSignal.of(5));
            verifyNoMoreInteractions(realtimeSignalBus);
        }

        @Test
        @DisplayName("When one member's signal cannot be delivered, the next member is still told")
        void failingBus_nextUserIsStillSignalled() {
            // Arrange
            // Anna has two unread notifications and Bram five.
            when(inboxQueryService.countUnread(organizationId, anna)).thenReturn(2);
            when(inboxQueryService.countUnread(organizationId, bram)).thenReturn(5);
            // The signal to Anna cannot be delivered.
            doThrow(new MessageDeliveryException("broker down")).when(realtimeSignalBus)
                    .publishToUser(anna, organizationId, INBOX_QUEUE, InboxUnreadSignal.of(2));

            // Act: the inbox of both has changed.
            Throwable failure = catchThrowable(() -> listener.onInboxChanged(aChangeOfTheInboxOf(anna, bram)));

            // Assert
            // The failure stays inside the listener.
            assertThat(failure).isNull();
            // Bram is told his count.
            verify(realtimeSignalBus).publishToUser(bram, organizationId, INBOX_QUEUE, InboxUnreadSignal.of(5));
        }

        @Test
        @DisplayName("While members are told, log lines carry a request id and the organization")
        void duringTheWork_logContextNamesRequestAndOrganization() {
            // Arrange: the logging context is noted while Anna's notifications are counted.
            Map<String, String> contextDuringTheWork = new HashMap<>();
            when(inboxQueryService.countUnread(organizationId, anna)).thenAnswer((InvocationOnMock invocation) -> {
                contextDuringTheWork.put(LoggingConstant.KEY_REQUEST_ID,
                        LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID));
                contextDuringTheWork.put(LoggingConstant.KEY_ORGANIZATION_ID,
                        LoggingMdc.get(LoggingConstant.KEY_ORGANIZATION_ID));
                return 2;
            });

            // Act: Anna's inbox has changed.
            listener.onInboxChanged(aChangeOfTheInboxOf(anna));

            // Assert
            // The work has a request id of its own.
            assertThat(contextDuringTheWork.get(LoggingConstant.KEY_REQUEST_ID)).isNotBlank();
            // The organization is the one whose inbox changed.
            assertThat(contextDuringTheWork.get(LoggingConstant.KEY_ORGANIZATION_ID))
                    .isEqualTo(organizationId.toString());
        }

        @Test
        @DisplayName("Once the members are told, no logging context is left for the next task")
        void afterwards_noLogContextIsLeft() {
            // Arrange: Anna has two unread notifications.
            when(inboxQueryService.countUnread(organizationId, anna)).thenReturn(2);

            // Act: Anna's inbox has changed.
            listener.onInboxChanged(aChangeOfTheInboxOf(anna));

            // Assert: the next task on this thread starts without a context.
            assertThat(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID)).isNull();
            assertThat(LoggingMdc.get(LoggingConstant.KEY_ORGANIZATION_ID)).isNull();
        }

        @Test
        @DisplayName("After a failure, no logging context is left for the next task either")
        void afterAFailure_noLogContextIsLeft() {
            // Arrange: Anna's unread notifications cannot be counted.
            when(inboxQueryService.countUnread(organizationId, anna))
                    .thenThrow(new IllegalStateException("database down"));

            // Act: Anna's inbox has changed.
            listener.onInboxChanged(aChangeOfTheInboxOf(anna));

            // Assert: the next task on this thread starts without a context.
            assertThat(LoggingMdc.get(LoggingConstant.KEY_REQUEST_ID)).isNull();
            assertThat(LoggingMdc.get(LoggingConstant.KEY_ORGANIZATION_ID)).isNull();
        }
    }
}
