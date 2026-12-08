package com.korur.oba.apps.kazan.ticket.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party
import jakarta.persistence.EntityManager;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backlog.entity.Backlog;
import com.korur.oba.apps.kazan.backlog.validator.BacklogValidator;
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.board.enums.BoardMemberRole;
import com.korur.oba.apps.kazan.board.repository.BoardRepository;
import com.korur.oba.apps.kazan.board.service.BoardAccessService;
import com.korur.oba.apps.kazan.board.service.BoardMemberQueryService;
import com.korur.oba.apps.kazan.board.service.BoardQueryService;
import com.korur.oba.apps.kazan.board.validator.BoardValidator;
import com.korur.oba.apps.kazan.comment.repository.CommentRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.label.validator.LabelValidator;
import com.korur.oba.apps.kazan.milestone.validator.MilestoneValidator;
import com.korur.oba.apps.kazan.project.validator.ProjectValidator;
import com.korur.oba.apps.kazan.sprint.service.SprintQueryService;
import com.korur.oba.apps.kazan.sprint.service.SprintService;
import com.korur.oba.apps.kazan.sprint.validator.SprintValidator;
import com.korur.oba.apps.kazan.ticket.dto.command.DrillTicketCommand;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketCreateRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketUpdateRequest;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.enums.MissionRank;
import com.korur.oba.apps.kazan.ticket.enums.TicketPriority;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.event.TicketAssigneesAddedEvent;
import com.korur.oba.apps.kazan.ticket.helper.TicketHelper;
import com.korur.oba.apps.kazan.ticket.helper.TicketStatusNormalizer;
import com.korur.oba.apps.kazan.ticket.helper.TicketTypeNormalizer;
import com.korur.oba.apps.kazan.ticket.mapper.TicketMapper;
import com.korur.oba.apps.kazan.ticket.repository.TicketAssigneeRepository;
import com.korur.oba.apps.kazan.ticket.repository.TicketLabelRepository;
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;
import com.korur.oba.apps.kazan.ticket.repository.TicketReviewerRepository;
import com.korur.oba.apps.kazan.ticket.validator.TicketValidator;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.validator.AppAccessValidator;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Runs the opening of a drill ticket and the DRILL refusals of the ticket API through the real
 * {@link TicketValidator}, {@link TicketStatusNormalizer} and {@link TicketTypeNormalizer}, so the open-ticket
 * check, the type rule and the backlog status rule are checked as the service applies them.
 */
@ExtendWith(MockitoExtension.class)
class TicketServiceImplUnitDrillTest {

    @Mock
    private TicketRepository ticketRepository;
    @Mock
    private BoardRepository boardRepository;
    @Mock
    private BoardAccessService boardAccessService;
    @Mock
    private BoardQueryService boardQueryService;
    @Mock
    private BoardValidator boardValidator;
    @Mock
    private AppAccessValidator appAccessValidator;
    @Mock
    private AgentValidator agentValidator;
    @Mock
    private BacklogValidator backlogValidator;
    @Mock
    private TicketMapper ticketMapper;
    @Mock
    private UserQueryService userQueryService;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    private TicketServiceImpl ticketService;

    private final UUID organizationId = UUID.randomUUID();
    private UUID boardId;
    private Board board;
    private Backlog backlog;
    private User admin;
    private User agent;
    private User reviewer;
    private DrillTicketCommand command;

