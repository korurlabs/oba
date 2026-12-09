package com.korur.oba.apps.kazan.ticket.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backlog.entity.Backlog;
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.board.repository.BoardRepository;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.enums.MissionRank;
import com.korur.oba.apps.kazan.ticket.enums.TicketPriority;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

@ExtendWith(MockitoExtension.class)
class TicketCreationHelperUnitTest {

    @Mock
    private BoardRepository boardRepository;

    @Mock
    private TicketRepository ticketRepository;

    private TicketCreationHelper ticketCreationHelper;

    private Board board;
    private Backlog backlog;

    @BeforeEach
    void setUp() {
        // The normalizers are real: the backlog status and the TASK alias are rules of the save.
        ticketCreationHelper = new TicketCreationHelper(boardRepository, ticketRepository,
                new TicketStatusNormalizer(new LoggingService()), new TicketTypeNormalizer(new LoggingService()));
        board = Board.builder().name("Ops").prefix("OPS").build();
        board.setId(UUID.randomUUID());
        backlog = Backlog.builder().board(board).build();
        backlog.setId(UUID.randomUUID());
    }

    @Nested
    @DisplayName("Claiming the next ticket key of a board")
    class ClaimNextTicketKey {

        @Test
        @DisplayName("The key is the board prefix and the next number of the board's counter")
        void board_getsThePrefixAndTheNextNumber() {
            // Arrange: the board's counter moves to 12.
            when(boardRepository.incrementAndGetTicketCounter(board.getId())).thenReturn(12L);

            // Act
            String key = ticketCreationHelper.claimNextTicketKey(board);

            // Assert
            assertThat(key).isEqualTo("OPS-12");
        }
    }

    @Nested
    @DisplayName("Saving a TODO ticket straight into a backlog")
    class SaveTodoBacklogTicket {

        private Ticket saveAndCapture(TicketType type, User creator) {
            when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));
            ticketCreationHelper.saveTodoBacklogTicket(board, backlog, "Restore", "Restore the backup", "OPS-12",
                    type, TicketPriority.HIGH, created -> created.setCreatedBy(creator));
            ArgumentCaptor<Ticket> saved = ArgumentCaptor.forClass(Ticket.class);
            verify(ticketRepository).save(saved.capture());
            return saved.getValue();
        }

        @Test
        @DisplayName("The ticket is a TODO ticket of size M in the backlog, with the given text, key and creator")
        void anyTicket_isATodoBacklogTicket() {
            // Arrange
            User creator = User.builder().build();
            creator.setId(UUID.randomUUID());

            // Act
            Ticket ticket = saveAndCapture(TicketType.BUG, creator);

            // Assert
            assertThat(ticket.getStatus()).isEqualTo(TicketStatus.TODO);
            assertThat(ticket.getMissionRank()).isEqualTo(MissionRank.M);
            assertThat(ticket.getBoard()).isSameAs(board);
            assertThat(ticket.getBacklog()).isSameAs(backlog);
            assertThat(ticket.getTitle()).isEqualTo("Restore");
            assertThat(ticket.getDescription()).isEqualTo("Restore the backup");
            assertThat(ticket.getKey()).isEqualTo("OPS-12");
            assertThat(ticket.getType()).isEqualTo(TicketType.BUG);
            assertThat(ticket.getPriority()).isEqualTo(TicketPriority.HIGH);
            assertThat(ticket.getCreatedBy()).isSameAs(creator);
        }

        @Test
        @SuppressWarnings("deprecation")
        @DisplayName("The deprecated TASK type is stored as FEATURE")
        void typeTask_storesFeature() {
            // Arrange
            User creator = User.builder().build();

            // Act
            Ticket ticket = saveAndCapture(TicketType.TASK, creator);

            // Assert
            assertThat(ticket.getType()).isEqualTo(TicketType.FEATURE);
        }
    }
}
