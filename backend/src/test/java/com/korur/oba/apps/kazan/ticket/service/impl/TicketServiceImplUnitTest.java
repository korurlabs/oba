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
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party
import jakarta.persistence.EntityManager;

// 3. Java SDK
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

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
import com.korur.oba.apps.kazan.playbook.service.PlaybookQueryService;
import com.korur.oba.apps.kazan.project.entity.Project;
import com.korur.oba.apps.kazan.project.validator.ProjectValidator;
import com.korur.oba.apps.kazan.runbook.service.RunbookQueryService;
import com.korur.oba.apps.kazan.sprint.entity.Sprint;
import com.korur.oba.apps.kazan.sprint.service.SprintService;
import com.korur.oba.apps.kazan.sprint.validator.SprintValidator;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketBulkMoveRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketCreateRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketDrillRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketExpirationRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketMoveRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketOrderUpdateRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketUpdateRequest;
import com.korur.oba.apps.kazan.ticket.support.TicketUpdateRequestBuilder;
import com.korur.oba.connect.azure.service.BlobUrlRewriter;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketAssignee;
import com.korur.oba.apps.kazan.ticket.entity.TicketReviewer;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketDrill;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketExpiration;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketIncident;
import com.korur.oba.apps.kazan.ticket.enums.TicketDrillOutcome;
import com.korur.oba.apps.kazan.ticket.enums.TicketDrillType;
import com.korur.oba.apps.kazan.ticket.enums.TicketExpirationType;
import com.korur.oba.apps.kazan.ticket.enums.TicketPriority;
import com.korur.oba.apps.kazan.ticket.enums.TicketRelocationAction;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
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
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.exception.ExceptionDomainAccessError;
import com.korur.oba.shrine.access.validator.AppAccessValidator;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.apps.kazan.ticket.event.TicketMovedToDoneEvent;
import com.korur.oba.shrine.mention.dto.internal.MentionSyncCommand;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.service.MentionService;

@ExtendWith(MockitoExtension.class)
class TicketServiceImplUnitTest {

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
    private AppAccessValidator appAccessValidator;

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

    // Real instance: the backlog status rule is behaviour under test, not a collaborator to stub.
    @Spy
    private TicketStatusNormalizer ticketStatusNormalizer = new TicketStatusNormalizer(new LoggingService());

    @Spy
    private TicketTypeNormalizer ticketTypeNormalizer = new TicketTypeNormalizer(new LoggingService());

    @Mock
    private AgentValidator agentValidator;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @Mock
    private TicketQueryService ticketQueryService;

    @Mock
    private TicketDrillValidator ticketDrillValidator;

    @Mock
    private TicketExpirationValidator ticketExpirationValidator;

    @Mock
    private TicketCreationHelper ticketCreationHelper;

    @Mock
    private TicketLinkValidator ticketLinkValidator;

    @Mock
    private BlobUrlRewriter blobUrlRewriter;

    @Mock
    private MentionService mentionService;

    @InjectMocks
    private TicketServiceImpl ticketServiceImpl;

    @BeforeEach
    void stubUnsignedDescription() {
        // The rewriter returns the text it is given, so a description is stored as sent.
        lenient().when(blobUrlRewriter.stripHtmlBlobUrlSignatures(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private User aUser() {
        User user = User.builder().build();
        user.setId(UUID.randomUUID());
        return user;
    }

    // A sprint ticket of a board the user contributes to, stored with the given description and saved as given.
    private Ticket aStoredSprintTicket(UUID boardId, User user, String description) {
        Board board = Board.builder().name("Board").prefix("B").build();
        board.setId(boardId);
        board.setOrganizationId(organizationId);
        Ticket ticket = Ticket.builder().title("T").key("B-1").type(TicketType.FEATURE).status(TicketStatus.IN_PROGRESS)
                .description(description).sprint(Sprint.builder().id(UUID.randomUUID()).build())
                .board(board).createdBy(user).build();
        ticket.setId(UUID.randomUUID());
        when(ticketValidator.ensureTicketExists(boardId, ticket.getId())).thenReturn(ticket);
        lenient().when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));
        return ticket;
    }

    // The sync a save of the ticket by the user asks for.
    private MentionSyncCommand aDescriptionSync(UUID ticketId, User user, String description) {
        return new MentionSyncCommand(organizationId, MentionEntityType.TICKET, ticketId, user.getId(), description,
                List.of(), Set.of());
    }

    @Nested
    @DisplayName("Creating a ticket")
    class CreateTicket {

        @Test
        @DisplayName("A new ticket syncs the mentions of its unsigned description, saved by its creator")
        void descriptionGiven_syncsTheUnsignedText() {
            // Arrange
            // A backlog ticket whose description comes back from the editor with a signed image URL.
            User user = aUser();
            UUID boardId = UUID.randomUUID();
            UUID backlogId = UUID.randomUUID();
            UUID ticketId = UUID.randomUUID();
            Board board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);
            board.setOrganizationId(organizationId);
            TicketCreateRequest request = new TicketCreateRequest(
                    "T", "signed", TicketType.FEATURE, TicketPriority.MEDIUM, TicketStatus.TODO,
                    null, null, null, null, null,
                    null, backlogId, null, null, null,
                    null, null, null,
                    null, null, null, null, null);
            Ticket mapped = Ticket.builder().title("T").type(TicketType.FEATURE).priority(TicketPriority.MEDIUM)
                    .status(TicketStatus.TODO).build();
            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER))
                    .thenReturn(board);
            when(ticketMapper.toEntity(request)).thenReturn(mapped);
            when(blobUrlRewriter.stripHtmlBlobUrlSignatures("signed")).thenReturn("unsigned");
            when(ticketRepository.save(mapped)).thenAnswer(invocation -> {
                mapped.setId(ticketId);
                return mapped;
            });

            // Act: the user creates the ticket.
            ticketServiceImpl.createTicket(user, organizationId, boardId, request);

