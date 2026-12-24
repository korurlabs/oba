package com.korur.oba.apps.kazan.ticket.event;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.enums.UserKind;

class TicketAssigneesAddedEventUnitTest {

    @Nested
    @DisplayName("Printing the event in a log line")
    class ToString {

        @Test
        @DisplayName("The printed event names the ticket by its id and never shows its title")
        void eventIsPrinted_ticketTitleIsLeftOut() {
            // Arrange
            // A person assigned one other person to a ticket whose title is private to its board.
            UUID ticketId = UUID.randomUUID();
            String privateTitle = "Dismissal of the finance lead";
            TicketAssigneesAddedEvent event = new TicketAssigneesAddedEvent(UUID.randomUUID(), ticketId, "KZN-311",
                    privateTitle, List.of(UUID.randomUUID()), List.of(), UUID.randomUUID(), UserKind.HUMAN);

            // Act: a log line prints the event.
            String printedEvent = event.toString();

            // Assert: the ticket can be found by its id, and the title is not shown.
            assertThat(printedEvent).contains(ticketId.toString());
            assertThat(printedEvent).doesNotContain(privateTitle);
        }
    }
}
