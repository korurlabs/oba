package com.korur.oba.apps.kazan.ticket.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import jakarta.persistence.EntityManager;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backlog.validator.BacklogValidator;
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.board.repository.BoardRepository;
import com.korur.oba.apps.kazan.board.service.BoardAccessService;
import com.korur.oba.apps.kazan.board.service.BoardMemberQueryService;
import com.korur.oba.apps.kazan.board.service.BoardQueryService;
import com.korur.oba.apps.kazan.board.validator.BoardValidator;
import com.korur.oba.apps.kazan.comment.repository.CommentRepository;
import com.korur.oba.apps.kazan.label.validator.LabelValidator;
import com.korur.oba.apps.kazan.milestone.validator.MilestoneValidator;
import com.korur.oba.apps.kazan.project.validator.ProjectValidator;
import com.korur.oba.apps.kazan.sprint.entity.Sprint;
import com.korur.oba.apps.kazan.sprint.service.SprintQueryService;
import com.korur.oba.apps.kazan.sprint.service.SprintService;
import com.korur.oba.apps.kazan.sprint.validator.SprintValidator;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketIncident;
import com.korur.oba.apps.kazan.ticket.enums.SubTicketMoveMode;
import com.korur.oba.apps.kazan.ticket.enums.TicketRelocationAction;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.event.TicketMovedToDoneEvent;
import com.korur.oba.apps.kazan.ticket.helper.TicketCreationHelper;
import com.korur.oba.apps.kazan.ticket.helper.TicketHelper;
import com.korur.oba.apps.kazan.ticket.helper.TicketStatusNormalizer;
import com.korur.oba.apps.kazan.ticket.helper.TicketTypeNormalizer;
import com.korur.oba.apps.kazan.ticket.mapper.TicketMapper;
import com.korur.oba.apps.kazan.ticket.repository.TicketAssigneeRepository;
import com.korur.oba.apps.kazan.ticket.repository.TicketLabelRepository;
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;
import com.korur.oba.apps.kazan.ticket.repository.TicketReviewerRepository;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.apps.kazan.ticket.validator.TicketDrillValidator;
import com.korur.oba.apps.kazan.ticket.validator.TicketExpirationValidator;
import com.korur.oba.apps.kazan.ticket.validator.TicketLinkValidator;
import com.korur.oba.apps.kazan.ticket.validator.TicketValidator;
import com.korur.oba.connect.azure.service.BlobUrlRewriter;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.validator.AppAccessValidator;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.mention.service.MentionService;

