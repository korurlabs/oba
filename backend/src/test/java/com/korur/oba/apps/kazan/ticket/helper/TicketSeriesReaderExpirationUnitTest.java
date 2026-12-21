package com.korur.oba.apps.kazan.ticket.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;

/**
 * Purpose:
 * Pins how the expiration ticket that follows a renewed expiration is read.
 *
 * Bigger picture:
 * A renewing expiration opens its next ticket only when this one is done, so an open or one-off expiration has no
 * successor and the detail must show none rather than fail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading the next expiration ticket of a series")
class TicketSeriesReaderExpirationUnitTest {

    // Answers the tickets of the series.
    @Mock
    private TicketRepository ticketRepository;

    // The reader under test.
    private TicketSeriesReader reader;

    @BeforeEach
    void setUp() {
        reader = new TicketSeriesReader(ticketRepository);
    }

    private static Ticket anExpirationTicket() {
        Ticket ticket = Ticket.builder().title("Renew the certificate").key("OPS-87").build();
        ticket.setId(UUID.randomUUID());
        return ticket;
    }

    @Nested
    @DisplayName("Finding the next expiration ticket")
    class FindNextExpirationTicket {

        @Test
        @DisplayName("An expiration ticket opened after this one is returned")
        void successorExists_returnsIt() {
            // Arrange
            // A renewed expiration whose completion opened a next ticket.
            UUID ticketId = UUID.randomUUID();
            Ticket nextTicket = anExpirationTicket();
            when(ticketRepository.findFirstByExpiration_PreviousTicketId(ticketId))
                    .thenReturn(Optional.of(nextTicket));

            // Act: the detail of the ticket looks for its successor.
            Ticket successor = reader.findNextExpirationTicket(ticketId);

            // Assert: the next ticket is the one the repository found.
            assertThat(successor).isSameAs(nextTicket);
        }

        @Test
        @DisplayName("An open or one-off expiration with no successor gives null")
        void noSuccessor_returnsNull() {
            // Arrange
            // An expiration that has not been completed, so nothing follows it.
            UUID ticketId = UUID.randomUUID();
            when(ticketRepository.findFirstByExpiration_PreviousTicketId(ticketId)).thenReturn(Optional.empty());

            // Act: the detail of the ticket looks for its successor.
            Ticket successor = reader.findNextExpirationTicket(ticketId);

            // Assert: there is no successor to name.
            assertThat(successor).isNull();
        }
    }
}
