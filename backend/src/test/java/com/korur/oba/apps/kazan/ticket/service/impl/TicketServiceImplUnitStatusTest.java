package com.korur.oba.apps.kazan.ticket.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party
import jakarta.persistence.EntityManager;

// 3. Java SDK
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

// 4. Internal
import com.korur.oba.apps.kazan.backlog.entity.Backlog;
import com.korur.oba.apps.kazan.backlog.validator.BacklogValidator;
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.board.entity.BoardSprint;
import com.korur.oba.apps.kazan.board.enums.BoardMemberRole;
import com.korur.oba.apps.kazan.board.repository.BoardRepository;
import com.korur.oba.apps.kazan.board.service.BoardAccessService;
import com.korur.oba.apps.kazan.board.service.BoardMemberQueryService;
import com.korur.oba.apps.kazan.comment.repository.CommentRepository;
import com.korur.oba.apps.kazan.board.validator.BoardValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.label.entity.Label;
import com.korur.oba.apps.kazan.label.validator.LabelValidator;
import com.korur.oba.apps.kazan.milestone.entity.Milestone;
import com.korur.oba.apps.kazan.milestone.validator.MilestoneValidator;
import com.korur.oba.apps.kazan.project.entity.Project;
import com.korur.oba.apps.kazan.project.validator.ProjectValidator;
import com.korur.oba.apps.kazan.sprint.entity.Sprint;
import com.korur.oba.apps.kazan.sprint.service.SprintService;
import com.korur.oba.apps.kazan.sprint.validator.SprintValidator;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketBulkMoveRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketCreateRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketMoveRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketOrderUpdateRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketStatusUpdateRequest;
import com.korur.oba.apps.kazan.ticket.event.TicketMovedToDoneEvent;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketUpdateRequest;
import com.korur.oba.apps.kazan.ticket.support.TicketUpdateRequestBuilder;
import com.korur.oba.connect.azure.service.BlobUrlRewriter;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.event.IncidentOpenedEvent;
import com.korur.oba.apps.kazan.ticket.entity.TicketAssignee;
import com.korur.oba.apps.kazan.ticket.entity.TicketReviewer;
import com.korur.oba.apps.kazan.ticket.enums.MissionRank;
import com.korur.oba.apps.kazan.ticket.enums.TicketPriority;
import com.korur.oba.apps.kazan.ticket.enums.TicketRelocationAction;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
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
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.validator.AppAccessValidator;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;