            // Assert: the sync carries the stored text, not the signed one.
            verify(mentionService).syncMentions(aDescriptionSync(ticketId, user, "unsigned"));
        }
    }

    @Nested
    class RestoreTicket {

        @Test
        void ticketNotFound_throwsNotFoundException() {
            // Arrange
            UUID boardId = UUID.randomUUID();
            UUID ticketId = UUID.randomUUID();
            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            Board board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);

            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER)).thenReturn(board);
            when(ticketRepository.findByIdWithDeleted(ticketId)).thenReturn(Optional.empty());

            // Act & Assert
            assertThrows(NotFoundException.class, () ->
                    ticketServiceImpl.restoreTicket(user, organizationId, boardId, ticketId));
        }

        @Test
        void ticketNotDeleted_throwsValidationException() {
            // Arrange
            UUID boardId = UUID.randomUUID();
            UUID ticketId = UUID.randomUUID();
            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            Board board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);

            Ticket ticket = Ticket.builder().title("T").key("B-1").type(TicketType.FEATURE).board(board).createdBy(user).build();
            ticket.setId(ticketId);
            // ticket.isDeleted() = false by default

            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER)).thenReturn(board);
            when(ticketRepository.findByIdWithDeleted(ticketId)).thenReturn(Optional.of(ticket));
            doThrow(new ValidationException(
                    ExceptionDomainKazanError.VAL_TICKET_NOT_DELETED,
                    Map.of()))
                    .when(ticketValidator).ensureTicketIsDeleted(ticket);

            // Act & Assert
            assertThrows(ValidationException.class, () ->
                    ticketServiceImpl.restoreTicket(user, organizationId, boardId, ticketId));
        }

        @Test
        void ticketBoardMismatch_throwsValidationException() {
            // Arrange
            UUID boardId = UUID.randomUUID();
            UUID differentBoardId = UUID.randomUUID();
            UUID ticketId = UUID.randomUUID();
            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            Board board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);

            Board differentBoard = Board.builder().name("Other").prefix("O").build();
            differentBoard.setId(differentBoardId);

            Ticket ticket = Ticket.builder().title("T").key("O-1").type(TicketType.FEATURE).board(differentBoard).createdBy(user).build();
            ticket.setId(ticketId);
            ticket.setDeleted(true);

            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER)).thenReturn(board);
            when(ticketRepository.findByIdWithDeleted(ticketId)).thenReturn(Optional.of(ticket));

            // Act & Assert
            assertThrows(ValidationException.class, () ->
                    ticketServiceImpl.restoreTicket(user, organizationId, boardId, ticketId));
        }

        @Test
        void deletedTicket_restoresTicketAndChildren() {
            // Arrange
            UUID boardId = UUID.randomUUID();
            UUID ticketId = UUID.randomUUID();
            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            Board board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);

            Ticket ticket = Ticket.builder().title("T").key("B-1").type(TicketType.FEATURE).board(board).createdBy(user).build();
            ticket.setId(ticketId);
            ticket.setDeleted(true);

            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER)).thenReturn(board);
            when(ticketRepository.findByIdWithDeleted(ticketId)).thenReturn(Optional.of(ticket));
            doNothing().when(ticketRepository).restoreById(ticketId);
            when(commentRepository.restoreAllByTicketId(ticketId)).thenReturn(0);
            when(ticketAssigneeRepository.restoreAllByTicketId(ticketId)).thenReturn(0);
            when(ticketReviewerRepository.restoreAllByTicketId(ticketId)).thenReturn(0);
            when(ticketLabelRepository.restoreAllByTicketId(ticketId)).thenReturn(0);
            when(ticketRepository.findDeletedByParentTicketId(ticketId)).thenReturn(Collections.emptyList());

            // Act
            ticketServiceImpl.restoreTicket(user, organizationId, boardId, ticketId);

            // Assert
            verify(ticketRepository).restoreById(ticketId);
            verify(commentRepository).restoreAllByTicketId(ticketId);
            verify(ticketAssigneeRepository).restoreAllByTicketId(ticketId);
            verify(ticketReviewerRepository).restoreAllByTicketId(ticketId);
            verify(ticketLabelRepository).restoreAllByTicketId(ticketId);
        }
    }

    @Nested
    class BulkMoveTickets {

        @Test
        void deleteAction_throwsValidationException() {
            // Arrange
            UUID boardId = UUID.randomUUID();
            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            Board board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);

            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER)).thenReturn(board);
            doThrow(new ValidationException(
                    ExceptionDomainKazanError.VAL_BULK_MOVE_DELETE_NOT_ALLOWED,
                    Map.of()))
                    .when(ticketValidator).ensureBulkMoveActionValid(TicketRelocationAction.DELETE);

            TicketBulkMoveRequest request = new TicketBulkMoveRequest(
                    List.of(UUID.randomUUID()), TicketRelocationAction.DELETE, null, null, null, null, null);

            // Act & Assert
            assertThrows(ValidationException.class, () ->
                    ticketServiceImpl.bulkMoveTickets(user, organizationId, boardId, request));
        }

        @Test
        void ticketCountMismatch_throwsValidationException() {
            // Arrange
            UUID boardId = UUID.randomUUID();
            UUID ticketId1 = UUID.randomUUID();
            UUID ticketId2 = UUID.randomUUID();
            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            Board board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);

            Ticket ticket = Ticket.builder().title("T").key("B-1").type(TicketType.FEATURE).board(board).createdBy(user).build();
            ticket.setId(ticketId1);

            List<Ticket> foundTickets = List.of(ticket);
            List<UUID> requestedIds = List.of(ticketId1, ticketId2);

            // Request asks for 2 tickets but repository only returns 1 (ticketId2 not found on this board).
            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER)).thenReturn(board);
            when(ticketRepository.findAllById(requestedIds))
                    .thenReturn(foundTickets);
            doThrow(new ValidationException(
                    ExceptionDomainKazanError.VAL_BULK_MOVE_TICKETS_NOT_FOUND,
                    Map.of()))
                    .when(ticketValidator).ensureAllTicketsFound(foundTickets, requestedIds);

            TicketBulkMoveRequest request = new TicketBulkMoveRequest(
                    requestedIds, TicketRelocationAction.MOVE_TO_BACKLOG, null, null, null, null, null);

            // Act & Assert
            assertThrows(ValidationException.class, () ->
                    ticketServiceImpl.bulkMoveTickets(user, organizationId, boardId, request));
        }

        @Test
        void moveToBacklog_sameBoard_delegatesToRelocateTickets() {
            // Arrange
            UUID boardId = UUID.randomUUID();
            UUID ticketId = UUID.randomUUID();
            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            Board board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);

            Ticket ticket = Ticket.builder().title("T").key("B-1").type(TicketType.FEATURE).board(board).createdBy(user).build();
            ticket.setId(ticketId);
            List<Ticket> tickets = List.of(ticket);

            Backlog backlog = Backlog.builder().board(board).build();
            backlog.setId(UUID.randomUUID());

            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER)).thenReturn(board);
            when(ticketRepository.findAllById(List.of(ticketId))).thenReturn(tickets);
            when(backlogValidator.ensureBacklogExistsByBoardId(boardId)).thenReturn(backlog);

            TicketBulkMoveRequest request = new TicketBulkMoveRequest(
                    List.of(ticketId), TicketRelocationAction.MOVE_TO_BACKLOG, null, null, null, null, null);

            // Act
            ticketServiceImpl.bulkMoveTickets(user, organizationId, boardId, request);

            // Assert
            verify(backlogValidator).ensureBacklogExistsByBoardId(boardId);
            verify(ticketHelper).moveTickets(
                    eq(tickets), eq(null), eq(null),
                    eq(TicketRelocationAction.MOVE_TO_BACKLOG),
                    eq(null),
                    eq(null),
                    eq(backlog),
                    eq(boardId));
        }

        @Test
        void moveToSprint_sameBoard_delegatesToRelocateTickets() {
            // Arrange
            UUID boardId = UUID.randomUUID();
            UUID ticketId = UUID.randomUUID();
            UUID targetSprintId = UUID.randomUUID();
            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            Board board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);

            Ticket ticket = Ticket.builder().title("T").key("B-1").type(TicketType.FEATURE).board(board).createdBy(user).build();
            ticket.setId(ticketId);
            List<Ticket> tickets = List.of(ticket);

            Sprint targetSprint = Sprint.builder().name("Sprint 2").build();
            targetSprint.setId(targetSprintId);
            // Link target sprint to the same board so the same-board validation passes.
            BoardSprint boardSprint = BoardSprint.builder().board(board).sprint(targetSprint).build();
            boardSprint.setId(UUID.randomUUID());
            targetSprint.getBoardSprints().add(boardSprint);

            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER)).thenReturn(board);
            when(ticketRepository.findAllById(List.of(ticketId))).thenReturn(tickets);
            when(sprintValidator.ensureSprintExists(targetSprintId)).thenReturn(targetSprint);

            TicketBulkMoveRequest request = new TicketBulkMoveRequest(
                    List.of(ticketId), TicketRelocationAction.MOVE_TO_SPRINT, targetSprintId, null, null, null, null);

            // Act
            ticketServiceImpl.bulkMoveTickets(user, organizationId, boardId, request);

            // Assert
            verify(sprintValidator).ensureSprintExists(targetSprintId);
            verify(ticketHelper).moveTickets(
                    eq(tickets), eq(null), eq(null),
                    eq(TicketRelocationAction.MOVE_TO_SPRINT),
                    eq(null),
                    eq(targetSprint),
                    eq(null),
                    eq(boardId));
        }

        @Test
        void moveToSprint_missingTargetSprintId_throwsValidationException() {
            // Arrange
            UUID boardId = UUID.randomUUID();
            UUID ticketId = UUID.randomUUID();
            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            Board board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);

            Ticket ticket = Ticket.builder().title("T").key("B-1").type(TicketType.FEATURE).board(board).createdBy(user).build();
            ticket.setId(ticketId);

            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER)).thenReturn(board);
            when(ticketRepository.findAllById(List.of(ticketId))).thenReturn(List.of(ticket));
            doThrow(new ValidationException(
                    ExceptionDomainKazanError.VAL_SPRINT_TARGET_SPRINT_REQUIRED,
                    Map.of()))
                    .when(ticketValidator).ensureTargetSprintProvided(null, boardId);

            // targetSprintId is null with MOVE_TO_SPRINT action
            TicketBulkMoveRequest request = new TicketBulkMoveRequest(
                    List.of(ticketId), TicketRelocationAction.MOVE_TO_SPRINT, null, null, null, null, null);

            // Act & Assert
            assertThrows(ValidationException.class, () ->
                    ticketServiceImpl.bulkMoveTickets(user, organizationId, boardId, request));
        }

        @Test
        void moveToBacklog_crossBoard_resolvesTargetBoardAndDelegates() {
            // Arrange
            UUID boardId = UUID.randomUUID();
            UUID targetBoardId = UUID.randomUUID();
            UUID ticketId = UUID.randomUUID();
            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            Board board = Board.builder().name("Source").prefix("S").build();
            board.setId(boardId);

            Board targetBoard = Board.builder().name("Target").prefix("T").build();
            targetBoard.setId(targetBoardId);

            Ticket ticket = Ticket.builder().title("T").key("S-1").type(TicketType.FEATURE).board(board).createdBy(user).build();
            ticket.setId(ticketId);
            List<Ticket> tickets = List.of(ticket);

            Backlog targetBacklog = Backlog.builder().board(targetBoard).build();
            targetBacklog.setId(UUID.randomUUID());

            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER)).thenReturn(board);
            when(ticketRepository.findAllById(List.of(ticketId))).thenReturn(tickets);
            when(boardAccessService.verifyBoardAccess(organizationId, targetBoardId, user.getId(), BoardMemberRole.MEMBER)).thenReturn(targetBoard);
            when(backlogValidator.ensureBacklogExistsByBoardId(targetBoardId)).thenReturn(targetBacklog);

            TicketBulkMoveRequest request = new TicketBulkMoveRequest(
                    List.of(ticketId), TicketRelocationAction.MOVE_TO_BACKLOG, null, targetBoardId, null, null, null);

            // Act
            ticketServiceImpl.bulkMoveTickets(user, organizationId, boardId, request);

            // Assert — boardId called twice: initial board load + per-source-board stream check (ticket is on boardId).
            verify(boardAccessService, times(2)).verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER);
            verify(boardAccessService).verifyBoardAccess(organizationId, targetBoardId, user.getId(), BoardMemberRole.MEMBER);
            verify(backlogValidator).ensureBacklogExistsByBoardId(targetBoardId);
            verify(ticketHelper).moveTickets(
                    eq(tickets), eq(null), eq(null),
                    eq(TicketRelocationAction.MOVE_TO_BACKLOG),
                    eq(targetBoard),
                    eq(null),
                    eq(targetBacklog),
                    eq(boardId));
        }

        @Test
        void crossBoard_userLacksPermissionOnTargetBoard_throwsForbiddenException() {
            // Arrange
            UUID boardId = UUID.randomUUID();
            UUID targetBoardId = UUID.randomUUID();
            UUID ticketId = UUID.randomUUID();
            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            Board board = Board.builder().name("Source").prefix("S").build();
            board.setId(boardId);

            Board targetBoard = Board.builder().name("Target").prefix("T").build();
            targetBoard.setId(targetBoardId);

            Ticket ticket = Ticket.builder().title("T").key("S-1").type(TicketType.FEATURE).board(board).createdBy(user).build();
            ticket.setId(ticketId);

            // Source board access passes (used for initial board load and per-source-board check).
            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER)).thenReturn(board);
            when(ticketRepository.findAllById(List.of(ticketId))).thenReturn(List.of(ticket));
            // Effective destination board access check fails.
            doThrow(new ForbiddenException(
                    ExceptionDomainKazanError.SEC_INSUFFICIENT_BOARD_PERMISSIONS,
                    Map.of()))
                    .when(boardAccessService).verifyBoardAccess(organizationId, targetBoardId, user.getId(), BoardMemberRole.MEMBER);

            TicketBulkMoveRequest request = new TicketBulkMoveRequest(
                    List.of(ticketId), TicketRelocationAction.MOVE_TO_BACKLOG, null, targetBoardId, null, null, null);

            // Act & Assert
            assertThrows(ForbiddenException.class, () ->
                    ticketServiceImpl.bulkMoveTickets(user, organizationId, boardId, request));
        }

        @Test
        void moveToBacklog_crossBoardTickets_noTargetBoardId_setsTargetBoardToUrlBoard() {
            // Arrange
            UUID boardAId = UUID.randomUUID();
            UUID boardBId = UUID.randomUUID();
            UUID ticketId1 = UUID.randomUUID();
            UUID ticketId2 = UUID.randomUUID();
            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            Board boardA = Board.builder().name("Board A").prefix("A").build();
            boardA.setId(boardAId);

            Board boardB = Board.builder().name("Board B").prefix("B").build();
            boardB.setId(boardBId);

            Ticket ticketOnA = Ticket.builder().title("T1").key("A-1").type(TicketType.FEATURE).board(boardA).createdBy(user).build();
            ticketOnA.setId(ticketId1);

            Ticket ticketOnB = Ticket.builder().title("T2").key("B-1").type(TicketType.FEATURE).board(boardB).createdBy(user).build();
            ticketOnB.setId(ticketId2);

            List<UUID> requestedIds = List.of(ticketId1, ticketId2);
            List<Ticket> tickets = List.of(ticketOnA, ticketOnB);

            Backlog backlog = Backlog.builder().board(boardA).build();
            backlog.setId(UUID.randomUUID());

            // boardA is used for initial board load, source-board check, and effective destination.
            when(boardAccessService.verifyBoardAccess(organizationId, boardAId, user.getId(), BoardMemberRole.MEMBER)).thenReturn(boardA);
            when(boardAccessService.verifyBoardAccess(organizationId, boardBId, user.getId(), BoardMemberRole.MEMBER)).thenReturn(boardB);
            when(ticketRepository.findAllById(requestedIds)).thenReturn(tickets);
            when(backlogValidator.ensureBacklogExistsByBoardId(boardAId)).thenReturn(backlog);

            // targetBoardId is null — tickets come from two different boards
            TicketBulkMoveRequest request = new TicketBulkMoveRequest(
                    requestedIds, TicketRelocationAction.MOVE_TO_BACKLOG, null, null, null, null, null);

            // Act
            ticketServiceImpl.bulkMoveTickets(user, organizationId, boardAId, request);

            // Assert — verifyBoardAccess is called: once for initial board, once per distinct source board.
            // boardA appears twice: initial load + source-board check; boardB once as source-board check.
            verify(boardAccessService, times(2)).verifyBoardAccess(organizationId, boardAId, user.getId(), BoardMemberRole.MEMBER);
            verify(boardAccessService).verifyBoardAccess(organizationId, boardBId, user.getId(), BoardMemberRole.MEMBER);

            // The key assertion: targetBoard should be boardA (URL board), not null,
            // so that relocateTickets applies cross-board field updates for ticketOnB.
            verify(ticketHelper).moveTickets(
                    eq(tickets), eq(null), eq(null),
                    eq(TicketRelocationAction.MOVE_TO_BACKLOG),
                    eq(boardA),
                    eq(null),
                    eq(backlog),
                    eq(boardAId));
        }
    }

    @Nested
    @DisplayName("Creating a DRILL ticket")
    class CreateTicketDrill {

        private User user;
        private UUID boardId;
        private UUID backlogId;

        @BeforeEach
        void setUpFixtures() {
            boardId = UUID.randomUUID();
            backlogId = UUID.randomUUID();
            user = User.builder().build();
            user.setId(UUID.randomUUID());
            Board board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);
            Backlog backlog = Backlog.builder().board(board).build();
            backlog.setId(backlogId);
            lenient().when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(),
                    BoardMemberRole.MEMBER)).thenReturn(board);
            lenient().when(backlogValidator.ensureBacklogExistsByBoard(backlogId, boardId)).thenReturn(backlog);
            lenient().when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));
        }

        @Test
        @DisplayName("A new DRILL ticket gets its drill details, checked against its type, and keeps its "
                + "description as sent")
        void drillTicket_setsDrillAndKeepsDescription() {
            // Arrange: a DRILL create of a procedure test.
            TicketDrillRequest drillRequest = new TicketDrillRequest(TicketDrillType.PROCEDURE_TEST,
                    UUID.randomUUID(), null, 6, null, null, null, null, null,
                    null, null, null);
            TicketCreateRequest request = new TicketCreateRequest(
                    "Restore drill", "Quarterly.", TicketType.DRILL, TicketPriority.MEDIUM, TicketStatus.TODO,
                    null, null, null, null, null,
                    null, backlogId, null, null, null,
                    null, null, null,
                    null, null, null, drillRequest, null);
            Ticket mapped = Ticket.builder().title("Restore drill").description("Quarterly.").type(TicketType.DRILL)
                    .priority(TicketPriority.MEDIUM).status(TicketStatus.TODO).build();
            TicketDrill drill = TicketDrill.builder().type(TicketDrillType.PROCEDURE_TEST)
                    .runbookId(drillRequest.runbookId()).intervalMonths(6).build();
            when(ticketMapper.toEntity(request)).thenReturn(mapped);
            when(ticketMapper.toDrill(drillRequest)).thenReturn(drill);

            // Act
            ticketServiceImpl.createTicket(user, organizationId, boardId, request);

            // Assert: the drill data is set, the runbook is checked and the description is what the person wrote.
            verify(ticketDrillValidator).ensureDrillDetailsMatchType(TicketType.DRILL, drillRequest, null);
            verify(ticketDrillValidator).ensureDrillFieldsMatchType(drillRequest);
            verify(ticketDrillValidator).ensureRunbookUsable(organizationId, drillRequest);
            assertThat(mapped.getDrill()).isSameAs(drill);
            assertThat(mapped.getDescription()).isEqualTo("Quarterly.");
        }

        /**
         * The close rule reads the drill data, so it runs after they are set on the new ticket.
         */
        @Test
        @DisplayName("A DRILL created as DONE with an outcome is saved")
        void drillCreatedDoneWithOutcome_saves() {
            // Arrange
            TicketCreateRequest request = givenDrillCreatedDone(TicketDrillOutcome.PASSED);

            // Act
            ticketServiceImpl.createTicket(user, organizationId, boardId, request);

            // Assert
            ArgumentCaptor<Ticket> saved = ArgumentCaptor.forClass(Ticket.class);
            verify(ticketRepository).save(saved.capture());
            assertThat(saved.getValue().getStatus()).isEqualTo(TicketStatus.DONE);
        }

        @Test
        @DisplayName("A DRILL created as DONE without an outcome is refused and not saved")
        void drillCreatedDoneWithoutOutcome_throwsAndSavesNothing() {
            // Arrange
            TicketCreateRequest request = givenDrillCreatedDone(null);

            // Act and Assert
            assertThatThrownBy(() -> ticketServiceImpl.createTicket(user, organizationId, boardId, request))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.VAL_DRILL_CLOSE_REQUIRES_OUTCOME.getCode()));
            verify(ticketRepository, never()).save(any(Ticket.class));
        }

        /**
         * A create of a DONE drill with the given outcome, checked by the real close rule. It is planned in a
         * sprint, since a ticket created in a backlog starts as TODO whatever status it asks for.
         */
        private TicketCreateRequest givenDrillCreatedDone(TicketDrillOutcome outcome) {
            UUID sprintId = UUID.randomUUID();
            TicketDrillRequest drillRequest = new TicketDrillRequest(TicketDrillType.PROCEDURE_TEST,
                    UUID.randomUUID(), null, null, null, null, null, null, null,
                    null, null, outcome);
            TicketCreateRequest request = new TicketCreateRequest(
                    "Restore drill", null, TicketType.DRILL, TicketPriority.MEDIUM, TicketStatus.DONE,
                    null, null, null, null, null,
                    sprintId, null, null, null, null,
                    null, null, null,
                    null, null, null, drillRequest, null);
            when(sprintValidator.ensureSprintExistsInOrganization(organizationId, sprintId))
                    .thenReturn(Sprint.builder().build());
            when(ticketMapper.toEntity(request)).thenReturn(Ticket.builder().title("Restore drill")
                    .type(TicketType.DRILL).priority(TicketPriority.MEDIUM).status(TicketStatus.DONE).build());
            when(ticketMapper.toDrill(drillRequest)).thenReturn(TicketDrill.builder()
                    .type(TicketDrillType.PROCEDURE_TEST).runbookId(drillRequest.runbookId()).outcome(outcome)
                    .build());
            TicketDrillValidator closeRule = new TicketDrillValidator(mock(RunbookQueryService.class),
                    mock(PlaybookQueryService.class), mock(LoggingService.class));
            doAnswer(invocation -> {
                closeRule.ensureDrillCanBeClosed(invocation.getArgument(0), invocation.getArgument(1));
                return null;
            }).when(ticketDrillValidator).ensureDrillCanBeClosed(any(Ticket.class), any());
            return request;
        }

        @Test
        @DisplayName("A ticket of another type is stored without drill data")
        void otherType_writesNoDrillData() {
            // Arrange
            TicketCreateRequest request = new TicketCreateRequest(
                    "Bug", "Broken.", TicketType.BUG, TicketPriority.MEDIUM, TicketStatus.TODO,
                    null, null, null, null, null,
                    null, backlogId, null, null, null,
                    null, null, null,
                    null, null, null, null, null);
            Ticket mapped = Ticket.builder().title("Bug").description("Broken.").type(TicketType.BUG)
                    .priority(TicketPriority.MEDIUM).status(TicketStatus.TODO).build();
            when(ticketMapper.toEntity(request)).thenReturn(mapped);

            // Act
            ticketServiceImpl.createTicket(user, organizationId, boardId, request);

            // Assert
            assertThat(mapped.getDrill()).isNull();
            assertThat(mapped.getDescription()).isEqualTo("Broken.");
        }
    }

    @Nested
    @DisplayName("Updating the drill data of a ticket")
    class UpdateTicketDrill {

        private User user;
        private UUID boardId;
        private Board board;

        @BeforeEach
        void setUpFixtures() {
            boardId = UUID.randomUUID();
            user = User.builder().build();
            user.setId(UUID.randomUUID());
            board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);
            lenient().when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(),
                    BoardMemberRole.MEMBER)).thenReturn(board);
            lenient().when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));
        }

        private Ticket storedDrillTicket() {
            Ticket ticket = Ticket.builder().title("Drill").key("B-1").description("Steps.").type(TicketType.DRILL)
                    .status(TicketStatus.TODO).board(board).createdBy(user).build();
            ticket.setId(UUID.randomUUID());
            ticket.setDrill(TicketDrill.builder().type(TicketDrillType.CHAOS_EXPERIMENT).hypothesis("Holds")
                    .scope("Staging").allowedFaults("Kill a pod").abortConditions("Errors").rollback("Restart")
                    .build());
            when(ticketValidator.ensureTicketExists(boardId, ticket.getId())).thenReturn(ticket);
            return ticket;
        }

        @Test
        @DisplayName("A DRILL ticket sent as another type is refused before anything changes, and keeps its drill")
        void typeChangedFromDrill_throwsAndKeepsDrill() {
            // Arrange: the update makes the DRILL ticket a feature, which the validator refuses.
            Ticket ticket = storedDrillTicket();
            TicketDrill stored = ticket.getDrill();
            TicketUpdateRequest request = TicketUpdateRequestBuilder.resending(ticket).type(TicketType.FEATURE).build();
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_TICKET_KIND_FIXED))
                    .when(ticketValidator).ensureTicketKindUnchanged(TicketType.DRILL, TicketType.FEATURE);

            // Act and Assert: the update is refused.
            assertThatThrownBy(() -> ticketServiceImpl.updateTicket(user, organizationId, boardId, ticket.getId(),
                    request))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_KIND_FIXED.getCode()));

            // Assert: the ticket is neither changed nor saved, and keeps its type and drill details.
            verify(ticketMapper, never()).updateEntity(any(Ticket.class), any(TicketUpdateRequest.class));
            verify(ticketRepository, never()).save(any(Ticket.class));
            assertThat(ticket.getType()).isEqualTo(TicketType.DRILL);
            assertThat(ticket.getDrill()).isSameAs(stored);
        }

        @Test
        @DisplayName("An update of a DRILL ticket takes the drill details and keeps its description as sent")
        void drillTicketUpdated_appliesDrillAndKeepsDescription() {
            // Arrange: the update sends new drill details and a new description.
            Ticket ticket = storedDrillTicket();
            TicketDrill stored = ticket.getDrill();
            TicketDrillRequest drillRequest = new TicketDrillRequest(TicketDrillType.PROCEDURE_TEST,
                    UUID.randomUUID(), null, 12, null, null, null, null, null,
                    null, null, null);
            TicketUpdateRequest request = TicketUpdateRequestBuilder.resending(ticket).description("Edited.")
                    .drill(drillRequest).build();
            doAnswer(invocation -> {
                ((Ticket) invocation.getArgument(0)).setDescription("Edited.");
                return null;
            }).when(ticketMapper).updateEntity(any(Ticket.class), any(TicketUpdateRequest.class));

            // Act
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticket.getId(), request);

            // Assert: the drill is checked against its type, the stored drill details take the update as a whole
            // and the description is as sent.
            verify(ticketDrillValidator).ensureDrillFieldsMatchType(drillRequest);
            verify(ticketMapper).updateDrill(stored, drillRequest);
            assertThat(ticket.getDrill()).isSameAs(stored);
            assertThat(ticket.getDescription()).isEqualTo("Edited.");
        }
    }

    @Nested
    @DisplayName("Creating an EXPIRATION ticket")
    class CreateTicketExpiration {

        private User user;
        private UUID boardId;
        private UUID backlogId;

        @BeforeEach
        void setUpFixtures() {
            boardId = UUID.randomUUID();
            backlogId = UUID.randomUUID();
            user = User.builder().build();
            user.setId(UUID.randomUUID());
            Board board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);
            Backlog backlog = Backlog.builder().board(board).build();
            backlog.setId(backlogId);
            lenient().when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(),
                    BoardMemberRole.MEMBER)).thenReturn(board);
            lenient().when(backlogValidator.ensureBacklogExistsByBoard(backlogId, boardId)).thenReturn(backlog);
            lenient().when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));
        }

        /** A create request of the given type, with the given expiration details. */
        private TicketCreateRequest aCreateRequest(TicketType type, TicketExpirationRequest expirationRequest) {
            return new TicketCreateRequest(
                    "Renew", "Before it lapses.", type, TicketPriority.MEDIUM, TicketStatus.TODO,
                    null, null, null, null, null,
                    null, backlogId, null, null, null,
                    null, null, null,
                    null, null, null, null, expirationRequest);
        }

        @Test
        @DisplayName("A new EXPIRATION ticket stores its expiration details, checked against its type and its asset")
        void expirationTicket_storesExpirationAndChecksTypeAndAsset() {
            // Arrange: an EXPIRATION create of a certificate that names an asset.
            TicketExpirationRequest expirationRequest = new TicketExpirationRequest(TicketExpirationType.CERTIFICATE,
                    Instant.parse("2027-03-01T23:59:59Z"), 90, 12, UUID.randomUUID());
            TicketCreateRequest request = aCreateRequest(TicketType.EXPIRATION, expirationRequest);
            Ticket mapped = Ticket.builder().title("Renew").description("Before it lapses.")
                    .type(TicketType.EXPIRATION).priority(TicketPriority.MEDIUM).status(TicketStatus.TODO).build();
            TicketExpiration expiration = TicketExpiration.builder().type(TicketExpirationType.CERTIFICATE)
                    .expiresAt(expirationRequest.expiresAt()).firstReminderDays(90).renewalMonths(12)
                    .assetId(expirationRequest.assetId()).build();
            when(ticketMapper.toEntity(request)).thenReturn(mapped);
            when(ticketMapper.toExpiration(expirationRequest)).thenReturn(expiration);

            // Act: the person creates the ticket.
            ticketServiceImpl.createTicket(user, organizationId, boardId, request);

            // Assert: the details are checked against the type and the asset, and the ticket stores the mapped ones.
            verify(ticketExpirationValidator).ensureExpirationDetailsMatchType(TicketType.EXPIRATION,
                    expirationRequest);
            verify(ticketExpirationValidator).ensureAssetUsable(organizationId, expirationRequest);
            assertThat(mapped.getExpiration()).isSameAs(expiration);
        }

        @Test
        @DisplayName("A ticket of another type is stored without expiration details")
        void otherType_writesNoExpirationData() {
            // Arrange: a bug create that sends no expiration details.
            TicketCreateRequest request = aCreateRequest(TicketType.BUG, null);
            Ticket mapped = Ticket.builder().title("Renew").description("Before it lapses.").type(TicketType.BUG)
                    .priority(TicketPriority.MEDIUM).status(TicketStatus.TODO).build();
            when(ticketMapper.toEntity(request)).thenReturn(mapped);

            // Act: the person creates the ticket.
            ticketServiceImpl.createTicket(user, organizationId, boardId, request);

            // Assert: no expiration is mapped or stored.
            verify(ticketMapper, never()).toExpiration(any(TicketExpirationRequest.class));
            assertThat(mapped.getExpiration()).isNull();
        }

        @Test
        @DisplayName("An EXPIRATION ticket without its details is refused before a key is drawn or anything is saved")
        void expirationTypeWithoutDetails_throwsBeforeKeyAndSave() {
            // Arrange: the validator refuses an EXPIRATION create that carries no details.
            TicketCreateRequest request = aCreateRequest(TicketType.EXPIRATION, null);
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_TICKET_EXPIRATION_REQUIRED))
                    .when(ticketExpirationValidator).ensureExpirationDetailsMatchType(TicketType.EXPIRATION, null);

            // Act and Assert: the create is refused.
            assertThatThrownBy(() -> ticketServiceImpl.createTicket(user, organizationId, boardId, request))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_EXPIRATION_REQUIRED.getCode()));

            // Assert: no ticket key was drawn and nothing was saved.
            verify(boardRepository, never()).incrementAndGetTicketCounter(any(UUID.class));
            verify(ticketRepository, never()).save(any(Ticket.class));
        }
    }

    @Nested
    @DisplayName("Updating the expiration details of a ticket")
    class UpdateTicketExpiration {

        private User user;
        private UUID boardId;
        private Board board;

        @BeforeEach
        void setUpFixtures() {
            boardId = UUID.randomUUID();
            user = User.builder().build();
            user.setId(UUID.randomUUID());
            board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);
            lenient().when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(),
                    BoardMemberRole.MEMBER)).thenReturn(board);
            lenient().when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));
        }

        /** A stored ticket of the given type that the board's ticket lookup finds. */
        private Ticket aStoredTicket(TicketType type) {
            Ticket ticket = Ticket.builder().title("Renew").key("B-1").description("Steps.").type(type)
                    .status(TicketStatus.TODO).board(board).createdBy(user).build();
            ticket.setId(UUID.randomUUID());
            when(ticketValidator.ensureTicketExists(boardId, ticket.getId())).thenReturn(ticket);
            return ticket;
        }

        @Test
        @DisplayName("An update of an EXPIRATION ticket checks the details and takes them into the stored ones")
        void expirationTicketUpdated_appliesExpirationAndChecksAsset() {
            // Arrange: a stored EXPIRATION ticket and an update that sends new expiration details.
            Ticket ticket = aStoredTicket(TicketType.EXPIRATION);
            TicketExpiration stored = TicketExpiration.builder().type(TicketExpirationType.DOMAIN)
                    .expiresAt(Instant.parse("2027-01-01T23:59:59Z")).firstReminderDays(30).build();
            ticket.setExpiration(stored);
            TicketExpirationRequest expirationRequest = new TicketExpirationRequest(TicketExpirationType.CERTIFICATE,
                    Instant.parse("2027-06-01T23:59:59Z"), 60, null, UUID.randomUUID());
            TicketUpdateRequest request = TicketUpdateRequestBuilder.resending(ticket).type(TicketType.EXPIRATION)
                    .expiration(expirationRequest).build();

            // Act: the person saves the ticket.
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticket.getId(), request);

            // Assert: the details are checked against the stored ones and the stored details take the update.
            verify(ticketExpirationValidator).ensureExpirationDetailsMatchType(TicketType.EXPIRATION,
                    expirationRequest);
            verify(ticketExpirationValidator).ensureChangedAssetUsable(organizationId, expirationRequest, stored);
            verify(ticketMapper).updateExpiration(stored, expirationRequest);
            assertThat(ticket.getExpiration()).isSameAs(stored);
        }

        @Test
        @DisplayName("An update of a ticket of another type leaves its expiration details untouched")
        void otherType_leavesExpirationUntouched() {
            // Arrange: a stored bug and an update that sends no expiration details.
            Ticket ticket = aStoredTicket(TicketType.BUG);
            TicketUpdateRequest request = TicketUpdateRequestBuilder.resending(ticket).build();

            // Act: the person saves the ticket.
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticket.getId(), request);

            // Assert: no expiration is applied, and the ticket has none.
            verify(ticketMapper, never()).updateExpiration(any(TicketExpiration.class),
                    any(TicketExpirationRequest.class));
            assertThat(ticket.getExpiration()).isNull();
        }
    }

    @Nested
    class DeprecatedTaskTypeAlias {

        private User user;
        private Board board;
        private UUID boardId;

        @BeforeEach
        void setUpFixtures() {
            boardId = UUID.randomUUID();
            user = User.builder().build();
            user.setId(UUID.randomUUID());
            board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);
            lenient().when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER)).thenReturn(board);
        }

        @Test
        @SuppressWarnings("deprecation")
        void createTicket_typeTask_storesFeature() {
            // Arrange
            UUID backlogId = UUID.randomUUID();
            Backlog backlog = Backlog.builder().board(board).build();
            backlog.setId(backlogId);
            Ticket mapped = Ticket.builder()
                    .title("T").type(TicketType.TASK).priority(TicketPriority.MEDIUM).status(TicketStatus.TODO)
                    .build();
            TicketCreateRequest request = new TicketCreateRequest(
                    "T", null, TicketType.TASK, TicketPriority.MEDIUM, TicketStatus.TODO,
                    null, null, null, null, null,
                    null, backlogId, null, null, null,
                    null, null, null,
                    null, null, null, null, null);
            when(ticketMapper.toEntity(request)).thenReturn(mapped);
            when(backlogValidator.ensureBacklogExistsByBoard(backlogId, boardId)).thenReturn(backlog);
            when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

            // Act
            ticketServiceImpl.createTicket(user, organizationId, boardId, request);

            // Assert
            assertThat(mapped.getType()).isEqualTo(TicketType.FEATURE);
        }

        @Test
        @DisplayName("A suggestion is stored through the creation helper as a TODO backlog ticket created by the user")
        void createTicketDirect_anySuggestion_isSavedAsABacklogTicketOfTheUser() {
            // Arrange: the creation helper stores what it is given.
            Backlog backlog = Backlog.builder().board(board).build();
            backlog.setId(UUID.randomUUID());
            Ticket saved = Ticket.builder().key("B-1").type(TicketType.BUG).status(TicketStatus.TODO).build();
            when(ticketCreationHelper.saveTodoBacklogTicket(eq(board), eq(backlog), eq("T"), eq(null), eq("B-1"),
                    eq(TicketType.BUG), eq(TicketPriority.HIGH), any())).thenReturn(saved);

            // Act
            ticketServiceImpl.createTicketDirect(
                    user, board, backlog, "T", null, "B-1", TicketType.BUG, TicketPriority.HIGH);

            // Assert: the creator the service hands the helper is the user.
            ArgumentCaptor<Consumer<Ticket>> creatorSetter = ArgumentCaptor.captor();
            verify(ticketCreationHelper).saveTodoBacklogTicket(eq(board), eq(backlog), eq("T"), eq(null),
                    eq("B-1"), eq(TicketType.BUG), eq(TicketPriority.HIGH), creatorSetter.capture());
            Ticket created = Ticket.builder().build();
            creatorSetter.getValue().accept(created);
            assertThat(created.getCreatedBy()).isSameAs(user);
        }

        @Test
        @SuppressWarnings("deprecation")
        void updateTicket_typeTask_storesFeature() {
            // Arrange
            UUID ticketId = UUID.randomUUID();
            Ticket ticket = Ticket.builder()
                    .title("T").key("B-1").type(TicketType.BUG).status(TicketStatus.TODO)
                    .board(board).createdBy(user).build();
            ticket.setId(ticketId);
            TicketUpdateRequest request = TicketUpdateRequestBuilder.resending(ticket).type(TicketType.TASK).build();
            when(ticketValidator.ensureTicketExists(boardId, ticketId)).thenReturn(ticket);
            doAnswer(invocation -> {
                ((Ticket) invocation.getArgument(0)).setType(TicketType.TASK);
                return null;
            }).when(ticketMapper).updateEntity(any(Ticket.class), any(TicketUpdateRequest.class));
            when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

            // Act
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId, request);

            // Assert
            assertThat(ticket.getType()).isEqualTo(TicketType.FEATURE);
        }
    }

    @Nested
    class BacklogStatusRule {

        @Test
        void createTicket_withoutSprintAndNonTodoStatus_storesTodo() {
            // Arrange
            UUID boardId = UUID.randomUUID();
            UUID backlogId = UUID.randomUUID();
            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            Board board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);

            Backlog backlog = Backlog.builder().board(board).build();
            backlog.setId(backlogId);

            Ticket mapped = Ticket.builder()
                    .title("T")
                    .type(TicketType.FEATURE)
                    .priority(TicketPriority.MEDIUM)
                    .status(TicketStatus.IN_PROGRESS)
                    .build();

            TicketCreateRequest request = new TicketCreateRequest(
                    "T", null, TicketType.FEATURE, TicketPriority.MEDIUM, TicketStatus.IN_PROGRESS,
                    null, null, null, null, null,
                    null, backlogId, null, null, null,
                    null, null, null,
                    null, null, null, null, null);

            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER)).thenReturn(board);
            when(ticketMapper.toEntity(request)).thenReturn(mapped);
            when(backlogValidator.ensureBacklogExistsByBoard(backlogId, boardId)).thenReturn(backlog);
            when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

            // Act
            ticketServiceImpl.createTicket(user, organizationId, boardId, request);

            // Assert
            assertThat(mapped.getStatus()).isEqualTo(TicketStatus.TODO);
            assertThat(mapped.getBacklog()).isEqualTo(backlog);
            verify(ticketRepository).save(mapped);
        }

        @Test
        void updateTicket_backlogTicketSetToInProgress_resetsStatusToTodo() {
            // Arrange
            UUID boardId = UUID.randomUUID();
            UUID ticketId = UUID.randomUUID();
            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            Board board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);

            Backlog backlog = Backlog.builder().board(board).build();
            backlog.setId(UUID.randomUUID());

            // Ticket sits in the backlog: no sprint.
            Ticket ticket = Ticket.builder()
                    .title("T").key("B-1").type(TicketType.FEATURE)
                    .status(TicketStatus.TODO)
                    .board(board).backlog(backlog).createdBy(user)
                    .build();
            ticket.setId(ticketId);

            TicketUpdateRequest request = TicketUpdateRequestBuilder.resending(ticket).status(TicketStatus.IN_PROGRESS).build();

            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER)).thenReturn(board);
            when(ticketValidator.ensureTicketExists(boardId, ticketId)).thenReturn(ticket);
            when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

            // Act
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId, request);

            // Assert
            assertThat(ticket.getStatus()).isEqualTo(TicketStatus.TODO);
            verify(ticketRepository).save(ticket);
        }

        @Test
        void updateTicket_backlogSubTicketSetToDone_keepsDone() {
            // A sub-ticket inherits its parent's backlog placement, but its status
            // is the completion checkbox that drives the parent's percentage. The
            // backlog status rule must not reset it.

            // Arrange
            UUID boardId = UUID.randomUUID();
            UUID ticketId = UUID.randomUUID();
            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            Board board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);

            Backlog backlog = Backlog.builder().board(board).build();
            backlog.setId(UUID.randomUUID());

            Ticket parentTicket = Ticket.builder()
                    .title("P").key("B-1").type(TicketType.FEATURE)
                    .status(TicketStatus.TODO)
                    .board(board).backlog(backlog).createdBy(user)
                    .build();
            parentTicket.setId(UUID.randomUUID());

            // Sub-ticket sits in the same backlog as its parent: no sprint.
            Ticket subTicket = Ticket.builder()
                    .title("S").key("B-2").type(TicketType.FEATURE)
                    .status(TicketStatus.TODO)
                    .board(board).backlog(backlog).parentTicket(parentTicket).createdBy(user)
                    .build();
            subTicket.setId(ticketId);

            TicketUpdateRequest request = TicketUpdateRequestBuilder.resending(subTicket).status(TicketStatus.DONE).build();

            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER)).thenReturn(board);
            when(ticketValidator.ensureTicketExists(boardId, ticketId)).thenReturn(subTicket);
            when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

            // Act
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId, request);

            // Assert
            assertThat(subTicket.getStatus()).isEqualTo(TicketStatus.DONE);
            verify(ticketRepository).save(subTicket);
        }

        @Test
        void updateTicket_doneTicketMovedIntoSprint_keepsStatus() {
            // Arrange
            UUID boardId = UUID.randomUUID();
            UUID ticketId = UUID.randomUUID();
            UUID parentTicketId = UUID.randomUUID();
            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            Board board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);

            Backlog backlog = Backlog.builder().board(board).build();
            backlog.setId(UUID.randomUUID());

            Sprint sprint = Sprint.builder().name("Sprint").build();
            sprint.setId(UUID.randomUUID());

            // Ticket starts in the backlog and is pulled into the parent's sprint.
            Ticket ticket = Ticket.builder()
                    .title("T").key("B-1").type(TicketType.FEATURE)
                    .status(TicketStatus.DONE)
                    .board(board).backlog(backlog).createdBy(user)
                    .build();
            ticket.setId(ticketId);

            Ticket parentTicket = Ticket.builder()
                    .title("P").key("B-2").type(TicketType.FEATURE)
                    .status(TicketStatus.IN_PROGRESS)
                    .board(board).sprint(sprint).createdBy(user)
                    .build();
            parentTicket.setId(parentTicketId);

            TicketUpdateRequest request = TicketUpdateRequestBuilder.resending(ticket).parentTicketId(parentTicketId).build();

            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER)).thenReturn(board);
            when(ticketValidator.ensureTicketExists(boardId, ticketId)).thenReturn(ticket);
            when(ticketValidator.ensureTicketExists(boardId, parentTicketId)).thenReturn(parentTicket);
            when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));
            // Stands in for TicketHelper.assignParent, whose placement rule TicketHelperUnitTest covers.
            doAnswer(invocation -> {
                ticket.setParentTicket(parentTicket);
                ticket.setSprint(sprint);
                ticket.setBacklog(null);
                return null;
            }).when(ticketHelper).assignParent(ticket, parentTicket);

            // Act
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId, request);

            // Assert
            assertThat(ticket.getSprint()).isEqualTo(sprint);
            assertThat(ticket.getStatus()).isEqualTo(TicketStatus.DONE);
        }
    }

    @Nested
    class StatusRuleValidation {

        private final UUID boardId = UUID.randomUUID();
        private final UUID ticketId = UUID.randomUUID();
        private User user;
        private Board board;
        private Sprint sprint;

        @BeforeEach
        void setUp() {
            user = User.builder().build();
            user.setId(UUID.randomUUID());
            board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);
            sprint = Sprint.builder().name("Sprint").build();
            sprint.setId(UUID.randomUUID());

            // The service delegates these rules to the validator, so the real rules run here.
            TicketValidator realValidator = new TicketValidator(ticketRepository, loggingService);
            lenient().doAnswer(invocation -> {
                realValidator.ensureBacklogTicketStatusAllowed(invocation.getArgument(0));
                return null;
            }).when(ticketValidator).ensureBacklogTicketStatusAllowed(any(Ticket.class));
            lenient().doAnswer(invocation -> {
                realValidator.ensureIncidentCanBeClosed(invocation.getArgument(0), invocation.getArgument(1));
                return null;
            }).when(ticketValidator).ensureIncidentCanBeClosed(any(Ticket.class), any());
            lenient().doAnswer(invocation -> {
                realValidator.ensureTicketKindUnchanged(invocation.getArgument(0), invocation.getArgument(1));
                return null;
            }).when(ticketValidator).ensureTicketKindUnchanged(any(), any());
            lenient().when(boardAccessService.verifyBoardAccess(
                    organizationId, boardId, user.getId(), BoardMemberRole.MEMBER)).thenReturn(board);
            lenient().when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));
        }

        private Ticket storedTicket(TicketType type, TicketStatus status, Sprint ticketSprint) {
            Backlog backlog = Backlog.builder().board(board).build();
            backlog.setId(UUID.randomUUID());
            Ticket ticket = Ticket.builder()
                    .title("T").key("B-1").type(type).status(status)
                    .board(board).createdBy(user).build();
            if (ticketSprint != null) {
                ticket.setSprint(ticketSprint);
            } else {
                ticket.setBacklog(backlog);
            }
            ticket.setId(ticketId);
            lenient().when(ticketValidator.ensureTicketExists(boardId, ticketId)).thenReturn(ticket);
            return ticket;
        }

        // Stands in for TicketMapper.updateEntity, which copies the type and the incident review as sent. The status
        // is not copied: the service applies it itself, with its rules.
        private void stubUpdateEntity() {
            doAnswer(invocation -> {
                Ticket target = invocation.getArgument(0);
                TicketUpdateRequest source = invocation.getArgument(1);
                if (source.type() != null) {
                    target.setType(source.type());
                }
                if (source.rca() != null || source.lessonsLearned() != null) {
                    if (target.getIncident() == null) {
                        target.setIncident(TicketIncident.builder().build());
                    }
                }
                if (source.rca() != null) {
                    target.getIncident().setRca(source.rca());
                }
                if (source.lessonsLearned() != null) {
                    target.getIncident().setLessonsLearned(source.lessonsLearned());
                }
                return null;
            }).when(ticketMapper).updateEntity(any(Ticket.class), any(TicketUpdateRequest.class));
        }

        // A null argument leaves that field as the ticket stores it, as a client that resends what it read.
        private TicketUpdateRequest updateRequest(Ticket ticket, TicketType type, TicketStatus status, String rca,
                String lessons) {
            TicketUpdateRequestBuilder builder = TicketUpdateRequestBuilder.resending(ticket);
            if (type != null) {
                builder.type(type);
            }
            if (status != null) {
                builder.status(status);
            }
            if (rca != null) {
                builder.rca(rca);
            }
            if (lessons != null) {
                builder.lessonsLearned(lessons);
            }
            return builder.build();
        }

        @Test
        void updateTicket_backlogTicketWithoutStatus_normalizesWithoutValidatingBacklogStatus() {
            // Arrange
            Ticket ticket = storedTicket(TicketType.FEATURE, TicketStatus.IN_PROGRESS, null);
            stubUpdateEntity();

            // Act
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId,
                    updateRequest(ticket, null, null, null, null));

            // Assert
            assertThat(ticket.getStatus()).isEqualTo(TicketStatus.TODO);
            verify(ticketValidator, never()).ensureBacklogTicketStatusAllowed(any(Ticket.class));
            verify(ticketRepository).save(ticket);
        }

        @Test
        void updateTicket_backlogTicketSetToInProgress_throwsAndSavesNothing() {
            // Arrange
            Ticket ticket = storedTicket(TicketType.FEATURE, TicketStatus.TODO, null);
            stubUpdateEntity();
            TicketUpdateRequest request = updateRequest(ticket, null, TicketStatus.IN_PROGRESS, null, null);

            // Act and Assert
            assertThatThrownBy(() -> ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId, request))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_BACKLOG_STATUS.getCode()));
            verify(ticketRepository, never()).save(any(Ticket.class));
        }

        @Test
        void updateTicket_incidentToDoneWithBothTextsInRequest_succeeds() {
            // Arrange
            Ticket ticket = storedTicket(TicketType.INCIDENT, TicketStatus.IN_PROGRESS, sprint);
            stubUpdateEntity();

            // Act
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId,
                    updateRequest(ticket, null, TicketStatus.DONE, "cause", "lessons"));

            // Assert
            assertThat(ticket.getStatus()).isEqualTo(TicketStatus.DONE);
            verify(ticketValidator).ensureIncidentCanBeClosed(ticket, TicketStatus.IN_PROGRESS);
            verify(ticketRepository).save(ticket);
        }

        @Test
        void updateTicket_incidentToDoneWithoutTexts_throwsAndSavesNothing() {
            // Arrange
            Ticket ticket = storedTicket(TicketType.INCIDENT, TicketStatus.IN_PROGRESS, sprint);
            stubUpdateEntity();
            TicketUpdateRequest request = updateRequest(ticket, null, TicketStatus.DONE, null, null);

            // Act and Assert
            assertThatThrownBy(() -> ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId, request))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.VAL_INCIDENT_CLOSE_REQUIRES_RCA.getCode()));
            verify(ticketRepository, never()).save(any(Ticket.class));
        }

        @Test
        void updateTicket_alreadyDoneIncidentWithoutTexts_succeeds() {
            // Arrange
            Ticket ticket = storedTicket(TicketType.INCIDENT, TicketStatus.DONE, sprint);
            stubUpdateEntity();

            // Act
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId,
                    updateRequest(ticket, null, TicketStatus.DONE, null, null));

            // Assert
            verify(ticketRepository).save(ticket);
        }

        @Test
        void updateTicket_featureToDoneWithoutRca_succeedsWithoutIncidentCheck() {
            // Arrange
            Ticket ticket = storedTicket(TicketType.FEATURE, TicketStatus.IN_PROGRESS, sprint);
            stubUpdateEntity();

            // Act
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId,
                    updateRequest(ticket, null, TicketStatus.DONE, null, null));

            // Assert
            assertThat(ticket.getStatus()).isEqualTo(TicketStatus.DONE);
            verify(ticketValidator, never()).ensureIncidentCanBeClosed(any(Ticket.class), any());
            verify(ticketRepository).save(ticket);
        }

        @Test
        @DisplayName("A feature sent as an incident is refused, so it never becomes an incident without a response")
        void updateTicket_featureChangedToIncident_throwsAndSavesNothing() {
            // Arrange
            Ticket ticket = storedTicket(TicketType.FEATURE, TicketStatus.IN_PROGRESS, sprint);
            TicketUpdateRequest request = updateRequest(ticket, TicketType.INCIDENT, TicketStatus.DONE, null, null);

            // Act and Assert
            assertThatThrownBy(() -> ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId, request))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_KIND_FIXED.getCode()));
            verify(ticketRepository, never()).save(any(Ticket.class));
            assertThat(ticket.getType()).isEqualTo(TicketType.FEATURE);
        }

        private TicketCreateRequest createRequest(TicketType type, TicketStatus status, UUID sprintId, UUID backlogId) {
            return new TicketCreateRequest(
                    "T", null, type, null, status,
                    null, null, null, null, null,
                    sprintId, backlogId, null, null, null,
                    null, null, null,
                    null, null, null, null, null);
        }

        private void stubCreate(Ticket mapped, TicketCreateRequest request) {
            when(boardRepository.incrementAndGetTicketCounter(boardId)).thenReturn(1L);
            when(ticketMapper.toEntity(request)).thenReturn(mapped);
        }

        @Test
        void createTicket_backlogWithInProgress_throwsAndSavesNothing() {
            // Arrange
            UUID backlogId = UUID.randomUUID();
            Backlog backlog = Backlog.builder().board(board).build();
            backlog.setId(backlogId);
            Ticket mapped = Ticket.builder().title("T").type(TicketType.FEATURE).status(TicketStatus.IN_PROGRESS).build();
            TicketCreateRequest request = createRequest(TicketType.FEATURE, TicketStatus.IN_PROGRESS, null, backlogId);
            stubCreate(mapped, request);
            when(backlogValidator.ensureBacklogExistsByBoard(backlogId, boardId)).thenReturn(backlog);

            // Act and Assert
            assertThatThrownBy(() -> ticketServiceImpl.createTicket(user, organizationId, boardId, request))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_BACKLOG_STATUS.getCode()));
            verify(ticketRepository, never()).save(any(Ticket.class));
        }

        @Test
        void createTicket_sprintIncidentDoneWithoutRca_throwsAndSavesNothing() {
            // Arrange
            Ticket mapped = Ticket.builder().title("T").type(TicketType.INCIDENT).status(TicketStatus.DONE).build();
            TicketCreateRequest request = createRequest(TicketType.INCIDENT, TicketStatus.DONE, sprint.getId(), null);
            stubCreate(mapped, request);
            when(sprintValidator.ensureSprintExistsInOrganization(organizationId, sprint.getId())).thenReturn(sprint);

            // Act and Assert
            assertThatThrownBy(() -> ticketServiceImpl.createTicket(user, organizationId, boardId, request))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.VAL_INCIDENT_CLOSE_REQUIRES_RCA.getCode()));
            verify(ticketValidator).ensureIncidentCanBeClosed(mapped, null);
            verify(ticketRepository, never()).save(any(Ticket.class));
        }

        @Test
        void createTicket_sprintIncidentDoneWithBothTexts_succeeds() {
            // Arrange
            Ticket mapped = Ticket.builder().title("T").type(TicketType.INCIDENT).status(TicketStatus.DONE)
                    .incident(TicketIncident.builder().rca("cause").lessonsLearned("lessons").build()).build();
            TicketCreateRequest request = createRequest(TicketType.INCIDENT, TicketStatus.DONE, sprint.getId(), null);
            stubCreate(mapped, request);
            when(sprintValidator.ensureSprintExistsInOrganization(organizationId, sprint.getId())).thenReturn(sprint);

            // Act
            ticketServiceImpl.createTicket(user, organizationId, boardId, request);

            // Assert
            verify(ticketRepository).save(mapped);
        }
    }

    @Nested
    class MoveTicket {

        private UUID boardId;
        private UUID ticketId;
        private User user;
        private Board board;
        private Ticket ticket;

        @BeforeEach
        void setUp() {
            boardId = UUID.randomUUID();
            ticketId = UUID.randomUUID();
            user = User.builder().build();
            user.setId(UUID.randomUUID());
            board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);
            ticket = Ticket.builder().title("T").key("B-1").type(TicketType.FEATURE)
                    .status(TicketStatus.DONE).board(board).createdBy(user).build();
            ticket.setId(ticketId);

            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER)).thenReturn(board);
            when(ticketValidator.ensureTicketExists(boardId, ticketId)).thenReturn(ticket);
        }

        @Test
        void moveTicket_toBacklog_relocatesTicketWithItsSubTickets() {
            // The relocation carries sub-tickets, unparents a sub-ticket moved apart from its
            // parent and resets backlog statuses; TicketHelperUnitTest covers those rules.

            // Arrange
            Backlog backlog = Backlog.builder().board(board).build();
            backlog.setId(UUID.randomUUID());
            when(backlogValidator.ensureBacklogExistsByBoard(backlog.getId(), boardId)).thenReturn(backlog);

            // Act
            ticketServiceImpl.moveTicket(user, organizationId, boardId, ticketId, new TicketMoveRequest(null, backlog.getId(), null, null, null));

            // Assert
            verify(ticketHelper).moveTickets(
                    List.of(ticket), null, null, TicketRelocationAction.MOVE_TO_BACKLOG, null, null, backlog, boardId);
            verify(ticketRepository, never()).save(any(Ticket.class));
        }

        @Test
        void moveTicket_toSprint_linksSprintAndRelocatesTicketWithItsSubTickets() {
            // Arrange
            Sprint sprint = Sprint.builder().name("Sprint").build();
            sprint.setId(UUID.randomUUID());
            when(sprintValidator.ensureSprintExistsInOrganization(organizationId, sprint.getId())).thenReturn(sprint);

            // Act
            ticketServiceImpl.moveTicket(user, organizationId, boardId, ticketId, new TicketMoveRequest(sprint.getId(), null, null, null, null));

            // Assert
            verify(sprintService).linkSprintToBoardIfNeeded(sprint, board);
            verify(ticketHelper).moveTickets(
                    List.of(ticket), null, null, TicketRelocationAction.MOVE_TO_SPRINT, null, sprint, null, boardId);
        }

        @Test
        void moveTicket_orderLowerThanCurrent_shiftsRangeUpAndSetsOrderAfterRelocation() {
            // Arrange
            ticket.setDisplayOrder(12);
            Backlog backlog = backlogOnBoard();
            AtomicReference<Integer> orderAtRelocation = captureOrderAtRelocation();

            // Act
            ticketServiceImpl.moveTicket(user, organizationId, boardId, ticketId, new TicketMoveRequest(null, backlog.getId(), 5, null, null));

            // Assert
            assertThat(ticket.getDisplayOrder()).isEqualTo(5);
            assertThat(orderAtRelocation.get()).isEqualTo(12);
            InOrder order = inOrder(entityManager, ticketRepository, ticketValidator);
            order.verify(entityManager).flush();
            order.verify(ticketRepository).shiftDisplayOrderUp(boardId, 5, 12, ticketId);
            order.verify(entityManager).flush();
            order.verify(entityManager).clear();
            order.verify(ticketValidator).ensureTicketExists(boardId, ticketId);
            verify(ticketRepository, never()).shiftDisplayOrderDown(any(), anyInt(), anyInt(), any());
            verify(ticketValidator, never()).ensureTicketOrderIsCorrect(anyInt(), anyInt());
            verify(ticketRepository, never()).save(any(Ticket.class));
        }

        @Test
        void moveTicket_orderHigherThanCurrent_shiftsRangeDownAndSetsOrderAfterRelocation() {
            // Arrange
            ticket.setDisplayOrder(5);
            Sprint sprint = Sprint.builder().name("Sprint").build();
            sprint.setId(UUID.randomUUID());
            when(sprintValidator.ensureSprintExistsInOrganization(organizationId, sprint.getId())).thenReturn(sprint);
            AtomicReference<Integer> orderAtRelocation = captureOrderAtRelocation();

            // Act
            ticketServiceImpl.moveTicket(user, organizationId, boardId, ticketId, new TicketMoveRequest(sprint.getId(), null, 12, null, null));

            // Assert
            assertThat(ticket.getDisplayOrder()).isEqualTo(12);
            assertThat(orderAtRelocation.get()).isEqualTo(5);
            verify(ticketRepository).shiftDisplayOrderDown(boardId, 5, 12, ticketId);
            verify(ticketRepository, never()).shiftDisplayOrderUp(any(), anyInt(), anyInt(), any());
            verify(ticketHelper).moveTickets(
                    List.of(ticket), null, null, TicketRelocationAction.MOVE_TO_SPRINT, null, sprint, null, boardId);
        }

        @Test
        void moveTicket_nullOrder_keepsOrderWithoutShifting() {
            // Arrange
            ticket.setDisplayOrder(7);
            Backlog backlog = backlogOnBoard();

            // Act
            ticketServiceImpl.moveTicket(user, organizationId, boardId, ticketId, new TicketMoveRequest(null, backlog.getId(), null, null, null));

            // Assert
            assertThat(ticket.getDisplayOrder()).isEqualTo(7);
            verify(ticketRepository, never()).shiftDisplayOrderUp(any(), anyInt(), anyInt(), any());
            verify(ticketRepository, never()).shiftDisplayOrderDown(any(), anyInt(), anyInt(), any());
            verify(entityManager, never()).clear();
            verify(ticketHelper).moveTickets(
                    List.of(ticket), null, null, TicketRelocationAction.MOVE_TO_BACKLOG, null, null, backlog, boardId);
        }

        @Test
        void moveTicket_orderEqualToCurrent_movesWithoutShiftingOrRejecting() {
            // A client with a stale list may send the ticket's own order; the move still succeeds.

            // Arrange
            ticket.setDisplayOrder(7);
            Backlog backlog = backlogOnBoard();

            // Act
            ticketServiceImpl.moveTicket(user, organizationId, boardId, ticketId, new TicketMoveRequest(null, backlog.getId(), 7, null, null));

            // Assert
            assertThat(ticket.getDisplayOrder()).isEqualTo(7);
            verify(ticketValidator, never()).ensureTicketOrderIsCorrect(anyInt(), anyInt());
            verify(ticketRepository, never()).shiftDisplayOrderUp(any(), anyInt(), anyInt(), any());
            verify(ticketRepository, never()).shiftDisplayOrderDown(any(), anyInt(), anyInt(), any());
            verify(ticketHelper).moveTickets(
                    List.of(ticket), null, null, TicketRelocationAction.MOVE_TO_BACKLOG, null, null, backlog, boardId);
        }

        private Backlog backlogOnBoard() {
            Backlog backlog = Backlog.builder().board(board).build();
            backlog.setId(UUID.randomUUID());
            when(backlogValidator.ensureBacklogExistsByBoard(backlog.getId(), boardId)).thenReturn(backlog);
            return backlog;
        }

        // Records the ticket's order when the relocation runs, which proves the order is only set
        // after the relocation has validated and moved the ticket.
        private AtomicReference<Integer> captureOrderAtRelocation() {
            AtomicReference<Integer> orderAtRelocation = new AtomicReference<>();
            doAnswer(invocation -> {
                List<Ticket> relocated = invocation.getArgument(0);
                orderAtRelocation.set(relocated.get(0).getDisplayOrder());
                return null;
            }).when(ticketHelper).moveTickets(
                    any(), any(), any(), any(TicketRelocationAction.class), any(), any(), any(), eq(boardId));
            return orderAtRelocation;
        }
    }

    @Nested
    class MilestoneAttachment {

        private UUID boardId;
        private UUID ticketId;
        private User user;
        private Board board;
        private Ticket ticket;

        @BeforeEach
        void setUp() {
            boardId = UUID.randomUUID();
            ticketId = UUID.randomUUID();
            user = User.builder().build();
            user.setId(UUID.randomUUID());
            board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);
            ticket = Ticket.builder().title("T").key("B-1").type(TicketType.FEATURE)
                    .status(TicketStatus.TODO).board(board).createdBy(user).build();
            ticket.setId(ticketId);

            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER)).thenReturn(board);
            when(ticketValidator.ensureTicketExists(boardId, ticketId)).thenReturn(ticket);
            when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));
        }

        private TicketUpdateRequest milestoneRequest(UUID milestoneId) {
            return TicketUpdateRequestBuilder.resending(ticket).milestoneId(milestoneId).build();
        }

        @Test
        void updateTicket_milestoneId_resolvesOnMemberBoardsAndChecksRelation() {
            // Arrange
            UUID milestoneId = UUID.randomUUID();
            Milestone milestone = Milestone.builder().name("M1").board(board).build();
            milestone.setId(milestoneId);
            List<UUID> memberBoardIds = List.of(boardId);

            when(boardMemberQueryService.getMemberBoardIds(user.getId(), organizationId)).thenReturn(memberBoardIds);
            when(milestoneValidator.ensureMilestoneExistsOnBoards(milestoneId, memberBoardIds)).thenReturn(milestone);

            // Act
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId, milestoneRequest(milestoneId));

            // Assert
            verify(milestoneValidator).ensureMilestoneLinkableToBoard(milestone, board);
            assertThat(ticket.getMilestone()).isEqualTo(milestone);
        }

        @Test
        void updateTicket_milestoneSentAsNull_clearsMilestone() {
            // Arrange
            Milestone existing = Milestone.builder().name("M0").board(board).build();
            existing.setId(UUID.randomUUID());
            ticket.setMilestone(existing);

            // Act
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId, milestoneRequest(null));

            // Assert
            assertThat(ticket.getMilestone()).isNull();
            verify(milestoneValidator, never()).ensureMilestoneExistsOnBoards(any(), any());
        }

        @Test
        void updateTicket_storedMilestoneSentBack_keepsMilestoneWithoutChecks() {
            // Arrange
            Milestone existing = Milestone.builder().name("M0").board(board).build();
            existing.setId(UUID.randomUUID());
            ticket.setMilestone(existing);

            // Act
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId,
                    milestoneRequest(existing.getId()));

            // Assert
            assertThat(ticket.getMilestone()).isEqualTo(existing);
            verify(milestoneValidator, never()).ensureMilestoneExistsOnBoards(any(), any());
        }
    }

    @Nested
    class ParentAssignment {

        private UUID boardId;
        private UUID ticketId;
        private User user;
        private Board board;
        private Sprint sprint;
        private Ticket parentTicket;
        private Ticket ticket;

        @BeforeEach
        void setUp() {
            boardId = UUID.randomUUID();
            ticketId = UUID.randomUUID();
            user = User.builder().build();
            user.setId(UUID.randomUUID());
            board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);
            sprint = Sprint.builder().name("Sprint").build();
            sprint.setId(UUID.randomUUID());
            parentTicket = Ticket.builder().title("P").key("B-1").type(TicketType.FEATURE)
                    .status(TicketStatus.IN_PROGRESS).board(board).sprint(sprint).createdBy(user).build();
            parentTicket.setId(UUID.randomUUID());
            ticket = Ticket.builder().title("S").key("B-2").type(TicketType.FEATURE)
                    .status(TicketStatus.IN_PROGRESS).board(board).sprint(sprint)
                    .parentTicket(parentTicket).createdBy(user).build();
            ticket.setId(ticketId);

            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER)).thenReturn(board);
            when(ticketValidator.ensureTicketExists(boardId, ticketId)).thenReturn(ticket);
            when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));
        }

        private TicketUpdateRequest parentRequest(UUID parentTicketId) {
            return TicketUpdateRequestBuilder.resending(ticket).parentTicketId(parentTicketId).build();
        }

        // Stands in for TicketHelper.unparent, whose placement rule TicketHelperUnitTest covers.
        private void unparentInto(Sprint targetSprint, Backlog targetBacklog) {
            doAnswer(invocation -> {
                ticket.setParentTicket(null);
                ticket.setSprint(targetSprint);
                ticket.setBacklog(targetBacklog);
                return null;
            }).when(ticketHelper).unparent(ticket);
        }

        @Test
        void updateTicket_parentSentAsNull_unparentsTheTicket() {
            // Arrange: a null parent clears the stored one.
            unparentInto(sprint, null);

            // Act
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId, parentRequest(null));

            // Assert
            verify(ticketHelper).unparent(ticket);
            verify(ticketHelper, never()).assignParent(any(Ticket.class), any(Ticket.class));
            verify(ticketRepository).save(ticket);
        }

        @Test
        void updateTicket_storedParentSentBack_keepsParent() {
            // Act: a full update that sends the stored parent back.
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId,
                    parentRequest(parentTicket.getId()));

            // Assert
            assertThat(ticket.getParentTicket()).isEqualTo(parentTicket);
            assertThat(ticket.getSprint()).isEqualTo(sprint);
            verify(ticketHelper, never()).unparent(any(Ticket.class));
            verify(ticketHelper, never()).assignParent(any(Ticket.class), any(Ticket.class));
            verify(ticketRepository).save(ticket);
        }

        @Test
        void updateTicket_clearParentIntoSprint_keepsStatus() {
            // Arrange
            unparentInto(sprint, null);

            // Act
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId, parentRequest(null));

            // Assert
            assertThat(ticket.getParentTicket()).isNull();
            assertThat(ticket.getSprint()).isEqualTo(sprint);
            assertThat(ticket.getStatus()).isEqualTo(TicketStatus.IN_PROGRESS);
            verify(ticketRepository).save(ticket);
        }

        @Test
        void updateTicket_clearParentIntoBacklog_resetsStatusToTodo() {
            // A backlog ticket is always TODO, so the progress recorded on a backlog sub-ticket
            // does not survive it becoming a top-level backlog ticket.

            // Arrange
            Backlog backlog = Backlog.builder().board(board).build();
            backlog.setId(UUID.randomUUID());
            unparentInto(null, backlog);

            // Act
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId, parentRequest(null));

            // Assert
            assertThat(ticket.getParentTicket()).isNull();
            assertThat(ticket.getBacklog()).isEqualTo(backlog);
            assertThat(ticket.getStatus()).isEqualTo(TicketStatus.TODO);
            verify(ticketRepository).save(ticket);
        }

        @Test
        void updateTicket_newParentTicketId_assignsParentWithItsPlacement() {
            // Arrange
            Ticket newParent = Ticket.builder().title("N").key("B-3").type(TicketType.FEATURE)
                    .status(TicketStatus.TODO).board(board).sprint(sprint).createdBy(user).build();
            newParent.setId(UUID.randomUUID());
            when(ticketValidator.ensureTicketExists(boardId, newParent.getId())).thenReturn(newParent);

            // Act
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId, parentRequest(newParent.getId()));

            // Assert
            verify(ticketHelper).assignParent(ticket, newParent);
            verify(ticketHelper, never()).unparent(any(Ticket.class));
            verify(ticketRepository).save(ticket);
        }

        @Test
        void createTicket_subTicketWithRequestedBacklog_takesParentSprintOnly() {
            // A sub-ticket is placed where its parent is, so a backlog sent with the request is
            // dropped instead of leaving the new ticket in a sprint and a backlog at once.

            // Arrange: the new ticket's parent is the sprint ticket from setUp.
            UUID requestedBacklogId = UUID.randomUUID();
            Ticket mapped = Ticket.builder().title("N").type(TicketType.FEATURE)
                    .priority(TicketPriority.MEDIUM).status(TicketStatus.IN_PROGRESS).build();
            TicketCreateRequest request = new TicketCreateRequest(
                    "N", null, TicketType.FEATURE, TicketPriority.MEDIUM, TicketStatus.IN_PROGRESS,
                    null, null, null, null, null,
                    null, requestedBacklogId, ticketId, null, null,
                    null, null, null,
                    null, null, null, null, null);
            when(ticketMapper.toEntity(request)).thenReturn(mapped);
            when(sprintValidator.ensureSprintExistsInOrganization(organizationId, sprint.getId())).thenReturn(sprint);

            // Act
            ticketServiceImpl.createTicket(user, organizationId, boardId, request);

            // Assert
            assertThat(mapped.getParentTicket()).isEqualTo(ticket);
            assertThat(mapped.getSprint()).isEqualTo(sprint);
            assertThat(mapped.getBacklog()).isNull();
            assertThat(mapped.getStatus()).isEqualTo(TicketStatus.IN_PROGRESS);
            verify(ticketValidator).ensureTicketHasCorrectPlacement(sprint.getId(), null);
            verify(backlogValidator, never()).ensureBacklogExistsByBoard(any(UUID.class), any(UUID.class));
        }
    }

    @Nested
    class OrganizationScopedReferences {

        private User user;
        private Board board;
        private UUID boardId;
        private UUID ticketId;
        private Ticket ticket;
        private UUID backlogId;

        @BeforeEach
        void setUpFixtures() {
            boardId = UUID.randomUUID();
            ticketId = UUID.randomUUID();
            backlogId = UUID.randomUUID();
            user = User.builder().build();
            user.setId(UUID.randomUUID());
            board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);
            board.setOrganizationId(organizationId);
            ticket = Ticket.builder().title("T").key("B-1").type(TicketType.FEATURE)
                    .status(TicketStatus.TODO).board(board).createdBy(user).build();
            ticket.setId(ticketId);
            lenient().when(boardAccessService.verifyBoardAccess(
                    organizationId, boardId, user.getId(), BoardMemberRole.MEMBER)).thenReturn(board);
        }

        private TicketCreateRequest createRequest(UUID sprintId, UUID projectId,
                                                  List<UUID> assigneeIds, List<UUID> reviewerIds,
                                                  List<UUID> labelIds) {
            return new TicketCreateRequest(
                    "T", null, TicketType.FEATURE, TicketPriority.MEDIUM, TicketStatus.TODO,
                    null, null, null, null, null,
                    sprintId, sprintId == null ? backlogId : null, null, projectId, null,
                    null, null, null,
                    assigneeIds, reviewerIds, labelIds, null, null);
        }

        // A null argument leaves that field as the ticket stores it, as a client that resends what it read.
        private TicketUpdateRequest updateRequest(UUID projectId, List<UUID> assigneeIds, List<UUID> reviewerIds,
                                                  List<UUID> labelIds) {
            TicketUpdateRequestBuilder builder = TicketUpdateRequestBuilder.resending(ticket);
            if (projectId != null) {
                builder.projectId(projectId);
            }
            if (assigneeIds != null) {
                builder.assigneeIds(assigneeIds);
            }
            if (reviewerIds != null) {
                builder.reviewerIds(reviewerIds);
            }
            if (labelIds != null) {
                builder.labelIds(labelIds);
            }
            return builder.build();
        }

        private void givenMappedTicketAndBacklog(TicketCreateRequest request) {
            Ticket mapped = Ticket.builder().title("T").type(TicketType.FEATURE).priority(TicketPriority.MEDIUM)
                    .status(TicketStatus.TODO).build();
            when(ticketMapper.toEntity(request)).thenReturn(mapped);
            if (request.sprintId() == null) {
                Backlog backlog = Backlog.builder().board(board).build();
                backlog.setId(backlogId);
                lenient().when(backlogValidator.ensureBacklogExistsByBoard(backlogId, boardId)).thenReturn(backlog);
            }
            lenient().when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));
        }

        private NotFoundException notFound(ExceptionDomainKazanError error) {
            return new NotFoundException(error);
        }

        private ConflictException notOrganizationMember() {
            return new ConflictException(ExceptionDomainKazanError.STA_BOARD_MEMBER_NOT_IN_ORGANIZATION);
        }

        private ValidationException withoutKazan() {
            return new ValidationException(ExceptionDomainAccessError.VAL_MEMBER_WITHOUT_APP_ACCESS);
        }

        @Test
        void createTicket_sprintOfAnotherOrganization_throwsNotFoundAndSavesNothing() {
            // Arrange
            UUID sprintId = UUID.randomUUID();
            TicketCreateRequest request = createRequest(sprintId, null, null, null, null);
            givenMappedTicketAndBacklog(request);
            when(sprintValidator.ensureSprintExistsInOrganization(organizationId, sprintId))
                    .thenThrow(notFound(ExceptionDomainKazanError.NOT_SPRINT_FOUND));

            // Act & Assert
            assertThatThrownBy(() -> ticketServiceImpl.createTicket(user, organizationId, boardId, request))
                    .isInstanceOf(NotFoundException.class);
            verify(sprintService, never()).linkSprintToBoardIfNeeded(any(Sprint.class), any(Board.class));
            verify(ticketRepository, never()).save(any(Ticket.class));
        }

        @Test
        void moveTicket_sprintOfAnotherOrganization_throwsNotFoundAndMovesNothing() {
            // Arrange
            UUID sprintId = UUID.randomUUID();
            when(ticketValidator.ensureTicketExists(boardId, ticketId)).thenReturn(ticket);
            when(sprintValidator.ensureSprintExistsInOrganization(organizationId, sprintId))
                    .thenThrow(notFound(ExceptionDomainKazanError.NOT_SPRINT_FOUND));

            // Act & Assert
            assertThatThrownBy(() -> ticketServiceImpl.moveTicket(user, organizationId, boardId, ticketId,
                    new TicketMoveRequest(sprintId, null, null, null, null)))
                    .isInstanceOf(NotFoundException.class);
            verify(ticketHelper, never()).moveTickets(any(), any(), any(), any(), any(), any(), any(), any());
            verify(sprintService, never()).linkSprintToBoardIfNeeded(any(Sprint.class), any(Board.class));
        }

        @Test
        void createTicket_projectOnBoardOfAnotherOrganization_throwsNotFoundProject() {
            // Arrange
            UUID projectId = UUID.randomUUID();
            TicketCreateRequest request = createRequest(null, projectId, null, null, null);
            givenMappedTicketAndBacklog(request);
            when(projectValidator.ensureProjectInOrganization(organizationId, projectId))
                    .thenThrow(notFound(ExceptionDomainKazanError.NOT_PROJECT_FOUND));

            // Act & Assert
            assertThatThrownBy(() -> ticketServiceImpl.createTicket(user, organizationId, boardId, request))
                    .isInstanceOf(NotFoundException.class);
            verify(ticketRepository, never()).save(any(Ticket.class));
        }

        @Test
        void createTicket_labelOnBoardOfAnotherOrganization_throwsNotFoundLabel() {
            // Arrange
            UUID labelId = UUID.randomUUID();
            TicketCreateRequest request = createRequest(null, null, null, null, List.of(labelId));
            givenMappedTicketAndBacklog(request);
            when(labelValidator.ensureLabelInOrganization(organizationId, labelId))
                    .thenThrow(notFound(ExceptionDomainKazanError.NOT_LABEL_FOUND));

            // Act & Assert
            assertThatThrownBy(() -> ticketServiceImpl.createTicket(user, organizationId, boardId, request))
                    .isInstanceOf(NotFoundException.class);
        }

        @Test
        void createTicket_projectAndLabelOfAnotherBoardInSameOrganization_areAccepted() {
            // Arrange
            UUID projectId = UUID.randomUUID();
            UUID labelId = UUID.randomUUID();
            Project project = Project.builder().build();
            project.setId(projectId);
            Label label = Label.builder().name("Bug").build();
            label.setId(labelId);
            TicketCreateRequest request = createRequest(null, projectId, null, null, List.of(labelId));
            givenMappedTicketAndBacklog(request);
            when(projectValidator.ensureProjectInOrganization(organizationId, projectId)).thenReturn(project);
            when(labelValidator.ensureLabelInOrganization(organizationId, labelId)).thenReturn(label);

            // Act
            ticketServiceImpl.createTicket(user, organizationId, boardId, request);

            // Assert
            ArgumentCaptor<Ticket> saved = ArgumentCaptor.forClass(Ticket.class);
            verify(ticketRepository, atLeastOnce()).save(saved.capture());
            assertThat(saved.getValue().getProject()).isEqualTo(project);
            assertThat(saved.getValue().getTicketLabels()).hasSize(1);
        }

        @Test
        void createTicket_assigneeNotActiveMember_throwsConflictAndSavesNothing() {
            // Arrange
            UUID assigneeId = UUID.randomUUID();
            TicketCreateRequest request = createRequest(null, null, List.of(assigneeId), null, null);
            givenMappedTicketAndBacklog(request);
            doThrow(notOrganizationMember()).when(boardValidator).ensureUserIsOrganizationMember(organizationId, assigneeId);

            // Act & Assert
            ConflictException exception = assertThrows(ConflictException.class,
                    () -> ticketServiceImpl.createTicket(user, organizationId, boardId, request));
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainKazanError.STA_BOARD_MEMBER_NOT_IN_ORGANIZATION.getCode());
            verify(userQueryService, never()).getUserEntityById(any(UUID.class));
        }

        @Test
        void createTicket_reviewerNotActiveMember_throwsConflict() {
            // Arrange
            UUID reviewerId = UUID.randomUUID();
            TicketCreateRequest request = createRequest(null, null, null, List.of(reviewerId), null);
            givenMappedTicketAndBacklog(request);
            doThrow(notOrganizationMember()).when(boardValidator).ensureUserIsOrganizationMember(organizationId, reviewerId);

            // Act & Assert
            assertThatThrownBy(() -> ticketServiceImpl.createTicket(user, organizationId, boardId, request))
                    .isInstanceOf(ConflictException.class);
            verify(userQueryService, never()).getUserEntityById(any(UUID.class));
        }

        @Test
        void createTicket_withAssigneesAndReviewers_addsThemBeforeTheSave() {
            // Arrange: the save is the persist that cascades to the children and sets their ids,
            // so a child added after it reaches the response without an id.
            UUID assigneeId = UUID.randomUUID();
            UUID reviewerId = UUID.randomUUID();
            TicketCreateRequest request = createRequest(null, null, List.of(assigneeId), List.of(reviewerId), null);
            givenMappedTicketAndBacklog(request);
            when(userQueryService.getUserEntityById(any(UUID.class))).thenReturn(User.builder().build());
            AtomicReference<List<TicketAssignee>> assigneesAtSave = new AtomicReference<>();
            AtomicReference<List<TicketReviewer>> reviewersAtSave = new AtomicReference<>();
            when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> {
                Ticket saved = invocation.getArgument(0);
                assigneesAtSave.set(List.copyOf(saved.getAssignees()));
                reviewersAtSave.set(List.copyOf(saved.getReviewers()));
                return saved;
            });

            // Act
            ticketServiceImpl.createTicket(user, organizationId, boardId, request);

            // Assert
            assertThat(assigneesAtSave.get()).hasSize(1);
            assertThat(reviewersAtSave.get()).hasSize(1);
        }

        @Test
        void updateTicket_projectOnBoardOfAnotherOrganization_throwsNotFoundProject() {
            // Arrange
            UUID projectId = UUID.randomUUID();
            when(ticketValidator.ensureTicketExists(boardId, ticketId)).thenReturn(ticket);
            when(projectValidator.ensureProjectInOrganization(organizationId, projectId))
                    .thenThrow(notFound(ExceptionDomainKazanError.NOT_PROJECT_FOUND));

            // Act & Assert
            assertThatThrownBy(() -> ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId,
                    updateRequest(projectId, null, null, null)))
                    .isInstanceOf(NotFoundException.class);
        }

        @Test
        void updateTicket_labelOnBoardOfAnotherOrganization_throwsNotFoundLabel() {
            // Arrange
            UUID labelId = UUID.randomUUID();
            when(ticketValidator.ensureTicketExists(boardId, ticketId)).thenReturn(ticket);
            when(labelValidator.ensureLabelInOrganization(organizationId, labelId))
                    .thenThrow(notFound(ExceptionDomainKazanError.NOT_LABEL_FOUND));

            // Act & Assert
            assertThatThrownBy(() -> ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId,
                    updateRequest(null, null, null, List.of(labelId))))
                    .isInstanceOf(NotFoundException.class);
        }

        @Test
        void updateTicket_newlyAddedNonMemberAssignee_throwsConflict() {
            // Arrange
            UUID assigneeId = UUID.randomUUID();
            when(ticketValidator.ensureTicketExists(boardId, ticketId)).thenReturn(ticket);
            doThrow(notOrganizationMember()).when(boardValidator).ensureUserIsOrganizationMember(organizationId, assigneeId);

            // Act & Assert
            assertThatThrownBy(() -> ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId,
                    updateRequest(null, List.of(assigneeId), null, null)))
                    .isInstanceOf(ConflictException.class);
        }

        @Test
        void updateTicket_newlyAddedNonMemberReviewer_throwsConflict() {
            // Arrange
            UUID reviewerId = UUID.randomUUID();
            when(ticketValidator.ensureTicketExists(boardId, ticketId)).thenReturn(ticket);
            doThrow(notOrganizationMember()).when(boardValidator).ensureUserIsOrganizationMember(organizationId, reviewerId);

            // Act & Assert
            assertThatThrownBy(() -> ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId,
                    updateRequest(null, null, List.of(reviewerId), null)))
                    .isInstanceOf(ConflictException.class);
        }

        @Test
        void updateTicket_assigneeAndReviewerAlreadyOnTicket_areKeptWithoutMembershipCheck() {
            // Arrange: both users have left the organization but stay on the ticket
            User departedAssignee = User.builder().build();
            departedAssignee.setId(UUID.randomUUID());
            User departedReviewer = User.builder().build();
            departedReviewer.setId(UUID.randomUUID());
            ticket.getAssignees().add(TicketAssignee.builder().ticket(ticket).user(departedAssignee).build());
            ticket.getReviewers().add(TicketReviewer.builder().ticket(ticket).user(departedReviewer).build());
            when(ticketValidator.ensureTicketExists(boardId, ticketId)).thenReturn(ticket);
            when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

            // Act
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId, updateRequest(
                    null, List.of(departedAssignee.getId()), List.of(departedReviewer.getId()), null));

            // Assert
            verify(boardValidator, never()).ensureUserIsOrganizationMember(any(UUID.class), any(UUID.class));
            verify(appAccessValidator, times(2)).ensureUsersHaveAppAccess(organizationId, App.KAZAN, List.of());
            assertThat(ticket.getAssignees()).hasSize(1);
            assertThat(ticket.getReviewers()).hasSize(1);
        }

        @Test
        void createTicket_assigneeWithoutKazan_throwsMemberWithoutAppAccessAndAttachesNobody() {
            // Arrange
            UUID assigneeId = UUID.randomUUID();
            TicketCreateRequest request = createRequest(null, null, List.of(assigneeId), null, null);
            givenMappedTicketAndBacklog(request);
            doThrow(withoutKazan()).when(appAccessValidator)
                    .ensureUsersHaveAppAccess(organizationId, App.KAZAN, List.of(assigneeId));

            // Act & Assert
            assertThatThrownBy(() -> ticketServiceImpl.createTicket(user, organizationId, boardId, request))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("APP_VAL_002"));
            verify(userQueryService, never()).getUserEntityById(any(UUID.class));
        }

        @Test
        void createTicket_reviewerWithoutKazan_throwsMemberWithoutAppAccess() {
            // Arrange
            UUID reviewerId = UUID.randomUUID();
            TicketCreateRequest request = createRequest(null, null, null, List.of(reviewerId), null);
            givenMappedTicketAndBacklog(request);
            doThrow(withoutKazan()).when(appAccessValidator)
                    .ensureUsersHaveAppAccess(organizationId, App.KAZAN, List.of(reviewerId));

            // Act & Assert
            assertThatThrownBy(() -> ticketServiceImpl.createTicket(user, organizationId, boardId, request))
                    .isInstanceOf(ValidationException.class);
            verify(userQueryService, never()).getUserEntityById(any(UUID.class));
        }

        @Test
        void updateTicket_onlyNewlyAddedUsersAreCheckedForKazan() {
            // Arrange: the kept assignee lost Kazan and stays; only the added users are checked
            User keptAssignee = User.builder().build();
            keptAssignee.setId(UUID.randomUUID());
            User addedAssignee = User.builder().build();
            addedAssignee.setId(UUID.randomUUID());
            User addedReviewer = User.builder().build();
            addedReviewer.setId(UUID.randomUUID());
            ticket.getAssignees().add(TicketAssignee.builder().ticket(ticket).user(keptAssignee).build());
            when(ticketValidator.ensureTicketExists(boardId, ticketId)).thenReturn(ticket);
            // The assignee check runs first with other arguments, so this stubbing is lenient.
            lenient().doThrow(withoutKazan()).when(appAccessValidator)
                    .ensureUsersHaveAppAccess(organizationId, App.KAZAN, List.of(addedReviewer.getId()));
            lenient().when(userQueryService.getUserEntityById(keptAssignee.getId())).thenReturn(keptAssignee);
            lenient().when(userQueryService.getUserEntityById(addedAssignee.getId())).thenReturn(addedAssignee);

            // Act & Assert
            assertThatThrownBy(() -> ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId,
                    updateRequest(null, List.of(keptAssignee.getId(), addedAssignee.getId()),
                            List.of(addedReviewer.getId()), null)))
                    .isInstanceOf(ValidationException.class);
            verify(appAccessValidator).ensureUsersHaveAppAccess(organizationId, App.KAZAN,
                    List.of(addedAssignee.getId()));
        }
    }

    @Nested
    @DisplayName("Updating a ticket")
    class UpdateTicket {

        @Test
        @DisplayName("An update is saved and flushed before the answer is built, so the answer carries the raised version")
        void ticketUpdated_flushesBeforeTheAnswer() {
            // Arrange: a stored feature ticket and a full update that sends it back unchanged.
            UUID boardId = UUID.randomUUID();
            User user = User.builder().build();
            user.setId(UUID.randomUUID());
            Board board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);
            Ticket ticket = Ticket.builder().title("T").key("B-1").type(TicketType.FEATURE)
                    .status(TicketStatus.TODO).board(board).createdBy(user).build();
            ticket.setId(UUID.randomUUID());
            TicketUpdateRequest request = TicketUpdateRequestBuilder.resending(ticket).build();
            when(ticketValidator.ensureTicketExists(boardId, ticket.getId())).thenReturn(ticket);
            when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

            // Act
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticket.getId(), request);

            // Assert: the flush that raises the version runs after the save and before the answer is mapped.
            InOrder order = inOrder(ticketRepository, ticketQueryService);
            order.verify(ticketRepository).save(ticket);
            order.verify(ticketRepository).flush();
            order.verify(ticketQueryService).toDetailResponse(eq(ticket), any());
        }

        @Test
        @DisplayName("An update syncs the mentions of the unsigned description, saved by the person who updates")
        void descriptionChanged_syncsTheUnsignedText() {
            // Arrange: the new description comes back from the editor with a signed image URL.
            User user = aUser();
            UUID boardId = UUID.randomUUID();
            Ticket ticket = aStoredSprintTicket(boardId, user, "Old");
            TicketUpdateRequest request = TicketUpdateRequestBuilder.resending(ticket).description("signed").build();
            when(blobUrlRewriter.stripHtmlBlobUrlSignatures("signed")).thenReturn("unsigned");

            // Act: the user saves the new description.
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticket.getId(), request);

            // Assert: the sync carries the stored text, not the signed one.
            verify(mentionService).syncMentions(aDescriptionSync(ticket.getId(), user, "unsigned"));
        }

        @Test
        @DisplayName("Clearing the description syncs no text, so its mentions are removed")
        void descriptionCleared_syncsNoText() {
            // Arrange: a ticket with a description, and an update that clears it.
            User user = aUser();
            UUID boardId = UUID.randomUUID();
            Ticket ticket = aStoredSprintTicket(boardId, user, "Old");
            TicketUpdateRequest request = TicketUpdateRequestBuilder.resending(ticket).description(null).build();

            // Act: the user saves the ticket without a description.
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticket.getId(), request);

            // Assert: the sync carries no text.
            verify(mentionService).syncMentions(aDescriptionSync(ticket.getId(), user, null));
        }

        @Test
        @DisplayName("The mentions are synced after the save is flushed and before the ticket is announced as done")
        void ticketDone_syncsAfterTheFlushAndBeforeTheDoneEvent() {
            // Arrange: a ticket in progress, and an update that sets it to done.
            User user = aUser();
            UUID boardId = UUID.randomUUID();
            Ticket ticket = aStoredSprintTicket(boardId, user, "Text");
            TicketUpdateRequest request = TicketUpdateRequestBuilder.resending(ticket).status(TicketStatus.DONE).build();

            // Act: the user sets the ticket to done.
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticket.getId(), request);

            // Assert: the flush comes first, then the sync, then the done event.
            InOrder order = inOrder(ticketRepository, mentionService, applicationEventPublisher);
            order.verify(ticketRepository).flush();
            order.verify(mentionService).syncMentions(aDescriptionSync(ticket.getId(), user, "Text"));
            order.verify(applicationEventPublisher)
                    .publishEvent(new TicketMovedToDoneEvent(organizationId, ticket.getId(), user.getId()));
        }

        @Test
        @DisplayName("A refused update syncs no mentions")
        void updateRefused_syncsNothing() {
            // Arrange: the ticket changed since the client read it.
            User user = aUser();
            UUID boardId = UUID.randomUUID();
            Ticket ticket = aStoredSprintTicket(boardId, user, "Text");
            TicketUpdateRequest request = TicketUpdateRequestBuilder.resending(ticket).description("New").build();
            doThrow(new ConflictException(ExceptionDomainKazanError.STA_TICKET_VERSION_OUTDATED))
                    .when(ticketValidator).ensureVersion(ticket, request.version());

            // Act and Assert: the update is refused and no sync is asked for.
            assertThatThrownBy(() -> ticketServiceImpl.updateTicket(user, organizationId, boardId, ticket.getId(),
                    request)).isInstanceOf(ConflictException.class);
            verifyNoInteractions(mentionService);
        }
    }

    @Nested
    class UpdateOrder {

        @Test
        @DisplayName("An order change is saved and flushed before the answer is built, so the answer carries the raised version")
        void orderChanged_flushesBeforeTheAnswer() {
            // Arrange
            UUID boardId = UUID.randomUUID();
            User user = User.builder().build();
            user.setId(UUID.randomUUID());
            Ticket subTicket = subTicket(boardId, 55);
            TicketOrderUpdateRequest request = new TicketOrderUpdateRequest(53);
            when(ticketValidator.ensureTicketExists(boardId, subTicket.getId())).thenReturn(subTicket);
            when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

            // Act
            ticketServiceImpl.updateOrder(user, organizationId, boardId, subTicket.getId(), request);

            // Assert: the flush that raises the version runs after the save and before the answer is mapped.
            InOrder order = inOrder(ticketRepository, ticketQueryService);
            order.verify(ticketRepository).save(subTicket);
            order.verify(ticketRepository).flush();
            order.verify(ticketQueryService).toDetailResponse(eq(subTicket), any());
        }

        @Test
        void subTicketMovedBeforeSibling_shiftsRangeUpAndStoresNewOrder() {
            // Arrange
            UUID boardId = UUID.randomUUID();
            User user = User.builder().build();
            user.setId(UUID.randomUUID());
            Ticket subTicket = subTicket(boardId, 55);
            TicketOrderUpdateRequest request = new TicketOrderUpdateRequest(53);

            when(ticketValidator.ensureTicketExists(boardId, subTicket.getId())).thenReturn(subTicket);
            when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

            // Act
            ticketServiceImpl.updateOrder(user, organizationId, boardId, subTicket.getId(), request);

            // Assert
            assertThat(subTicket.getDisplayOrder()).isEqualTo(53);
            verify(boardAccessService).verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER);
            verify(ticketRepository).shiftDisplayOrderUp(boardId, 53, 55, subTicket.getId());
            verify(ticketRepository, never()).shiftDisplayOrderDown(any(), anyInt(), anyInt(), any());
            verify(ticketRepository).save(subTicket);
            verify(ticketQueryService).toDetailResponse(eq(subTicket), any());
        }

        @Test
        void subTicketMovedAfterSibling_shiftsRangeDownAndStoresNewOrder() {
            // Arrange
            UUID boardId = UUID.randomUUID();
            User user = User.builder().build();
            user.setId(UUID.randomUUID());
            Ticket subTicket = subTicket(boardId, 53);
            TicketOrderUpdateRequest request = new TicketOrderUpdateRequest(55);

            when(ticketValidator.ensureTicketExists(boardId, subTicket.getId())).thenReturn(subTicket);
            when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

            // Act
            ticketServiceImpl.updateOrder(user, organizationId, boardId, subTicket.getId(), request);

            // Assert
            assertThat(subTicket.getDisplayOrder()).isEqualTo(55);
            verify(ticketRepository).shiftDisplayOrderDown(boardId, 53, 55, subTicket.getId());
            verify(ticketRepository, never()).shiftDisplayOrderUp(any(), anyInt(), anyInt(), any());
            verify(ticketRepository).save(subTicket);
        }

        @Test
        void subTicketDroppedOnSameOrder_throwsValidationExceptionWithoutShifting() {
            // Arrange
            UUID boardId = UUID.randomUUID();
            User user = User.builder().build();
            user.setId(UUID.randomUUID());
            Ticket subTicket = subTicket(boardId, 54);
            TicketOrderUpdateRequest request = new TicketOrderUpdateRequest(54);

            when(ticketValidator.ensureTicketExists(boardId, subTicket.getId())).thenReturn(subTicket);
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_TICKET_ORDER, Map.of()))
                    .when(ticketValidator).ensureTicketOrderIsCorrect(54, 54);

            // Act + Assert
            assertThrows(ValidationException.class,
                    () -> ticketServiceImpl.updateOrder(user, organizationId, boardId, subTicket.getId(), request));
            assertThat(subTicket.getDisplayOrder()).isEqualTo(54);
            verify(ticketRepository, never()).shiftDisplayOrderUp(any(), anyInt(), anyInt(), any());
            verify(ticketRepository, never()).shiftDisplayOrderDown(any(), anyInt(), anyInt(), any());
            verify(ticketRepository, never()).save(any(Ticket.class));
        }

        private Ticket subTicket(UUID boardId, int displayOrder) {
            Board board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);

            Ticket parent = Ticket.builder()
                    .title("Parent").key("B-52").type(TicketType.FEATURE)
                    .board(board).displayOrder(52)
                    .build();
            parent.setId(UUID.randomUUID());

            Ticket subTicket = Ticket.builder()
                    .title("Sub").key("B-" + displayOrder).type(TicketType.FEATURE)
                    .board(board).parentTicket(parent).displayOrder(displayOrder)
                    .build();
            subTicket.setId(UUID.randomUUID());
            return subTicket;
        }
    }

    @Nested
    @DisplayName("Linking a ticket to the control it implements")
    class ControlLink {

        private UUID boardId;
        private UUID ticketId;
        private User user;
        private Board board;
        private Ticket ticket;

        @BeforeEach
        void setUp() {
            boardId = UUID.randomUUID();
            ticketId = UUID.randomUUID();
            user = User.builder().build();
            user.setId(UUID.randomUUID());
            board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);
            ticket = Ticket.builder().title("T").key("B-1").type(TicketType.FEATURE)
                    .status(TicketStatus.TODO).board(board).createdBy(user).build();
            ticket.setId(ticketId);
            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER))
                    .thenReturn(board);
        }

        private TicketCreateRequest createRequest(UUID backlogId, UUID controlId) {
            return new TicketCreateRequest(
                    "T", null, TicketType.FEATURE, TicketPriority.MEDIUM, TicketStatus.TODO,
                    null, null, null, null, null,
                    null, backlogId, null, null, null,
                    controlId, null, null,
                    null, null, null, null, null);
        }

        private TicketUpdateRequest controlRequest(UUID controlId) {
            return TicketUpdateRequestBuilder.resending(ticket).controlId(controlId).build();
        }

        private void givenStoredTicket() {
            when(ticketValidator.ensureTicketExists(boardId, ticketId)).thenReturn(ticket);
            when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));
        }

        @Test
        @DisplayName("A new ticket with a control of the organization stores the control after the check")
        void createTicket_controlOfOrganization_isValidatedAndStored() {
            // Arrange
            UUID controlId = UUID.randomUUID();
            UUID backlogId = UUID.randomUUID();
            Backlog backlog = Backlog.builder().board(board).build();
            backlog.setId(backlogId);
            Ticket mapped = Ticket.builder().title("T").type(TicketType.FEATURE).priority(TicketPriority.MEDIUM)
                    .status(TicketStatus.TODO).build();
            TicketCreateRequest request = createRequest(backlogId, controlId);
            when(ticketMapper.toEntity(request)).thenReturn(mapped);
            when(backlogValidator.ensureBacklogExistsByBoard(backlogId, boardId)).thenReturn(backlog);
            when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

            // Act
            ticketServiceImpl.createTicket(user, organizationId, boardId, request);

            // Assert
            verify(ticketLinkValidator).ensureControlLinkable(organizationId, controlId);
            assertThat(mapped.getControlId()).isEqualTo(controlId);
        }

        @Test
        @DisplayName("A new ticket with a refused control is not saved")
        void createTicket_controlRefused_savesNothing() {
            // Arrange
            UUID controlId = UUID.randomUUID();
            UUID backlogId = UUID.randomUUID();
            Backlog backlog = Backlog.builder().board(board).build();
            backlog.setId(backlogId);
            Ticket mapped = Ticket.builder().title("T").type(TicketType.FEATURE).priority(TicketPriority.MEDIUM)
                    .status(TicketStatus.TODO).build();
            TicketCreateRequest request = createRequest(backlogId, controlId);
            when(ticketMapper.toEntity(request)).thenReturn(mapped);
            when(backlogValidator.ensureBacklogExistsByBoard(backlogId, boardId)).thenReturn(backlog);
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_TICKET_CONTROL_NOT_FOUND,
                    Map.of("controlId", controlId))).when(ticketLinkValidator)
                    .ensureControlLinkable(organizationId, controlId);

            // Act and Assert
            assertThatThrownBy(() -> ticketServiceImpl.createTicket(user, organizationId, boardId, request))
                    .isInstanceOf(ValidationException.class);
            verify(ticketRepository, never()).save(any(Ticket.class));
            assertThat(mapped.getControlId()).isNull();
        }

        @Test
        @DisplayName("An update that sends the stored control back keeps it without a check")
        void updateTicket_storedControlSentBack_keepsControl() {
            // Arrange
            UUID stored = UUID.randomUUID();
            ticket.setControlId(stored);
            givenStoredTicket();

            // Act
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId, controlRequest(stored));

            // Assert
            assertThat(ticket.getControlId()).isEqualTo(stored);
            verify(ticketLinkValidator, never()).ensureControlLinkable(any(), any());
        }

        @Test
        @DisplayName("An update with a new control replaces the stored control after the check")
        void updateTicket_newControl_replacesControl() {
            // Arrange
            UUID replacement = UUID.randomUUID();
            ticket.setControlId(UUID.randomUUID());
            givenStoredTicket();

            // Act
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId, controlRequest(replacement));

            // Assert
            verify(ticketLinkValidator).ensureControlLinkable(organizationId, replacement);
            assertThat(ticket.getControlId()).isEqualTo(replacement);
        }

        @Test
        @DisplayName("A control sent as null removes the stored control")
        void updateTicket_controlSentAsNull_clearsControl() {
            // Arrange
            ticket.setControlId(UUID.randomUUID());
            givenStoredTicket();

            // Act
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId,
                    controlRequest(null));

            // Assert
            assertThat(ticket.getControlId()).isNull();
            verify(ticketLinkValidator).ensureControlLinkable(organizationId, null);
        }

        @Test
        @DisplayName("A refused control leaves the stored control and saves nothing")
        void updateTicket_controlRefused_keepsStoredControl() {
            // Arrange
            UUID stored = UUID.randomUUID();
            UUID foreign = UUID.randomUUID();
            ticket.setControlId(stored);
            when(ticketValidator.ensureTicketExists(boardId, ticketId)).thenReturn(ticket);
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_TICKET_CONTROL_NOT_FOUND,
                    Map.of("controlId", foreign))).when(ticketLinkValidator)
                    .ensureControlLinkable(organizationId, foreign);

            // Act and Assert
            assertThatThrownBy(() -> ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId,
                    controlRequest(foreign))).isInstanceOf(ValidationException.class);
            assertThat(ticket.getControlId()).isEqualTo(stored);
            verify(ticketRepository, never()).save(any(Ticket.class));
        }
    }

    @Nested
    @DisplayName("Linking a ticket to the vulnerability it fixes")
    class VulnerabilityLink {

        private UUID boardId;
        private UUID ticketId;
        private User user;
        private Board board;
        private Ticket ticket;

        @BeforeEach
        void setUp() {
            boardId = UUID.randomUUID();
            ticketId = UUID.randomUUID();
            user = User.builder().build();
            user.setId(UUID.randomUUID());
            board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);
            ticket = Ticket.builder().title("T").key("B-1").type(TicketType.FEATURE)
                    .status(TicketStatus.TODO).board(board).createdBy(user).build();
            ticket.setId(ticketId);
            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER))
                    .thenReturn(board);
        }

        private TicketCreateRequest createRequest(UUID backlogId, UUID vulnerabilityId) {
            return new TicketCreateRequest(
                    "T", null, TicketType.FEATURE, TicketPriority.MEDIUM, TicketStatus.TODO,
                    null, null, null, null, null,
                    null, backlogId, null, null, null,
                    null, vulnerabilityId, null,
                    null, null, null, null, null);
        }

        private TicketUpdateRequest vulnerabilityRequest(UUID vulnerabilityId) {
            return TicketUpdateRequestBuilder.resending(ticket).vulnerabilityId(vulnerabilityId).build();
        }

        private Ticket givenNewTicket(TicketCreateRequest request, UUID backlogId) {
            Backlog backlog = Backlog.builder().board(board).build();
            backlog.setId(backlogId);
            Ticket mapped = Ticket.builder().title("T").type(TicketType.FEATURE).priority(TicketPriority.MEDIUM)
                    .status(TicketStatus.TODO).build();
            when(ticketMapper.toEntity(request)).thenReturn(mapped);
            when(backlogValidator.ensureBacklogExistsByBoard(backlogId, boardId)).thenReturn(backlog);
            return mapped;
        }

        private void givenStoredTicket() {
            when(ticketValidator.ensureTicketExists(boardId, ticketId)).thenReturn(ticket);
            when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));
        }

        @Test
        @DisplayName("A new ticket with a live vulnerability of the organization stores it after the check")
        void createTicket_liveVulnerability_isValidatedAndStored() {
            // Arrange: a new ticket names a vulnerability of the organization.
            UUID vulnerabilityId = UUID.randomUUID();
            UUID backlogId = UUID.randomUUID();
            TicketCreateRequest request = createRequest(backlogId, vulnerabilityId);
            Ticket mapped = givenNewTicket(request, backlogId);
            when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

            // Act
            ticketServiceImpl.createTicket(user, organizationId, boardId, request);

            // Assert: the link was checked and stored.
            verify(ticketLinkValidator).ensureVulnerabilityLinkable(organizationId, vulnerabilityId);
            assertThat(mapped.getVulnerabilityId()).isEqualTo(vulnerabilityId);
        }

        @Test
        @DisplayName("A new ticket with a refused vulnerability is not saved")
        void createTicket_vulnerabilityRefused_savesNothing() {
            // Arrange: the new ticket names a vulnerability the check refuses.
            UUID vulnerabilityId = UUID.randomUUID();
            UUID backlogId = UUID.randomUUID();
            TicketCreateRequest request = createRequest(backlogId, vulnerabilityId);
            Ticket mapped = givenNewTicket(request, backlogId);
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_TICKET_VULNERABILITY_NOT_FOUND,
                    Map.of("vulnerabilityId", vulnerabilityId))).when(ticketLinkValidator)
                    .ensureVulnerabilityLinkable(organizationId, vulnerabilityId);

            // Act and Assert: the request fails, nothing is saved and the ticket holds no link.
            assertThatThrownBy(() -> ticketServiceImpl.createTicket(user, organizationId, boardId, request))
                    .isInstanceOf(ValidationException.class);
            verify(ticketRepository, never()).save(any(Ticket.class));
            assertThat(mapped.getVulnerabilityId()).isNull();
        }

        @Test
        @DisplayName("An update that sends the stored vulnerability back keeps it without a check")
        void updateTicket_storedVulnerabilitySentBack_keepsVulnerability() {
            // Arrange
            UUID stored = UUID.randomUUID();
            ticket.setVulnerabilityId(stored);
            givenStoredTicket();

            // Act
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId, vulnerabilityRequest(stored));

            // Assert: the link stays and nothing was checked.
            assertThat(ticket.getVulnerabilityId()).isEqualTo(stored);
            verify(ticketLinkValidator, never()).ensureVulnerabilityLinkable(any(), any());
        }

        @Test
        @DisplayName("An update with a new vulnerability replaces the stored vulnerability after the check")
        void updateTicket_newVulnerability_replacesVulnerability() {
            // Arrange: the ticket fixes one vulnerability and the update names another.
            UUID replacement = UUID.randomUUID();
            ticket.setVulnerabilityId(UUID.randomUUID());
            givenStoredTicket();

            // Act
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId,
                    vulnerabilityRequest(replacement));

            // Assert: the new vulnerability was checked and stored.
            verify(ticketLinkValidator).ensureVulnerabilityLinkable(organizationId, replacement);
            assertThat(ticket.getVulnerabilityId()).isEqualTo(replacement);
        }

        @Test
        @DisplayName("A vulnerability sent as null removes the stored vulnerability")
        void updateTicket_vulnerabilitySentAsNull_clearsVulnerability() {
            // Arrange
            ticket.setVulnerabilityId(UUID.randomUUID());
            givenStoredTicket();

            // Act
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId,
                    vulnerabilityRequest(null));

            // Assert
            assertThat(ticket.getVulnerabilityId()).isNull();
            verify(ticketLinkValidator).ensureVulnerabilityLinkable(organizationId, null);
        }

        @Test
        @DisplayName("A refused vulnerability leaves the stored one and saves nothing")
        void updateTicket_vulnerabilityRefused_keepsStoredVulnerability() {
            // Arrange
            UUID stored = UUID.randomUUID();
            UUID foreign = UUID.randomUUID();
            ticket.setVulnerabilityId(stored);
            when(ticketValidator.ensureTicketExists(boardId, ticketId)).thenReturn(ticket);
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_TICKET_VULNERABILITY_NOT_FOUND,
                    Map.of("vulnerabilityId", foreign))).when(ticketLinkValidator)
                    .ensureVulnerabilityLinkable(organizationId, foreign);

            // Act and Assert
            assertThatThrownBy(() -> ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId,
                    vulnerabilityRequest(foreign))).isInstanceOf(ValidationException.class);
            assertThat(ticket.getVulnerabilityId()).isEqualTo(stored);
            verify(ticketRepository, never()).save(any(Ticket.class));
        }
    }

    @Nested
    @DisplayName("Naming the playbook an incident is worked by")
    class IncidentPlaybook {

        private UUID boardId;
        private UUID ticketId;
        private User user;
        private Board board;

        @BeforeEach
        void setUp() {
            boardId = UUID.randomUUID();
            ticketId = UUID.randomUUID();
            user = User.builder().build();
            user.setId(UUID.randomUUID());
            board = Board.builder().name("Board").prefix("B").build();
            board.setId(boardId);
            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER))
                    .thenReturn(board);
        }

        private TicketCreateRequest createRequest(TicketType type, UUID backlogId, UUID playbookId) {
            return new TicketCreateRequest(
                    "T", null, type, TicketPriority.P3, TicketStatus.TODO,
                    null, null, null, null, null,
                    null, backlogId, null, null, null,
                    null, null, playbookId,
                    null, null, null, null, null);
        }

        private TicketUpdateRequest playbookRequest(Ticket ticket, UUID playbookId) {
            return TicketUpdateRequestBuilder.resending(ticket).playbookId(playbookId).build();
        }

        private Ticket givenStoredTicket(TicketType type, UUID storedPlaybookId) {
            Ticket ticket = Ticket.builder().title("T").key("B-1").type(type).priority(TicketPriority.P3)
                    .status(TicketStatus.TODO).board(board).createdBy(user)
                    .incident(TicketIncident.builder().playbookId(storedPlaybookId).build()).build();
            ticket.setId(ticketId);
            when(ticketValidator.ensureTicketExists(boardId, ticketId)).thenReturn(ticket);
            when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));
            return ticket;
        }

        @Test
        @DisplayName("A new incident with a playbook stores it after both checks")
        void createIncident_withPlaybook_isValidatedAndStored() {
            // Arrange: an incident created with a playbook; the mapper gives it no incident details.
            UUID playbookId = UUID.randomUUID();
            UUID backlogId = UUID.randomUUID();
            Backlog backlog = Backlog.builder().board(board).build();
            backlog.setId(backlogId);
            Ticket mapped = Ticket.builder().title("T").type(TicketType.INCIDENT).priority(TicketPriority.P3)
                    .status(TicketStatus.TODO).build();
            TicketCreateRequest request = createRequest(TicketType.INCIDENT, backlogId, playbookId);
            when(ticketMapper.toEntity(request)).thenReturn(mapped);
            when(backlogValidator.ensureBacklogExistsByBoard(backlogId, boardId)).thenReturn(backlog);
            when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

            // Act
            ticketServiceImpl.createTicket(user, organizationId, boardId, request);

            // Assert: the type and the playbook are checked, and the playbook is stored with the incident.
            verify(ticketLinkValidator).ensureIncidentPlaybookAllowed(TicketType.INCIDENT, playbookId);
            verify(ticketLinkValidator).ensurePlaybookLinkable(organizationId, playbookId);
            assertThat(mapped.getIncident().getPlaybookId()).isEqualTo(playbookId);
        }

        @Test
        @DisplayName("A new ticket of another type with a playbook is refused before anything is saved")
        void createOtherType_withPlaybook_savesNothing() {
            // Arrange: the type check refuses a playbook on a bug.
            UUID playbookId = UUID.randomUUID();
            TicketCreateRequest request = createRequest(TicketType.BUG, UUID.randomUUID(), playbookId);
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_TICKET_PLAYBOOK_NOT_ALLOWED,
                    Map.of("type", "BUG"))).when(ticketLinkValidator)
                    .ensureIncidentPlaybookAllowed(TicketType.BUG, playbookId);

            // Act and Assert
            assertThatThrownBy(() -> ticketServiceImpl.createTicket(user, organizationId, boardId, request))
                    .isInstanceOf(ValidationException.class);
            verify(ticketRepository, never()).save(any(Ticket.class));
        }

        @Test
        @DisplayName("An update that sends the stored playbook back keeps it without a check")
        void updateIncident_storedPlaybookSentBack_keepsPlaybook() {
            // Arrange
            UUID stored = UUID.randomUUID();
            Ticket ticket = givenStoredTicket(TicketType.INCIDENT, stored);

            // Act
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId, playbookRequest(ticket, stored));

            // Assert
            assertThat(ticket.getIncident().getPlaybookId()).isEqualTo(stored);
            verify(ticketLinkValidator, never()).ensurePlaybookLinkable(any(), any());
        }

        @Test
        @DisplayName("An update with a new playbook replaces the incident's playbook after the checks")
        void updateIncident_newPlaybook_replacesPlaybook() {
            // Arrange
            UUID replacement = UUID.randomUUID();
            Ticket ticket = givenStoredTicket(TicketType.INCIDENT, UUID.randomUUID());

            // Act
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId, playbookRequest(ticket, replacement));

            // Assert
            verify(ticketLinkValidator).ensureIncidentPlaybookAllowed(TicketType.INCIDENT, replacement);
            verify(ticketLinkValidator).ensurePlaybookLinkable(organizationId, replacement);
            assertThat(ticket.getIncident().getPlaybookId()).isEqualTo(replacement);
        }

        @Test
        @DisplayName("A playbook sent as null removes the incident's playbook")
        void updateIncident_playbookSentAsNull_clearsPlaybook() {
            // Arrange
            Ticket ticket = givenStoredTicket(TicketType.INCIDENT, UUID.randomUUID());

            // Act
            ticketServiceImpl.updateTicket(user, organizationId, boardId, ticketId,
                    playbookRequest(ticket, null));

            // Assert
            assertThat(ticket.getIncident().getPlaybookId()).isNull();
            verify(ticketLinkValidator).ensurePlaybookLinkable(organizationId, null);
        }
    }
}
