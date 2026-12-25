package com.korur.oba.apps.kazan.ticket.service.impl;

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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backlog.entity.Backlog;
import com.korur.oba.apps.kazan.backlog.validator.BacklogValidator;
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.board.repository.BoardRepository;
import com.korur.oba.apps.kazan.board.service.BoardQueryService;
import com.korur.oba.apps.kazan.board.validator.BoardValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketAssignee;
import com.korur.oba.apps.kazan.ticket.entity.TicketReviewer;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketDrill;
import com.korur.oba.apps.kazan.ticket.enums.TicketDrillOutcome;
import com.korur.oba.apps.kazan.ticket.enums.TicketDrillType;
import com.korur.oba.apps.kazan.ticket.enums.TicketPriority;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.helper.TicketCreationHelper;
import com.korur.oba.apps.kazan.ticket.helper.TicketStatusNormalizer;
import com.korur.oba.apps.kazan.ticket.helper.TicketTypeNormalizer;
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;

@ExtendWith(MockitoExtension.class)
class TicketDrillServiceImplUnitTest {

    // 23:30 in Amsterdam on 8 December is already 9 December there, but still 8 December in UTC.
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-08T23:30:00Z"),
            ZoneId.of("Europe/Amsterdam"));

    @Mock
    private TicketQueryService ticketQueryService;

    @Mock
    private TicketRepository ticketRepository;

    @Mock
    private BoardRepository boardRepository;

    @Mock
    private BoardQueryService boardQueryService;

    @Mock
    private BoardValidator boardValidator;

    @Mock
    private BacklogValidator backlogValidator;

    @Mock
    private AppAccessQueryService appAccessQueryService;

    @Mock
    private TicketStatusNormalizer ticketStatusNormalizer;

    @Mock
    private TicketTypeNormalizer ticketTypeNormalizer;

    @Mock
    private LoggingService loggingService;

    private TicketDrillServiceImpl ticketDrillService;

    @BeforeEach
    void setUp() {
        // The real creation helper stores the next ticket, so the saved ticket is what the tests read.
        TicketCreationHelper ticketCreationHelper = new TicketCreationHelper(boardRepository, ticketRepository,
                ticketStatusNormalizer, ticketTypeNormalizer);
        ticketDrillService = new TicketDrillServiceImpl(ticketQueryService, boardValidator, backlogValidator,
                boardQueryService, appAccessQueryService, ticketCreationHelper, CLOCK, loggingService);
    }

    @Nested
    @DisplayName("Completing a ticket that reached DONE")
    class CompleteDrillTicket {

        private final UUID organizationId = UUID.randomUUID();
        private final UUID actorId = UUID.randomUUID();

        private Ticket aDoneDrillTicket(Integer intervalMonths) {
            Board board = Board.builder().name("Ops").prefix("OPS").build();
            board.setId(UUID.randomUUID());
            Ticket ticket = Ticket.builder()
                    .key("OPS-7")
                    .title("Restore the database backup")
                    .type(TicketType.DRILL)
                    .status(TicketStatus.DONE)
                    .board(board)
                    .drill(TicketDrill.builder().type(TicketDrillType.PROCEDURE_TEST).runbookId(UUID.randomUUID())
                            .intervalMonths(intervalMonths).build())
                    .build();
            ticket.setId(UUID.randomUUID());
            when(ticketQueryService.getEntityById(ticket.getId())).thenReturn(ticket);
            return ticket;
        }

        @Test
        @DisplayName("A ticket that is no drill opens no next ticket")
        void ticketWithoutDrill_opensNothing() {
            // Arrange: a feature that reached DONE.
            Ticket feature = Ticket.builder().key("OPS-3").title("Export").type(TicketType.FEATURE)
                    .status(TicketStatus.DONE).build();
            feature.setId(UUID.randomUUID());
            when(ticketQueryService.getEntityById(feature.getId())).thenReturn(feature);

            // Act
            ticketDrillService.completeDrillTicket(organizationId, feature.getId(), actorId);

            // Assert: no successor is looked up, no key is taken and nothing is saved.
            verify(ticketQueryService, never()).hasLiveDrillSuccessor(any());
            verifyNoInteractions(boardRepository, ticketRepository);
        }

        @Test
        @DisplayName("A recurring drill opens the next ticket due at the start of the UTC completion day plus the "
                + "interval")
        void recurringDrill_opensTheNextTicket() {
            // Arrange: a six-month drill without a successor, on a board with a backlog.
            Ticket ticket = aDoneDrillTicket(6);
            Board board = ticket.getBoard();
            when(ticketQueryService.hasLiveDrillSuccessor(ticket.getId())).thenReturn(false);
            when(backlogValidator.ensureBacklogExistsByBoardId(board.getId()))
                    .thenReturn(Backlog.builder().board(board).build());
            when(boardQueryService.lockForUpdate(board.getId())).thenReturn(board);
            when(boardRepository.incrementAndGetTicketCounter(board.getId())).thenReturn(8L);
            when(appAccessQueryService.findUserIdsWithAppAccess(eq(organizationId), eq(App.KAZAN), anyCollection()))
                    .thenReturn(Set.of());
            when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

            // Act
            ticketDrillService.completeDrillTicket(organizationId, ticket.getId(), actorId);

            // Assert: the next ticket is due at midnight UTC six months after the UTC completion day.
            ArgumentCaptor<Ticket> saved = ArgumentCaptor.forClass(Ticket.class);
            verify(ticketRepository).save(saved.capture());
            assertThat(saved.getValue().getKey()).isEqualTo("OPS-8");
            assertThat(saved.getValue().getDueDate()).isEqualTo(Instant.parse("2027-06-08T00:00:00Z"));
            assertThat(saved.getValue().getDrill().getPreviousTicketId()).isEqualTo(ticket.getId());
        }

        @Test
        @DisplayName("A one-off drill opens no next ticket")
        void oneOffDrill_opensNothing() {
            // Arrange: a drill without an interval.
            Ticket ticket = aDoneDrillTicket(null);

            // Act
            ticketDrillService.completeDrillTicket(organizationId, ticket.getId(), actorId);

            // Assert: no successor is looked up or opened.
            verify(ticketQueryService, never()).hasLiveDrillSuccessor(any());
            verifyNoInteractions(boardRepository, ticketRepository);
        }

        @Test
        @DisplayName("A drill ticket that already has a live next ticket opens no second one")
        void existingSuccessor_opensNoSecondTicket() {
            // Arrange: a person reopened and closed the ticket after its successor was opened.
            Ticket ticket = aDoneDrillTicket(6);
            when(ticketQueryService.hasLiveDrillSuccessor(ticket.getId())).thenReturn(true);

            // Act
            ticketDrillService.completeDrillTicket(organizationId, ticket.getId(), actorId);

            // Assert
            verifyNoInteractions(boardRepository, ticketRepository);
        }
    }

    @Nested
    @DisplayName("Opening the next ticket of a recurring drill")
    class OpenNextDrillTicket {

        private final UUID organizationId = UUID.randomUUID();
        private final Instant dueDate = Instant.parse("2027-06-08T00:00:00Z");

        private Board board;
        private Backlog backlog;
        private Ticket previousTicket;
        private User creator;
        private User agent;
        private User reviewer;
        private UUID controlId;

        @BeforeEach
        void setUpFixtures() {
            board = Board.builder().name("Ops").prefix("OPS").build();
            board.setId(UUID.randomUUID());
            board.setOrganizationId(organizationId);
            backlog = Backlog.builder().board(board).build();
            backlog.setId(UUID.randomUUID());
            creator = aUser();
            agent = aUser();
            reviewer = aUser();
            controlId = UUID.randomUUID();
            previousTicket = aFinishedDrillTicket();
            lenient().when(ticketQueryService.getEntityById(previousTicket.getId())).thenReturn(previousTicket);
            lenient().when(backlogValidator.ensureBacklogExistsByBoardId(board.getId())).thenReturn(backlog);
            lenient().when(boardQueryService.lockForUpdate(board.getId())).thenReturn(board);
            lenient().when(boardRepository.incrementAndGetTicketCounter(board.getId())).thenReturn(12L);
            lenient().when(ticketRepository.save(any(Ticket.class)))
                    .thenAnswer(invocation -> invocation.getArgument(0));
        }

        private User aUser() {
            User user = User.builder().build();
            user.setId(UUID.randomUUID());
            return user;
        }

        private Ticket aFinishedDrillTicket() {
            Ticket ticket = Ticket.builder()
                    .key("OPS-7")
                    .title("Restore the database backup")
                    .description("Restore the latest backup to a scratch database.")
                    .type(TicketType.DRILL)
                    .priority(TicketPriority.P2)
                    .status(TicketStatus.DONE)
                    .board(board)
                    .createdBy(creator)
                    .controlId(controlId)
                    .drill(TicketDrill.builder().type(TicketDrillType.PROCEDURE_TEST)
                            .runbookId(UUID.randomUUID()).intervalMonths(6).build())
                    .build();
            ticket.setId(UUID.randomUUID());
            ticket.getAssignees().add(TicketAssignee.builder().ticket(ticket).user(agent).build());
            ticket.getReviewers().add(TicketReviewer.builder().ticket(ticket).user(reviewer).build());
            return ticket;
        }

        private List<UUID> usersOf(Ticket ticket) {
            List<UUID> users = new ArrayList<>();
            for (TicketAssignee assignee : ticket.getAssignees()) {
                users.add(assignee.getUser().getId());
            }
            for (TicketReviewer ticketReviewer : ticket.getReviewers()) {
                users.add(ticketReviewer.getUser().getId());
            }
            return users;
        }

        @Test
        @DisplayName("The next ticket is a TODO drill in the board's backlog with the next key, the previous text, "
                + "drill details and creator, the given due date and the finished ticket as its previous ticket")
        void recurringDrill_copiesTheFinishedTicket() {
            // Arrange: everyone on the finished ticket may still open Kazan.
            when(appAccessQueryService.findUserIdsWithAppAccess(eq(organizationId), eq(App.KAZAN), anyCollection()))
                    .thenReturn(Set.of(agent.getId(), reviewer.getId()));

            // Act: the finished drill ticket asks for its successor.
            Ticket nextTicket = ticketDrillService.openNextDrillTicket(organizationId, previousTicket.getId(),
                    dueDate);

            // Assert: the successor repeats the drill on the same board, due on the given day.
            assertThat(nextTicket.getKey()).isEqualTo("OPS-12");
            assertThat(nextTicket.getType()).isEqualTo(TicketType.DRILL);
            assertThat(nextTicket.getStatus()).isEqualTo(TicketStatus.TODO);
            assertThat(nextTicket.getBoard()).isSameAs(board);
            assertThat(nextTicket.getBacklog()).isSameAs(backlog);
            assertThat(nextTicket.getTitle()).isEqualTo("Restore the database backup");
            assertThat(nextTicket.getPriority()).isEqualTo(TicketPriority.P2);
            assertThat(nextTicket.getCreatedBy()).isSameAs(creator);
            assertThat(nextTicket.getDueDate()).isEqualTo(dueDate);
            assertThat(nextTicket.getDrill().getType()).isEqualTo(TicketDrillType.PROCEDURE_TEST);
            assertThat(nextTicket.getDrill().getRunbookId()).isEqualTo(previousTicket.getDrill().getRunbookId());
            assertThat(nextTicket.getDrill().getIntervalMonths()).isEqualTo(6);
            assertThat(nextTicket.getDrill().getPreviousTicketId()).isEqualTo(previousTicket.getId());
        }

        @Test
        @DisplayName("A chaos experiment's successor takes over the five experiment fields and names no runbook")
        void recurringChaosExperiment_copiesTheExperiment() {
            // Arrange: the finished drill is a chaos experiment.
            previousTicket.setDrill(TicketDrill.builder().type(TicketDrillType.CHAOS_EXPERIMENT).intervalMonths(3)
                    .hypothesis("Checkout stays up").scope("API pods in staging").allowedFaults("Kill one pod")
                    .abortConditions("Error rate above 5%").rollback("Scale back to three pods")
                    .scenario("One pod dies at noon").successCriteria("No failed orders")
                    .outcome(TicketDrillOutcome.PASSED).build());
            when(appAccessQueryService.findUserIdsWithAppAccess(eq(organizationId), eq(App.KAZAN), anyCollection()))
                    .thenReturn(Set.of(agent.getId(), reviewer.getId()));

            // Act
            Ticket nextTicket = ticketDrillService.openNextDrillTicket(organizationId, previousTicket.getId(),
                    dueDate);

            // Assert: the experiment repeats as stated; the next run picks its own fault and target.
            TicketDrill nextDrill = nextTicket.getDrill();
            assertThat(nextDrill.getType()).isEqualTo(TicketDrillType.CHAOS_EXPERIMENT);
            assertThat(nextDrill.getRunbookId()).isNull();
            assertThat(nextDrill.getHypothesis()).isEqualTo("Checkout stays up");
            assertThat(nextDrill.getScope()).isEqualTo("API pods in staging");
            assertThat(nextDrill.getAllowedFaults()).isEqualTo("Kill one pod");
            assertThat(nextDrill.getAbortConditions()).isEqualTo("Error rate above 5%");
            assertThat(nextDrill.getRollback()).isEqualTo("Scale back to three pods");
            assertThat(nextDrill.getScenario()).isEqualTo("One pod dies at noon");
            assertThat(nextDrill.getSuccessCriteria()).isEqualTo("No failed orders");
            // Assert: the outcome judged the finished drill, so the next one starts without it.
            assertThat(nextDrill.getOutcome()).isNull();
            assertThat(nextTicket.getControlId()).isEqualTo(controlId);
        }

        @Test
        @DisplayName("A response exercise's successor works the same playbook and names no runbook")
        void recurringResponseExercise_copiesThePlaybook() {
            // Arrange: the finished drill is a response exercise of a playbook.
            UUID playbookId = UUID.randomUUID();
            previousTicket.setDrill(TicketDrill.builder().type(TicketDrillType.RESPONSE_EXERCISE).intervalMonths(12)
                    .playbookId(playbookId).build());
            when(appAccessQueryService.findUserIdsWithAppAccess(eq(organizationId), eq(App.KAZAN), anyCollection()))
                    .thenReturn(Set.of(agent.getId(), reviewer.getId()));

            // Act
            Ticket nextTicket = ticketDrillService.openNextDrillTicket(organizationId, previousTicket.getId(),
                    dueDate);

            // Assert: the next exercise rehearses the same response.
            TicketDrill nextDrill = nextTicket.getDrill();
            assertThat(nextDrill.getType()).isEqualTo(TicketDrillType.RESPONSE_EXERCISE);
            assertThat(nextDrill.getPlaybookId()).isEqualTo(playbookId);
            assertThat(nextDrill.getRunbookId()).isNull();
        }

        @Test
        @DisplayName("The description is copied verbatim, so the server adds no runbook text")
        void recurringDrill_copiesTheDescriptionVerbatim() {
            // Arrange
            when(appAccessQueryService.findUserIdsWithAppAccess(eq(organizationId), eq(App.KAZAN), anyCollection()))
                    .thenReturn(Set.of(agent.getId(), reviewer.getId()));

            // Act
            Ticket nextTicket = ticketDrillService.openNextDrillTicket(organizationId, previousTicket.getId(),
                    dueDate);

            // Assert: the description is exactly the person's text on the finished ticket.
            assertThat(nextTicket.getDescription()).isEqualTo("Restore the latest backup to a scratch database.");
        }

        @Test
        @DisplayName("The agent assignee, the reviewer and the control move on, and no assignment is "
                + "announced, so no agent run starts")
        void recurringDrill_keepsPeopleAndLinksWithoutStartingARun() {
            // Arrange
            when(appAccessQueryService.findUserIdsWithAppAccess(eq(organizationId), eq(App.KAZAN), anyCollection()))
                    .thenReturn(Set.of(agent.getId(), reviewer.getId()));

            // Act
            Ticket nextTicket = ticketDrillService.openNextDrillTicket(organizationId, previousTicket.getId(),
                    dueDate);

            // Assert: the people and links are on the new ticket, which points at itself, not the old one.
            assertThat(nextTicket.getAssignees()).hasSize(1);
            assertThat(nextTicket.getAssignees().getFirst().getUser()).isSameAs(agent);
            assertThat(nextTicket.getAssignees().getFirst().getTicket()).isSameAs(nextTicket);
            assertThat(nextTicket.getReviewers()).hasSize(1);
            assertThat(nextTicket.getReviewers().getFirst().getUser()).isSameAs(reviewer);
            assertThat(nextTicket.getControlId()).isEqualTo(controlId);
            // The drill service holds no event publisher, so no assignment is announced and the agent waits for a
            // person to press Start.
        }

        @Test
        @DisplayName("Assignees and reviewers who may no longer open Kazan are left out instead of failing the DONE")
        void peopleWithoutKazanAccess_areLeftOut() {
            // Arrange: the agent lost Kazan access; the reviewer kept it.
            when(appAccessQueryService.findUserIdsWithAppAccess(eq(organizationId), eq(App.KAZAN), anyCollection()))
                    .thenReturn(Set.of(reviewer.getId()));

            // Act
            Ticket nextTicket = ticketDrillService.openNextDrillTicket(organizationId, previousTicket.getId(),
                    dueDate);

            // Assert: only the reviewer moves on, and both users were checked in one lookup.
            assertThat(nextTicket.getAssignees()).isEmpty();
            assertThat(usersOf(nextTicket)).containsExactly(reviewer.getId());
            verify(appAccessQueryService).findUserIdsWithAppAccess(organizationId, App.KAZAN,
                    List.of(agent.getId(), reviewer.getId()));
        }

        @Test
        @DisplayName("A board that is not one of the organization's refuses the successor before any key is taken")
        void boardOfAnotherOrganization_isRefused() {
            // Arrange: the board check refuses the organization.
            when(boardValidator.ensureBoardInOrganization(organizationId, board.getId())).thenThrow(
                    new NotFoundException(ExceptionDomainKazanError.NOT_BOARD_FOUND,
                            Map.of("boardId", board.getId())));

            // Act and Assert: the refusal reaches the caller, and nothing is written.
            assertThatThrownBy(() -> ticketDrillService.openNextDrillTicket(organizationId, previousTicket.getId(),
                    dueDate)).isInstanceOf(NotFoundException.class);
            verify(boardRepository, never()).incrementAndGetTicketCounter(any());
            verify(ticketRepository, never()).save(any());
        }
    }
}