    @BeforeEach
    void setUp() {
        LoggingService loggingService = new LoggingService();
        ticketService = new TicketServiceImpl(
                ticketRepository,
                mock(TicketAssigneeRepository.class),
                mock(TicketReviewerRepository.class),
                mock(TicketLabelRepository.class),
                mock(CommentRepository.class),
                boardRepository,
                boardAccessService,
                mock(BoardMemberQueryService.class),
                boardQueryService,
                boardValidator,
                appAccessValidator,
                agentValidator,
                mock(SprintService.class),
                mock(SprintQueryService.class),
                mock(SprintValidator.class),
                backlogValidator,
                mock(ProjectValidator.class),
                new TicketValidator(ticketRepository, loggingService),
                mock(LabelValidator.class),
                mock(MilestoneValidator.class),
                ticketMapper,
                mock(TicketHelper.class),
                new TicketStatusNormalizer(loggingService),
                new TicketTypeNormalizer(loggingService),
                userQueryService,
                loggingService,
                mock(EntityManager.class),
                applicationEventPublisher);

        boardId = UUID.randomUUID();
        board = Board.builder().name("Ops").prefix("OPS").build();
        board.setId(boardId);
        board.setOrganizationId(organizationId);
        backlog = Backlog.builder().board(board).build();
        backlog.setId(UUID.randomUUID());
        admin = user(UserKind.HUMAN);
        agent = user(UserKind.AGENT);
        reviewer = user(UserKind.HUMAN);
        command = new DrillTicketCommand(UUID.randomUUID(), "Drill KDRL-03: restore the database",
                "## Scenario", agent.getId(), reviewer.getId());

        lenient().when(boardAccessService.verifyBoardAccess(any(UUID.class), any(UUID.class), any(UUID.class),
                any(BoardMemberRole.class))).thenReturn(board);
        lenient().when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> {
            Ticket saved = invocation.getArgument(0);
            saved.setId(UUID.randomUUID());
            return saved;
        });
    }

    @Nested
    @DisplayName("Opening the ticket of a drill's run")
    class OpenDrillTicket {

        @Test
        @DisplayName("The drill ticket is stored in the backlog as a TODO DRILL ticket with the drill, the agent and the reviewer on it")
        void freeDrill_storesDrillTicketInBacklog() {
            // Arrange
            givenBoardReadyAndNoOpenTicket();

            // Act
            Ticket ticket = ticketService.openDrillTicket(admin, organizationId, boardId, command);

            // Assert
            assertThat(ticket.getType()).isEqualTo(TicketType.DRILL);
            assertThat(ticket.getStatus()).isEqualTo(TicketStatus.TODO);
            assertThat(ticket.getPriority()).isEqualTo(TicketPriority.MEDIUM);
            assertThat(ticket.getMissionRank()).isEqualTo(MissionRank.M);
            assertThat(ticket.getKey()).isEqualTo("OPS-8");
            assertThat(ticket.getTitle()).isEqualTo(command.title());
            assertThat(ticket.getDescription()).isEqualTo(command.description());
            assertThat(ticket.getBoard()).isSameAs(board);
            assertThat(ticket.getBacklog()).isSameAs(backlog);
            assertThat(ticket.getSprint()).isNull();
            assertThat(ticket.getDrillId()).isEqualTo(command.drillId());
            assertThat(ticket.getCreatedBy()).isSameAs(admin);
            assertThat(ticket.getAssignees()).hasSize(1);
            assertThat(ticket.getAssignees().get(0).getUser()).isSameAs(agent);
            assertThat(ticket.getReviewers()).hasSize(1);
            assertThat(ticket.getReviewers().get(0).getUser()).isSameAs(reviewer);
            verify(ticketRepository).save(ticket);
        }

        @Test
        @DisplayName("The agent is announced as an added assignee by the admin, so its run starts after the commit")
        void freeDrill_publishesTheAgentAsAddedAssignee() {
            // Arrange
            givenBoardReadyAndNoOpenTicket();

            // Act
            Ticket ticket = ticketService.openDrillTicket(admin, organizationId, boardId, command);

            // Assert
            ArgumentCaptor<TicketAssigneesAddedEvent> captor =
                    ArgumentCaptor.forClass(TicketAssigneesAddedEvent.class);
            verify(applicationEventPublisher).publishEvent(captor.capture());
            assertThat(captor.getValue()).isEqualTo(new TicketAssigneesAddedEvent(organizationId, ticket.getId(),
                    "OPS-8", List.of(agent.getId()), List.of(agent.getId()), admin.getId(), UserKind.HUMAN));
        }

        @Test
        @DisplayName("The board is locked before the open-ticket check, so two Starts cannot both open a ticket")
        void freeDrill_locksBoardBeforeOpenTicketCheck() {
            // Arrange
            givenBoardReadyAndNoOpenTicket();

            // Act
            ticketService.openDrillTicket(admin, organizationId, boardId, command);

            // Assert
            InOrder order = inOrder(boardQueryService, ticketRepository, boardRepository);
            order.verify(boardQueryService).lockForUpdate(boardId);
            order.verify(ticketRepository).findFirstByDrillIdAndStatusNot(command.drillId(), TicketStatus.DONE);
            order.verify(boardRepository).incrementAndGetTicketCounter(boardId);
            order.verify(ticketRepository).save(any(Ticket.class));
        }

        @Test
        @DisplayName("The agent and the reviewer must pass the rules of any ticket's assignee and reviewer")
        void freeDrill_checksAssigneeAndReviewerAsOnAnyTicket() {
            // Arrange
            givenBoardReadyAndNoOpenTicket();

            // Act
            ticketService.openDrillTicket(admin, organizationId, boardId, command);

            // Assert
            verify(boardValidator).ensureUserIsOrganizationMember(organizationId, agent.getId());
            verify(boardValidator).ensureUserIsOrganizationMember(organizationId, reviewer.getId());
            verify(agentValidator).ensureCallerNamesNoAgent(admin, List.of(agent.getId()),
                    AgentConstant.ACTION_TICKET_AGENT_ASSIGNEE);
            verify(agentValidator).ensureNoAgentAmong(List.of(reviewer.getId()), AgentConstant.ACTION_TICKET_REVIEWER);
            verify(appAccessValidator).ensureUsersHaveAppAccess(organizationId, App.KAZAN,
                    List.of(agent.getId(), reviewer.getId()));
        }

        @Test
        @DisplayName("A drill with an open ticket gets no second one: nothing is numbered, stored or announced")
        void drillHasOpenTicket_throwsConflictAndWritesNothing() {
            // Arrange
            when(backlogValidator.ensureBacklogExistsByBoardId(boardId)).thenReturn(backlog);
            when(boardQueryService.lockForUpdate(boardId)).thenReturn(board);
            Ticket openTicket = Ticket.builder().key("OPS-5").type(TicketType.DRILL)
                    .status(TicketStatus.IN_PROGRESS).build();
            when(ticketRepository.findFirstByDrillIdAndStatusNot(command.drillId(), TicketStatus.DONE))
                    .thenReturn(Optional.of(openTicket));

            // Act and Assert
            assertThatThrownBy(() -> ticketService.openDrillTicket(admin, organizationId, boardId, command))
                    .isInstanceOfSatisfying(ConflictException.class, ex -> assertThat(ex.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.STA_DRILL_HAS_OPEN_TICKET.getCode()));
            verify(boardRepository, never()).incrementAndGetTicketCounter(any(UUID.class));
            verify(ticketRepository, never()).save(any(Ticket.class));
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A board of another organization is a missing one, refused before any lock")
        void boardOfAnotherOrganization_throwsNotFoundBeforeLocking() {
            // Arrange
            when(boardValidator.ensureBoardInOrganization(organizationId, boardId))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_BOARD_FOUND));

            // Act and Assert
            assertThatThrownBy(() -> ticketService.openDrillTicket(admin, organizationId, boardId, command))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(boardQueryService);
            verify(ticketRepository, never()).save(any(Ticket.class));
        }
    }

    @Nested
    @DisplayName("Refusing the DRILL type on the ticket API")
    class DrillTypeRefusal {

        @Test
        @DisplayName("Creating a ticket of type DRILL is refused before a key is taken")
        void createTicketWithDrill_throwsValidationAndSavesNothing() {
            // Arrange
            TicketCreateRequest request = new TicketCreateRequest(
                    "T", null, TicketType.DRILL, TicketPriority.MEDIUM, TicketStatus.TODO,
                    null, null, null, null, null,
                    null, backlog.getId(), null, null, null,
                    null, null, null);

            // Act and Assert
            assertThatThrownBy(() -> ticketService.createTicket(admin, organizationId, boardId, request))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_DRILL_TYPE_NOT_SETTABLE.getCode()));
            verify(boardRepository, never()).incrementAndGetTicketCounter(any(UUID.class));
            verify(ticketRepository, never()).save(any(Ticket.class));
        }

        @Test
        @DisplayName("Turning a ticket into a DRILL ticket is refused before the request is applied")
        void updateTicketToDrill_throwsValidationAndAppliesNothing() {
            // Arrange
            Ticket ticket = storedTicket(TicketType.FEATURE);

            // Act and Assert
            assertThatThrownBy(() -> ticketService.updateTicket(admin, organizationId, boardId, ticket.getId(),
                    typeRequest(TicketType.DRILL)))
                    .isInstanceOf(ValidationException.class);
            verify(ticketMapper, never()).updateEntity(any(Ticket.class), any(TicketUpdateRequest.class));
            assertThat(ticket.getType()).isEqualTo(TicketType.FEATURE);
        }

        @Test
        @DisplayName("Giving a DRILL ticket another type is refused before the request is applied")
        void updateDrillTicketToBug_throwsValidationAndAppliesNothing() {
            // Arrange
            Ticket ticket = storedTicket(TicketType.DRILL);

            // Act and Assert
            assertThatThrownBy(() -> ticketService.updateTicket(admin, organizationId, boardId, ticket.getId(),
                    typeRequest(TicketType.BUG)))
                    .isInstanceOf(ValidationException.class);
            verify(ticketMapper, never()).updateEntity(any(Ticket.class), any(TicketUpdateRequest.class));
            assertThat(ticket.getType()).isEqualTo(TicketType.DRILL);
        }

        @Test
        @DisplayName("A suggested ticket of type DRILL is refused, since only a drill's Start creates one")
        void createTicketDirectWithDrill_throwsValidationAndSavesNothing() {
            // Act and Assert
            assertThatThrownBy(() -> ticketService.createTicketDirect(admin, board, backlog, "T", null, "OPS-9",
                    TicketType.DRILL, TicketPriority.MEDIUM))
                    .isInstanceOf(ValidationException.class);
            verify(ticketRepository, never()).save(any(Ticket.class));
        }
    }

    private void givenBoardReadyAndNoOpenTicket() {
        when(boardValidator.ensureBoardInOrganization(organizationId, boardId)).thenReturn(board);
        when(backlogValidator.ensureBacklogExistsByBoardId(boardId)).thenReturn(backlog);
        when(boardQueryService.lockForUpdate(boardId)).thenReturn(board);
        when(ticketRepository.findFirstByDrillIdAndStatusNot(command.drillId(), TicketStatus.DONE))
                .thenReturn(Optional.empty());
        when(boardRepository.incrementAndGetTicketCounter(boardId)).thenReturn(8L);
        when(userQueryService.getUserEntityById(agent.getId())).thenReturn(agent);
        when(userQueryService.getUserEntityById(reviewer.getId())).thenReturn(reviewer);
    }

    private Ticket storedTicket(TicketType type) {
        Ticket ticket = Ticket.builder().title("T").key("OPS-4").type(type).priority(TicketPriority.MEDIUM)
                .status(TicketStatus.TODO).board(board).backlog(backlog).build();
        ticket.setId(UUID.randomUUID());
        when(ticketRepository.findByBoardIdAndId(boardId, ticket.getId())).thenReturn(Optional.of(ticket));
        return ticket;
    }

    private static TicketUpdateRequest typeRequest(TicketType type) {
        return new TicketUpdateRequest(
                null, null, type, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null);
    }

    private static User user(UserKind kind) {
        return User.builder().id(UUID.randomUUID()).kind(kind).build();
    }
}
