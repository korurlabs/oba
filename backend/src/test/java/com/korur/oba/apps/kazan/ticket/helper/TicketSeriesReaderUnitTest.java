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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;

/**
 * Purpose:
 * Pins how the neighbours of a ticket in a recurring series are read: the ticket it follows and the ticket that
 * follows it.
 *
 * Bigger picture:
 * The first ticket of a series follows none, and a ticket deleted since must not break the detail of a finished
 * drill, so a missing neighbour is null and never an error.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading the neighbours of a ticket in a series")
class TicketSeriesReaderUnitTest {

    // Answers the tickets of the series.
    @Mock
    private TicketRepository ticketRepository;

    // The reader under test.
    private TicketSeriesReader reader;

    @BeforeEach
    void setUp() {
        reader = new TicketSeriesReader(ticketRepository);
    }

    private static Ticket aTicket() {
        Ticket ticket = Ticket.builder().title("T").key("B-1").build();
        ticket.setId(UUID.randomUUID());
        return ticket;
    }

    @Nested
    @DisplayName("Finding the previous ticket")
    class FindPreviousTicket {

        @Test
        @DisplayName("No previous ticket ID gives null and reads nothing")
        void nullId_returnsNullWithoutReading() {
            // Arrange
            UUID previousTicketId = null;

            // Act
            Ticket result = reader.findPreviousTicket(previousTicketId);

            // Assert
            assertThat(result).isNull();
            verifyNoInteractions(ticketRepository);
        }

        @Test
        @DisplayName("A ticket that no longer exists gives null")
        void missingTicket_returnsNull() {
            // Arrange
            UUID previousTicketId = UUID.randomUUID();
            when(ticketRepository.findById(previousTicketId)).thenReturn(Optional.empty());

            // Act
            Ticket result = reader.findPreviousTicket(previousTicketId);

            // Assert
            assertThat(result).isNull();
        }

        @Test
        @DisplayName("A ticket that exists is returned")
        void foundTicket_returnsIt() {
            // Arrange
            Ticket previous = aTicket();
            when(ticketRepository.findById(previous.getId())).thenReturn(Optional.of(previous));

            // Act
            Ticket result = reader.findPreviousTicket(previous.getId());

            // Assert
            assertThat(result).isSameAs(previous);
        }
    }

    @Nested
    @DisplayName("Finding the next drill ticket")
    class FindNextDrillTicket {

        @Test
        @DisplayName("A drill ticket opened after this one is returned")
        void successorExists_returnsIt() {
            // Arrange
            UUID ticketId = UUID.randomUUID();
            Ticket next = aTicket();
            when(ticketRepository.findFirstByDrill_PreviousTicketId(ticketId)).thenReturn(Optional.of(next));

            // Act
            Ticket result = reader.findNextDrillTicket(ticketId);

            // Assert
            assertThat(result).isSameAs(next);
        }

        @Test
        @DisplayName("An open drill with no successor yet gives null")
        void noSuccessor_returnsNull() {
            // Arrange
            UUID ticketId = UUID.randomUUID();
            when(ticketRepository.findFirstByDrill_PreviousTicketId(ticketId)).thenReturn(Optional.empty());

            // Act
            Ticket result = reader.findNextDrillTicket(ticketId);

            // Assert
            assertThat(result).isNull();
        }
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
            Ticket nextTicket = aTicket();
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