@ExtendWith(MockitoExtension.class)
class TicketServiceImplUnitStatusTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private TicketRepository ticketRepository;

    @Mock
    private TicketAssigneeRepository ticketAssigneeRepository;

    @Mock
    private TicketReviewerRepository ticketReviewerRepository;

    @Mock
    private TicketLabelRepository ticketLabelRepository;

    @Mock
    private CommentRepository commentRepository;

    @Mock
    private BoardRepository boardRepository;

    @Mock
    private BoardAccessService boardAccessService;

    @Mock
    private SprintValidator sprintValidator;

    @Mock
    private BacklogValidator backlogValidator;

    @Mock
    private ProjectValidator projectValidator;

    @Mock
    private TicketValidator ticketValidator;

    @Mock
    private LabelValidator labelValidator;
    @Mock
    private BoardValidator boardValidator;

    @Mock
    private TicketMapper ticketMapper;

    @Mock
    private SprintService sprintService;

    @Mock
    private TicketHelper ticketHelper;

    @Mock
    private MilestoneValidator milestoneValidator;

    @Mock
    private BoardMemberQueryService boardMemberQueryService;

    @Mock
    private UserQueryService userQueryService;

    @Mock
    private LoggingService loggingService;

    @Mock
    private EntityManager entityManager;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    // Real instance: the backlog status rule is behaviour under test, not a collaborator to stub.
    @Spy
    private TicketStatusNormalizer ticketStatusNormalizer = new TicketStatusNormalizer(new LoggingService());

    @Spy
    private TicketTypeNormalizer ticketTypeNormalizer = new TicketTypeNormalizer(new LoggingService());

    @Mock
    private AgentValidator agentValidator;

    @Mock
    private TicketQueryService ticketQueryService;

    @Mock
    private TicketDrillValidator ticketDrillValidator;

    @Mock
    private TicketExpirationValidator ticketExpirationValidator;

    @Mock
    private TicketLinkValidator ticketLinkValidator;

    @Mock
    private AppAccessValidator appAccessValidator;

    @Mock
    private BlobUrlRewriter blobUrlRewriter;

    @InjectMocks
    private TicketServiceImpl ticketServiceImpl;

    private UUID boardId;
    private UUID ticketId;
    private Board board;
    private User user;

    @BeforeEach
    void setUp() {
        boardId = UUID.randomUUID();
        ticketId = UUID.randomUUID();
        user = User.builder().build();
        user.setId(UUID.randomUUID());
        board = Board.builder().name("Kazan Platform").prefix("KZN").build();
        board.setId(boardId);
        lenient().when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(),
                BoardMemberRole.MEMBER)).thenReturn(board);
        lenient().when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private Ticket aStoredTicket(TicketType type, TicketPriority priority, TicketStatus status) {
        Backlog backlog = Backlog.builder().board(board).build();
        backlog.setId(UUID.randomUUID());
        Ticket ticket = Ticket.builder().title("Payment webhooks return 502").key("KZN-311").type(type)
                .priority(priority).status(status).board(board).backlog(backlog).createdBy(user).build();
        ticket.setId(ticketId);
        when(ticketValidator.ensureTicketExists(boardId, ticketId)).thenReturn(ticket);
        return ticket;
    }

    private void moveTo(TicketStatus target) {
        ticketServiceImpl.updateTicketStatus(user, organizationId, boardId, ticketId,
                new TicketStatusUpdateRequest(target));
    }

    @Nested
    @DisplayName("updateTicketStatus")
    class UpdateTicketStatus {

        @Test
        @DisplayName("A status change locks the ticket row before it looks the ticket up")
        void statusChange_locksTheRowBeforeTheExistenceCheck() {
            // Arrange
            aStoredTicket(TicketType.FEATURE, TicketPriority.P3, TicketStatus.TODO);

            // Act
            moveTo(TicketStatus.IN_PROGRESS);

            // Assert
            InOrder order = inOrder(ticketRepository, ticketValidator);
            order.verify(ticketRepository).lockByIdAndOrganizationId(ticketId, organizationId);
            order.verify(ticketValidator).ensureTicketExists(boardId, ticketId);
        }

        @Test
        @DisplayName("A ticket that is not on the board is refused after the lock and nothing is saved")
        void ticketNotOnTheBoard_throwsNotFoundAndSavesNothing() {
            // Arrange
            when(ticketValidator.ensureTicketExists(boardId, ticketId))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_TICKET_FOUND));

            // Act and Assert
            assertThatThrownBy(() -> moveTo(TicketStatus.IN_PROGRESS)).isInstanceOf(NotFoundException.class);
            verify(ticketRepository).lockByIdAndOrganizationId(ticketId, organizationId);
            verify(ticketRepository, never()).save(any(Ticket.class));
            verify(applicationEventPublisher, never()).publishEvent(any(Object.class));
        }

        @Test
        @DisplayName("A caller without board membership is refused before any lock")
        void callerWithoutBoardAccess_throwsForbiddenBeforeTheLock() {
            // Arrange
            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER))
                    .thenThrow(new ForbiddenException());

            // Act and Assert
            assertThatThrownBy(() -> moveTo(TicketStatus.IN_PROGRESS)).isInstanceOf(ForbiddenException.class);
            verify(ticketRepository, never()).lockByIdAndOrganizationId(any(), any());
        }

        @Test
        @DisplayName("A change is saved and flushed so the answer carries the raised version")
        void statusChange_setsTheStatusAndFlushes() {
            // Arrange
            Ticket ticket = aStoredTicket(TicketType.FEATURE, TicketPriority.P3, TicketStatus.TODO);

            // Act
            moveTo(TicketStatus.IN_PROGRESS);

            // Assert
            assertThat(ticket.getStatus()).isEqualTo(TicketStatus.IN_PROGRESS);
            InOrder order = inOrder(ticketRepository);
            order.verify(ticketRepository).save(ticket);
            order.verify(ticketRepository).flush();
            verify(ticketValidator).ensureBacklogTicketStatusAllowed(ticket);
        }

        @Test
        @DisplayName("The same status sent back changes nothing and runs no status rule")
        void unchangedStatus_runsNoRuleAndPublishesNothing() {
            // Arrange
            aStoredTicket(TicketType.INCIDENT, TicketPriority.P1, TicketStatus.IN_PROGRESS);

            // Act
            moveTo(TicketStatus.IN_PROGRESS);

            // Assert
            verify(ticketValidator, never()).ensureBacklogTicketStatusAllowed(any(Ticket.class));
            verify(ticketValidator, never()).ensureIncidentCanBeClosed(any(Ticket.class), any(TicketStatus.class));
            verify(agentValidator, never()).ensureCallerIsNotAgent(any(User.class), any());
            verify(applicationEventPublisher, never()).publishEvent(any(Object.class));
        }

        @Test
        @DisplayName("A move to DONE is a person's decision and publishes the done event")
        void moveToDone_checksTheCallerIsNoAgentAndPublishesTheDoneEvent() {
            // Arrange
            aStoredTicket(TicketType.FEATURE, TicketPriority.P3, TicketStatus.IN_REVIEW);

            // Act
            moveTo(TicketStatus.DONE);

            // Assert
            verify(agentValidator).ensureCallerIsNotAgent(eq(user), any());
            ArgumentCaptor<TicketMovedToDoneEvent> captor = ArgumentCaptor.forClass(TicketMovedToDoneEvent.class);
            verify(applicationEventPublisher).publishEvent(captor.capture());
            assertThat(captor.getValue().organizationId()).isEqualTo(organizationId);
            assertThat(captor.getValue().ticketId()).isEqualTo(ticketId);
            assertThat(captor.getValue().actorId()).isEqualTo(user.getId());
        }

        @Test
        @DisplayName("An agent caller is refused a move to DONE and nothing is saved")
        void agentMovesToDone_isRefusedAndSavesNothing() {
            // Arrange
            aStoredTicket(TicketType.FEATURE, TicketPriority.P3, TicketStatus.IN_REVIEW);
            doThrow(new ForbiddenException())
                    .when(agentValidator).ensureCallerIsNotAgent(eq(user), any());

            // Act and Assert
            assertThatThrownBy(() -> moveTo(TicketStatus.DONE)).isInstanceOf(ForbiddenException.class);
            verify(ticketRepository, never()).save(any(Ticket.class));
            verify(applicationEventPublisher, never()).publishEvent(any(Object.class));
        }

        @Test
        @DisplayName("A move that is not to DONE publishes no done event")
        void moveToAnotherStatus_publishesNoDoneEvent() {
            // Arrange
            aStoredTicket(TicketType.FEATURE, TicketPriority.P3, TicketStatus.TODO);

            // Act
            moveTo(TicketStatus.IN_REVIEW);

            // Assert
            verify(applicationEventPublisher, never()).publishEvent(any(TicketMovedToDoneEvent.class));
        }

        @Test
        @DisplayName("A ticket that was DONE already announces no second done event")
        void moveFromDoneToDone_publishesNoDoneEvent() {
            // Arrange
            aStoredTicket(TicketType.FEATURE, TicketPriority.P3, TicketStatus.DONE);

            // Act
            moveTo(TicketStatus.DONE);

            // Assert
            verify(applicationEventPublisher, never()).publishEvent(any(TicketMovedToDoneEvent.class));
        }

        @Test
        @DisplayName("A top-level backlog ticket refused a status keeps the refusal and is not saved")
        void backlogRuleRefuses_throwsAndSavesNothing() {
            // Arrange
            Ticket ticket = aStoredTicket(TicketType.FEATURE, TicketPriority.P3, TicketStatus.TODO);
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_TICKET_BACKLOG_STATUS))
                    .when(ticketValidator).ensureBacklogTicketStatusAllowed(ticket);

            // Act and Assert
            assertThatThrownBy(() -> moveTo(TicketStatus.IN_PROGRESS)).isInstanceOf(ValidationException.class);
            verify(ticketRepository, never()).save(any(Ticket.class));
        }

        @Test
        @DisplayName("An incident closes only with its review, so the incident rule gets the previous status")
        void incidentMovedToDone_checksItCanBeClosed() {
            // Arrange
            Ticket ticket = aStoredTicket(TicketType.INCIDENT, TicketPriority.P3, TicketStatus.IN_REVIEW);

            // Act
            moveTo(TicketStatus.DONE);

            // Assert
            verify(ticketValidator).ensureIncidentCanBeClosed(ticket, TicketStatus.IN_REVIEW);
        }

        @Test
        @DisplayName("An incident that cannot be closed is refused and is not saved")
        void incidentWithoutReview_throwsAndSavesNothing() {
            // Arrange
            Ticket ticket = aStoredTicket(TicketType.INCIDENT, TicketPriority.P3, TicketStatus.IN_REVIEW);
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_INCIDENT_CLOSE_REQUIRES_RCA))
                    .when(ticketValidator).ensureIncidentCanBeClosed(ticket, TicketStatus.IN_REVIEW);

            // Act and Assert
            assertThatThrownBy(() -> moveTo(TicketStatus.DONE)).isInstanceOf(ValidationException.class);
            verify(ticketRepository, never()).save(any(Ticket.class));
        }

        @Test
        @DisplayName("A drill that cannot be closed for lack of its outcome is refused and is not saved")
        void drillWithoutOutcome_throwsAndSavesNothing() {
            // Arrange
            Ticket ticket = aStoredTicket(TicketType.DRILL, TicketPriority.MEDIUM, TicketStatus.IN_REVIEW);
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_DRILL_CLOSE_REQUIRES_OUTCOME))
                    .when(ticketDrillValidator).ensureDrillCanBeClosed(ticket, TicketStatus.IN_REVIEW);

            // Act and Assert
            assertThatThrownBy(() -> moveTo(TicketStatus.DONE)).isInstanceOf(ValidationException.class);
            verify(ticketRepository, never()).save(any(Ticket.class));
        }

        @Test
        @DisplayName("Reopening an urgent incident alerts the board members again")
        void urgentIncidentReopened_publishesTheIncident() {
            // Arrange
            aStoredTicket(TicketType.INCIDENT, TicketPriority.P1, TicketStatus.DONE);

            // Act
            moveTo(TicketStatus.IN_PROGRESS);

            // Assert
            ArgumentCaptor<IncidentOpenedEvent> captor = ArgumentCaptor.forClass(IncidentOpenedEvent.class);
            verify(applicationEventPublisher).publishEvent(captor.capture());
            assertThat(captor.getValue().priority()).isEqualTo(TicketPriority.P1);
            assertThat(captor.getValue().actorId()).isEqualTo(user.getId());
        }

        @Test
        @DisplayName("An urgent incident that was open already is not announced again")
        void urgentIncidentAlreadyOpen_publishesNoIncident() {
            // Arrange
            aStoredTicket(TicketType.INCIDENT, TicketPriority.P1, TicketStatus.TODO);

            // Act
            moveTo(TicketStatus.IN_PROGRESS);

            // Assert
            verify(applicationEventPublisher, never()).publishEvent(any(IncidentOpenedEvent.class));
        }

        @Test
        @DisplayName("A non-urgent incident moved to open publishes no incident")
        void nonUrgentIncidentReopened_publishesNoIncident() {
            // Arrange
            aStoredTicket(TicketType.INCIDENT, TicketPriority.P3, TicketStatus.DONE);

            // Act
            moveTo(TicketStatus.IN_PROGRESS);

            // Assert
            verify(applicationEventPublisher, never()).publishEvent(any(IncidentOpenedEvent.class));
        }
    }
}