/**
 * Pins the close of an incident oba found solved: the review says why unless a person wrote it, a backlog ticket
 * closes in its board's ACTIVE sprint or stays open, a backlog sub-ticket closes where it is, and a ticket that is
 * gone, of another organization, already DONE or without an incident is left alone.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Closing an incident oba found solved")
class TicketServiceImplUnitResolvedIncidentTest {

    private static final String RCA = "Ulak found the Mac passing this device rule again at 2026-12-24T09:30:00Z.";
    private static final String LESSONS_LEARNED = "None recorded: Ulak closed the finding itself.";

    @Mock
    private TicketRepository ticketRepository;
    @Mock
    private SprintQueryService sprintQueryService;
    @Mock
    private TicketHelper ticketHelper;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;
    @Mock
    private TicketValidator ticketValidator;

    private TicketServiceImpl ticketService;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private Board board;

    @BeforeEach
    void setUp() {
        LoggingService loggingService = new LoggingService();
        ticketService = new TicketServiceImpl(ticketRepository, mock(TicketAssigneeRepository.class),
                mock(TicketReviewerRepository.class), mock(TicketLabelRepository.class), mock(CommentRepository.class),
                mock(BoardRepository.class), mock(BoardAccessService.class), mock(BoardMemberQueryService.class),
                mock(BoardQueryService.class), mock(BoardValidator.class), mock(AppAccessValidator.class),
                mock(AgentValidator.class), mock(SprintService.class), sprintQueryService, mock(SprintValidator.class),
                mock(BacklogValidator.class), mock(ProjectValidator.class), ticketValidator,
                mock(LabelValidator.class), mock(MilestoneValidator.class), mock(TicketLinkValidator.class),
                mock(TicketMapper.class), mock(TicketQueryService.class), mock(TicketDrillValidator.class),
                mock(TicketExpirationValidator.class), ticketHelper, mock(TicketCreationHelper.class),
                new TicketStatusNormalizer(loggingService), new TicketTypeNormalizer(loggingService),
                mock(UserQueryService.class), mock(BlobUrlRewriter.class, returnsFirstArg()), loggingService,
                mock(EntityManager.class), applicationEventPublisher, mock(MentionService.class));
        board = Board.builder().name("Board").prefix("B").build();
        board.setId(UUID.randomUUID());
        board.setOrganizationId(organizationId);
    }

    /**
     * An open incident on the board in the given sprint, or in the backlog when null, with a blank review; the lock
     * finds it in the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private Ticket anOpenIncident(Sprint sprint, TicketStatus status) {
        Ticket ticket = Ticket.builder()
                .key("B-1")
                .board(board)
                .sprint(sprint)
                .type(TicketType.INCIDENT)
                .status(status)
                .incident(TicketIncident.builder().incidentKey("ulak-device:C02TEST0001:FILEVAULT").build())
                .build();
        ticket.setId(ticketId);
        when(ticketRepository.lockByIdAndOrganizationId(ticketId, organizationId)).thenReturn(Optional.of(ticketId));
        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        return ticket;
    }

    @Nested
    @DisplayName("closeResolvedIncident")
    class CloseResolvedIncident {

        @Test
        @DisplayName("A sprint incident is closed with a review saying why, and announced as DONE without an actor")
        void sprintIncident_isClosedWithTheReview() {
            // Arrange: an open incident in a sprint, its review blank.
            Ticket ticket = anOpenIncident(Sprint.builder().id(UUID.randomUUID()).build(), TicketStatus.IN_PROGRESS);

            // Act
            boolean closed = ticketService.closeResolvedIncident(organizationId, ticketId, RCA, LESSONS_LEARNED);

            // Assert: DONE with the review, saved and announced.
            assertThat(closed).isTrue();
            assertThat(ticket.getStatus()).isEqualTo(TicketStatus.DONE);
            assertThat(ticket.getIncident().getRca()).isEqualTo(RCA);
            assertThat(ticket.getIncident().getLessonsLearned()).isEqualTo(LESSONS_LEARNED);
            verify(ticketRepository).save(ticket);
            verify(applicationEventPublisher).publishEvent(new TicketMovedToDoneEvent(organizationId, ticketId, null));
        }

        @Test
        @DisplayName("A review a person already wrote is kept")
        void writtenReview_isKept() {
            // Arrange: an open sprint incident whose RCA a person wrote.
            Ticket ticket = anOpenIncident(Sprint.builder().id(UUID.randomUUID()).build(), TicketStatus.TODO);
            ticket.getIncident().setRca("The user turned FileVault off.");

            // Act
            ticketService.closeResolvedIncident(organizationId, ticketId, RCA, LESSONS_LEARNED);

            // Assert: the person's RCA stays; the blank lessons learned are filled.
            assertThat(ticket.getIncident().getRca()).isEqualTo("The user turned FileVault off.");
            assertThat(ticket.getIncident().getLessonsLearned()).isEqualTo(LESSONS_LEARNED);
        }

        @Test
        @DisplayName("A backlog incident first joins the ACTIVE sprint of its board, then closes there")
        void backlogIncident_joinsTheActiveSprintAndCloses() {
            // Arrange: an open incident in the backlog of a board running one ACTIVE sprint.
            Ticket ticket = anOpenIncident(null, TicketStatus.TODO);
            Sprint activeSprint = Sprint.builder().id(UUID.randomUUID()).build();
            when(sprintQueryService.getActiveSprintsByBoardIds(List.of(board.getId())))
                    .thenReturn(List.of(activeSprint));
            when(ticketValidator.isBoardRunningAnActiveSprintToCloseIn(activeSprint, ticket)).thenReturn(true);

            // Act
            boolean closed = ticketService.closeResolvedIncident(organizationId, ticketId, RCA, LESSONS_LEARNED);

            // Assert: moved into the sprint without its sub-tickets, then DONE.
            assertThat(closed).isTrue();
            verify(ticketHelper).moveTickets(List.of(ticket), SubTicketMoveMode.NONE, null,
                    TicketRelocationAction.MOVE_TO_SPRINT, null, activeSprint, null, board.getId());
            assertThat(ticket.getStatus()).isEqualTo(TicketStatus.DONE);
        }

        @Test
        @DisplayName("A backlog incident of a board without an ACTIVE sprint stays open and unchanged")
        void backlogIncidentWithoutActiveSprint_staysOpen() {
            // Arrange: an open incident in the backlog of a board running no sprint.
            Ticket ticket = anOpenIncident(null, TicketStatus.TODO);
            when(sprintQueryService.getActiveSprintsByBoardIds(List.of(board.getId()))).thenReturn(List.of());
            when(ticketValidator.isBoardRunningAnActiveSprintToCloseIn(null, ticket)).thenReturn(false);

            // Act
            boolean closed = ticketService.closeResolvedIncident(organizationId, ticketId, RCA, LESSONS_LEARNED);

            // Assert: still TODO, no review written, nothing saved.
            assertThat(closed).isFalse();
            assertThat(ticket.getStatus()).isEqualTo(TicketStatus.TODO);
            assertThat(ticket.getIncident().getRca()).isNull();
            verify(ticketRepository, never()).save(any(Ticket.class));
        }

        @Test
        @DisplayName("A backlog sub-ticket closes where it is, without a sprint lookup or a move")
        void backlogSubTicket_closesInPlace() {
            // Arrange: an open incident in the backlog that is a sub-ticket of another ticket.
            Ticket ticket = anOpenIncident(null, TicketStatus.TODO);
            ticket.setParentTicket(Ticket.builder().key("B-0").board(board).build());

            // Act
            boolean closed = ticketService.closeResolvedIncident(organizationId, ticketId, RCA, LESSONS_LEARNED);

            // Assert: DONE in the backlog, with no sprint looked up and no move.
            assertThat(closed).isTrue();
            assertThat(ticket.getStatus()).isEqualTo(TicketStatus.DONE);
            assertThat(ticket.getSprint()).isNull();
            verify(sprintQueryService, never()).getActiveSprintsByBoardIds(any());
            verify(ticketHelper, never()).moveTickets(any(), any(), any(), any(), any(), any(), any(), any());
            verify(ticketRepository).save(ticket);
        }

        @Test
        @DisplayName("A ticket without an incident is left alone")
        void ticketWithoutIncident_isLeftAlone() {
            // Arrange: an open sprint ticket that carries no incident, so oba did not report it.
            Ticket ticket = anOpenIncident(Sprint.builder().id(UUID.randomUUID()).build(), TicketStatus.TODO);
            ticket.setIncident(null);

            // Act
            boolean closed = ticketService.closeResolvedIncident(organizationId, ticketId, RCA, LESSONS_LEARNED);

            // Assert: still TODO, nothing saved or announced.
            assertThat(closed).isFalse();
            assertThat(ticket.getStatus()).isEqualTo(TicketStatus.TODO);
            verify(ticketRepository, never()).save(any(Ticket.class));
            verify(applicationEventPublisher, never()).publishEvent(any());
        }

        @Test
        @DisplayName("An incident already DONE is left alone")
        void doneIncident_isLeftAlone() {
            // Arrange: an incident a person closed meanwhile.
            Ticket ticket = anOpenIncident(Sprint.builder().id(UUID.randomUUID()).build(), TicketStatus.DONE);

            // Act
            boolean closed = ticketService.closeResolvedIncident(organizationId, ticketId, RCA, LESSONS_LEARNED);

            // Assert: nothing written.
            assertThat(closed).isFalse();
            assertThat(ticket.getIncident().getRca()).isNull();
            verify(ticketRepository, never()).save(any(Ticket.class));
        }

        @Test
        @DisplayName("A ticket the lock does not find in the organization is never read")
        void ticketOutsideTheOrganization_isNeverRead() {
            // Arrange: the lock finds no ticket of this organization.
            when(ticketRepository.lockByIdAndOrganizationId(ticketId, organizationId)).thenReturn(Optional.empty());

            // Act
            boolean closed = ticketService.closeResolvedIncident(organizationId, ticketId, RCA, LESSONS_LEARNED);

            // Assert: not read, not closed.
            assertThat(closed).isFalse();
            verify(ticketRepository, never()).findById(ticketId);
        }
    }
}
