package com.korur.oba.apps.kazan.ticket.listener;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.event.EventListener;
import org.springframework.transaction.event.TransactionalEventListener;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

// 3. Java SDK
import java.lang.reflect.Method;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.event.TicketMovedToDoneEvent;
import com.korur.oba.apps.kazan.ticket.service.TicketExpirationService;

/**
 * Pins the hand-over of a ticket that reached DONE to the expiration completion, inside the move's transaction.
 */
@ExtendWith(MockitoExtension.class)
class TicketExpirationListenerUnitTest {

    @Mock
    private TicketExpirationService ticketExpirationService;

    @InjectMocks
    private TicketExpirationListener listener;

    @Nested
    @DisplayName("Handing a ticket that reached DONE to the expiration completion")
    class OnTicketMovedToDone {

        @Test
        @DisplayName("The ticket, its organization and the actor of the move go to the expiration completion")
        void ticketMovedToDone_isCompleted() {
            // Arrange: a person or agent moved a ticket to DONE.
            TicketMovedToDoneEvent event = new TicketMovedToDoneEvent(UUID.randomUUID(), UUID.randomUUID(),
                    UUID.randomUUID());

            // Act
            listener.onTicketMovedToDone(event);

            // Assert
            verify(ticketExpirationService).completeExpirationTicket(event.organizationId(), event.ticketId(),
                    event.actorId());
        }

        @Test
        @DisplayName("The completion runs inside the transaction of the move, so a failure rolls the DONE back")
        void handler_runsInsideTheTransactionOfTheMove() throws NoSuchMethodException {
            // Arrange
            Method handler = TicketExpirationListener.class.getMethod("onTicketMovedToDone",
                    TicketMovedToDoneEvent.class);

            // Act and Assert: a plain synchronous listener, not one that waits for the commit.
            assertThat(handler.isAnnotationPresent(EventListener.class)).isTrue();
            assertThat(handler.isAnnotationPresent(TransactionalEventListener.class)).isFalse();
        }
    }
}
