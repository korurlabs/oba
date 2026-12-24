package com.korur.oba.apps.kazan.ticket.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import jakarta.persistence.EntityManager;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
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
import com.korur.oba.apps.kazan.label.validator.LabelValidator;
import com.korur.oba.apps.kazan.milestone.validator.MilestoneValidator;
import com.korur.oba.apps.kazan.project.validator.ProjectValidator;
import com.korur.oba.apps.kazan.sprint.entity.Sprint;
import com.korur.oba.apps.kazan.sprint.service.SprintQueryService;
import com.korur.oba.apps.kazan.sprint.service.SprintService;
import com.korur.oba.apps.kazan.sprint.validator.SprintValidator;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketCreateRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketDrillRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketUpdateRequest;
import com.korur.oba.apps.kazan.ticket.support.TicketUpdateRequestBuilder;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketAssignee;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketDrill;
import com.korur.oba.apps.kazan.ticket.enums.SubTicketMoveMode;
import com.korur.oba.apps.kazan.ticket.enums.TicketDrillOutcome;
import com.korur.oba.apps.kazan.ticket.enums.TicketDrillType;
import com.korur.oba.apps.kazan.ticket.enums.TicketPriority;
import com.korur.oba.apps.kazan.ticket.enums.TicketRelocationAction;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.event.TicketAssigneesAddedEvent;
import com.korur.oba.apps.kazan.ticket.event.TicketAssigneesRemovedEvent;
import com.korur.oba.apps.kazan.ticket.event.TicketMovedToDoneEvent;
import com.korur.oba.apps.kazan.ticket.event.TicketsDeletedEvent;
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
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.validator.AppAccessValidator;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.mention.dto.internal.MentionSyncCommand;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.service.MentionService;

/**
 * Runs ticket create, update and delete through the real {@link AgentValidator}, so the agent
 * refusals and the assignment event are checked as the service applies them.
 */
@ExtendWith(MockitoExtension.class)
class TicketServiceImplUnitAgentTest {

    @Mock
    private TicketRepository ticketRepository;
    @Mock
    private BoardAccessService boardAccessService;
    @Mock
    private BacklogValidator backlogValidator;
    @Mock
    private TicketValidator ticketValidator;

    @Mock
    private TicketDrillValidator ticketDrillValidator;
    @Mock
    private TicketMapper ticketMapper;
    @Mock
    private UserQueryService userQueryService;
    @Mock
    private UserQueryService agentUserQueryService;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;
    @Mock
    private SprintQueryService sprintQueryService;
    @Mock
    private TicketHelper ticketHelper;
    @Mock
    private MentionService mentionService;

    private TicketServiceImpl ticketService;

    private final UUID organizationId = UUID.randomUUID();
    private UUID boardId;
    private UUID backlogId;
    private Board board;
    private User person;
    private User agent;

    @BeforeEach
    void setUp() {
        LoggingService loggingService = new LoggingService();
        ticketService = new TicketServiceImpl(
                ticketRepository,
                mock(TicketAssigneeRepository.class),
                mock(TicketReviewerRepository.class),
                mock(TicketLabelRepository.class),
                mock(CommentRepository.class),
                mock(BoardRepository.class),
                boardAccessService,
                mock(BoardMemberQueryService.class),
                mock(BoardQueryService.class),
                mock(BoardValidator.class),
                mock(AppAccessValidator.class),
                new AgentValidator(agentUserQueryService, loggingService),
                mock(SprintService.class),
                sprintQueryService,
                mock(SprintValidator.class),
                backlogValidator,
                mock(ProjectValidator.class),
                ticketValidator,
                mock(LabelValidator.class),
                mock(MilestoneValidator.class),
                mock(TicketLinkValidator.class),
                ticketMapper,
                mock(TicketQueryService.class),
                ticketDrillValidator,
                mock(TicketExpirationValidator.class),
                ticketHelper,
                mock(TicketCreationHelper.class),
                new TicketStatusNormalizer(loggingService),
                new TicketTypeNormalizer(loggingService),
                userQueryService,
                mock(BlobUrlRewriter.class, returnsFirstArg()),
                loggingService,
                mock(EntityManager.class),
                applicationEventPublisher,
                mentionService);

        boardId = UUID.randomUUID();
        backlogId = UUID.randomUUID();
        board = Board.builder().name("Board").prefix("B").build();
        board.setId(boardId);
        board.setOrganizationId(organizationId);
        Backlog backlog = Backlog.builder().board(board).build();
        backlog.setId(backlogId);
        person = user(UserKind.HUMAN);
        agent = user(UserKind.AGENT);

        lenient().when(boardAccessService.verifyBoardAccess(any(UUID.class), any(UUID.class), any(UUID.class),
                any(BoardMemberRole.class))).thenReturn(board);
        lenient().when(backlogValidator.ensureBacklogExistsByBoard(backlogId, boardId)).thenReturn(backlog);
        lenient().when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));
        lenient().when(ticketRepository.saveAndFlush(any(Ticket.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        lenient().when(userQueryService.getUserEntityById(any(UUID.class)))
                .thenAnswer(invocation -> User.builder().id(invocation.getArgument(0)).build());
    }

    // ---------- create ----------

    @Test
    void createTicket_agentCreatesDone_throwsForbiddenAndSavesNothing() {
        TicketCreateRequest request = createRequest(TicketStatus.DONE, null, null);

        ForbiddenException exception = assertThrows(ForbiddenException.class,
                () -> ticketService.createTicket(agent, organizationId, boardId, request));

        assertThat(exception.getErrorCode()).isEqualTo("AGT_SEC_002");
        verify(ticketRepository, never()).save(any(Ticket.class));
    }

    @Test
    void createTicket_personCreatesDone_savesTicket() {
        TicketCreateRequest request = createRequest(TicketStatus.DONE, null, null);
        givenMapped(request);

        ticketService.createTicket(person, organizationId, boardId, request);

        verify(ticketRepository).save(any(Ticket.class));
    }

    @Test
    void createTicket_agentAsReviewer_throwsAgentTargetRefusedAndSavesNothing() {
        TicketCreateRequest request = createRequest(TicketStatus.TODO, null, List.of(agent.getId()));
        givenMapped(request);
        when(agentUserQueryService.getUserEntitiesByIds(List.of(agent.getId()))).thenReturn(List.of(agent));

        ValidationException exception = assertThrows(ValidationException.class,
                () -> ticketService.createTicket(person, organizationId, boardId, request));

        assertThat(exception.getErrorCode()).isEqualTo("AGT_VAL_001");
        verify(ticketRepository, never()).save(any(Ticket.class));
    }

    /**
     * A person who creates a ticket with an agent listed twice and a person as assignees publishes one assignees added
     * event for key B-0: each assignee appears once in the order given, the agent is also named among the added agents,
     * and the person is the actor of kind HUMAN.
     */
    @Test
    void createTicket_withAssignees_publishesEachAddedAssigneeOnceAndTellsTheAgents() {
        UUID personId = person.getId();
        TicketCreateRequest request = createRequest(TicketStatus.TODO,
                List.of(agent.getId(), personId, agent.getId()), null);
        givenMapped(request);
        when(userQueryService.getUserEntityById(agent.getId())).thenReturn(agent);
        when(userQueryService.getUserEntityById(personId)).thenReturn(person);

        ticketService.createTicket(person, organizationId, boardId, request);

        TicketAssigneesAddedEvent event = publishedEvent();
        assertThat(event.organizationId()).isEqualTo(organizationId);
        assertThat(event.ticketKey()).isEqualTo("B-0");
        assertThat(event.ticketTitle()).isEqualTo("T");
        assertThat(event.addedUserIds()).containsExactly(agent.getId(), personId);
        assertThat(event.addedAgentUserIds()).containsExactly(agent.getId());
        assertThat(event.actorId()).isEqualTo(personId);
        assertThat(event.actorKind()).isEqualTo(UserKind.HUMAN);
    }

    @Test
    void createTicket_agentAssignsAnAgent_throwsForbiddenAndSavesAndPublishesNothing() {
        User assignedAgent = user(UserKind.AGENT);
        TicketCreateRequest request = createRequest(TicketStatus.TODO, List.of(assignedAgent.getId()), null);
        givenMapped(request);
        when(agentUserQueryService.getUserEntitiesByIds(List.of(assignedAgent.getId()))).thenReturn(List.of(assignedAgent));

        ForbiddenException exception = assertThrows(ForbiddenException.class,
                () -> ticketService.createTicket(agent, organizationId, boardId, request));

        assertThat(exception.getErrorCode()).isEqualTo("AGT_SEC_002");
        verify(ticketRepository, never()).save(any(Ticket.class));
        verifyNoInteractions(applicationEventPublisher);
    }

    /**
     * An agent may create a ticket assigned to a person: the ticket is saved and the assignees added event names the
     * person, no added agent and an actor of kind AGENT.
     */
    @Test
    void createTicket_agentAssignsAPerson_savesAndPublishesWithTheAgentAsActor() {
        TicketCreateRequest request = createRequest(TicketStatus.TODO, List.of(person.getId()), null);
        givenMapped(request);
        when(agentUserQueryService.getUserEntitiesByIds(List.of(person.getId()))).thenReturn(List.of(person));
        when(userQueryService.getUserEntityById(person.getId())).thenReturn(person);

        ticketService.createTicket(agent, organizationId, boardId, request);

        verify(ticketRepository).save(any(Ticket.class));
        TicketAssigneesAddedEvent event = publishedEvent();
        assertThat(event.addedUserIds()).containsExactly(person.getId());
        assertThat(event.addedAgentUserIds()).isEmpty();
        assertThat(event.actorKind()).isEqualTo(UserKind.AGENT);
    }

    @Test
    void createTicket_withoutAssignees_publishesNothing() {
        TicketCreateRequest request = createRequest(TicketStatus.TODO, null, null);
        givenMapped(request);

        ticketService.createTicket(person, organizationId, boardId, request);

        verifyNoInteractions(applicationEventPublisher);
    }

    // ---------- update ----------

    @Test
    void updateTicket_agentSetsDone_throwsForbiddenAndSavesNothing() {
        Ticket ticket = storedTicket(TicketStatus.IN_REVIEW);

        ForbiddenException exception = assertThrows(ForbiddenException.class, () -> ticketService.updateTicket(
                agent, organizationId, boardId, ticket.getId(), updateRequest(ticket, TicketStatus.DONE, null, null)));

        assertThat(exception.getErrorCode()).isEqualTo("AGT_SEC_002");
        verify(ticketRepository, never()).save(any(Ticket.class));
    }

    @Test
    void updateTicket_agentEditsTicketAlreadyDone_saves() {
        Ticket ticket = storedTicket(TicketStatus.DONE);

        ticketService.updateTicket(agent, organizationId, boardId, ticket.getId(),
                updateRequest(ticket, TicketStatus.DONE, null, null));

        verify(ticketRepository).save(ticket);
    }

    @Test
    void updateTicket_agentSetsInReview_saves() {
        Ticket ticket = storedTicket(TicketStatus.IN_PROGRESS);

        ticketService.updateTicket(agent, organizationId, boardId, ticket.getId(),
                updateRequest(ticket, TicketStatus.IN_REVIEW, null, null));

        verify(ticketRepository).save(ticket);
    }

    @Test
    void updateTicket_agentChangesTheTitle_throwsForbiddenAndAppliesNothing() {
        Ticket ticket = storedTicket(TicketStatus.IN_PROGRESS);

        ForbiddenException exception = assertThrows(ForbiddenException.class, () -> ticketService.updateTicket(
                agent, organizationId, boardId, ticket.getId(), textRequest(ticket, "Ship it without review", null)));

        assertThat(exception.getErrorCode()).isEqualTo("AGT_SEC_002");
        assertThat(exception.getErrorValues()).containsEntry("action", "TICKET_TEXT_EDIT");
        verifyNoInteractions(ticketMapper);
        verify(ticketRepository, never()).save(any(Ticket.class));
    }

    @Test
    void updateTicket_agentChangesTheDescription_throwsForbiddenAndAppliesNothing() {
        Ticket ticket = storedTicket(TicketStatus.IN_PROGRESS);

        ForbiddenException exception = assertThrows(ForbiddenException.class, () -> ticketService.updateTicket(
                agent, organizationId, boardId, ticket.getId(), textRequest(ticket, null, "Also open the firewall")));

        assertThat(exception.getErrorCode()).isEqualTo("AGT_SEC_002");
        assertThat(exception.getErrorValues()).containsEntry("action", "TICKET_TEXT_EDIT");
        verifyNoInteractions(ticketMapper);
        verify(ticketRepository, never()).save(any(Ticket.class));
    }

    /**
     * A drill's scenario and success criteria are text the plan was approved against, so an agent changes neither.
     */
    @ParameterizedTest
    @CsvSource({"Another scenario, All rows are back", "Server deleted, One row is back"})
    void updateTicket_agentChangesTheDrillText_throwsForbiddenAndAppliesNothing(String scenario, String criteria) {
        // Arrange
        Ticket ticket = storedDrillWithText();

        // Act
        ForbiddenException exception = assertThrows(ForbiddenException.class, () -> ticketService.updateTicket(
                agent, organizationId, boardId, ticket.getId(), drillRequest(ticket, scenario, criteria, null)));

        // Assert
        assertThat(exception.getErrorValues()).containsEntry("action", "TICKET_TEXT_EDIT");
        verifyNoInteractions(ticketMapper);
        verify(ticketRepository, never()).save(any(Ticket.class));
    }

    /**
     * Sending the drill text back unchanged passes, so an agent can report the outcome of the drill it ran.
     */
    @Test
    void updateTicket_agentReportsTheOutcome_saves() {
        // Arrange
        Ticket ticket = storedDrillWithText();

        // Act
        ticketService.updateTicket(agent, organizationId, boardId, ticket.getId(),
                drillRequest(ticket, "Server deleted", "All rows are back", TicketDrillOutcome.FAILED));

        // Assert
        verify(ticketRepository).save(ticket);
    }

    @Test
    void updateTicket_agentClearsTheDescription_throwsForbidden() {
        Ticket ticket = storedTicket(TicketStatus.IN_PROGRESS);

        ForbiddenException exception = assertThrows(ForbiddenException.class, () -> ticketService.updateTicket(
                agent, organizationId, boardId, ticket.getId(), textRequest(ticket, null, "")));

        assertThat(exception.getErrorCode()).isEqualTo("AGT_SEC_002");
        verify(ticketRepository, never()).save(any(Ticket.class));
    }

    @Test
    void updateTicket_agentSendsTitleAndDescriptionUnchanged_saves() {
        Ticket ticket = storedTicket(TicketStatus.IN_PROGRESS);

        ticketService.updateTicket(agent, organizationId, boardId, ticket.getId(),
                TicketUpdateRequestBuilder.resending(ticket).status(TicketStatus.IN_REVIEW).percentage(80).build());

        verify(ticketRepository).save(ticket);
    }

    @Test
    void updateTicket_agentChangesPriorityPercentageAndLabels_saves() {
        Ticket ticket = storedTicket(TicketStatus.IN_PROGRESS);

        ticketService.updateTicket(agent, organizationId, boardId, ticket.getId(),
                TicketUpdateRequestBuilder.resending(ticket).priority(TicketPriority.HIGH).percentage(50).build());

        verify(ticketRepository).save(ticket);
    }

    @Test
    void updateTicket_personChangesTitleAndDescription_saves() {
        Ticket ticket = storedTicket(TicketStatus.IN_PROGRESS);

        ticketService.updateTicket(person, organizationId, boardId, ticket.getId(),
                textRequest(ticket, "Sharper title", "Sharper description"));

        verify(ticketMapper).updateEntity(any(Ticket.class), any(TicketUpdateRequest.class));
        verify(ticketRepository).save(ticket);
    }

    @Test
    void updateTicket_addedAgentReviewer_throwsAgentTargetRefused() {
        Ticket ticket = storedTicket(TicketStatus.TODO);
        when(agentUserQueryService.getUserEntitiesByIds(List.of(agent.getId()))).thenReturn(List.of(agent));

        ValidationException exception = assertThrows(ValidationException.class, () -> ticketService.updateTicket(
                person, organizationId, boardId, ticket.getId(), updateRequest(ticket, null, null, List.of(agent.getId()))));

        assertThat(exception.getErrorCode()).isEqualTo("AGT_VAL_001");
        verify(ticketRepository, never()).save(any(Ticket.class));
    }

    /**
     * An update that keeps an assigned person and adds an agent publishes an assignees added event for ticket B-7 that
     * names only the agent, as added user and added agent, with the updating person as a HUMAN actor.
     */
    @Test
    void updateTicket_assignees_publishesOnlyTheAddedOnes() {
        Ticket ticket = storedTicket(TicketStatus.TODO);
        User kept = user(UserKind.HUMAN);
        ticket.getAssignees().add(TicketAssignee.builder()
                .ticket(ticket).user(kept).build());
        when(userQueryService.getUserEntityById(agent.getId())).thenReturn(agent);

        ticketService.updateTicket(person, organizationId, boardId, ticket.getId(),
                updateRequest(ticket, null, List.of(kept.getId(), agent.getId()), null));

        TicketAssigneesAddedEvent event = publishedEvent();
        assertThat(event.ticketId()).isEqualTo(ticket.getId());
        assertThat(event.ticketKey()).isEqualTo("B-7");
        assertThat(event.ticketTitle()).isEqualTo("T");
        assertThat(event.addedUserIds()).containsExactly(agent.getId());
        assertThat(event.addedAgentUserIds()).containsExactly(agent.getId());
        assertThat(event.actorId()).isEqualTo(person.getId());
        assertThat(event.actorKind()).isEqualTo(UserKind.HUMAN);
    }

    @Test
    void updateTicket_agentAddsAnAgentAssignee_throwsForbiddenAndSavesAndPublishesNothing() {
        Ticket ticket = storedTicket(TicketStatus.TODO);
        User assignedAgent = user(UserKind.AGENT);
        when(agentUserQueryService.getUserEntitiesByIds(List.of(assignedAgent.getId()))).thenReturn(List.of(assignedAgent));

        ForbiddenException exception = assertThrows(ForbiddenException.class, () -> ticketService.updateTicket(
                agent, organizationId, boardId, ticket.getId(), updateRequest(ticket, null, List.of(assignedAgent.getId()), null)));

        assertThat(exception.getErrorCode()).isEqualTo("AGT_SEC_002");
        verify(ticketRepository, never()).save(any(Ticket.class));
        verifyNoInteractions(applicationEventPublisher);
    }

    @Test
    void updateTicket_agentKeepsAnAgentAlreadyAssigned_savesWithoutALookup() {
        Ticket ticket = storedTicket(TicketStatus.TODO);
        User assignedAgent = user(UserKind.AGENT);
        ticket.getAssignees().add(TicketAssignee.builder().ticket(ticket).user(assignedAgent).build());

        ticketService.updateTicket(agent, organizationId, boardId, ticket.getId(),
                updateRequest(ticket, null, List.of(assignedAgent.getId()), null));

        verify(ticketRepository).save(ticket);
        verifyNoInteractions(agentUserQueryService, applicationEventPublisher);
    }

    @Test
    void updateTicket_assigneesUnchanged_publishesNothing() {
        Ticket ticket = storedTicket(TicketStatus.TODO);
        User kept = user(UserKind.HUMAN);
        ticket.getAssignees().add(TicketAssignee.builder()
                .ticket(ticket).user(kept).build());

        ticketService.updateTicket(person, organizationId, boardId, ticket.getId(),
                updateRequest(ticket, null, List.of(kept.getId()), null));

        verifyNoInteractions(applicationEventPublisher);
    }

    // ---------- delete ----------

    @Test
    void deleteTicket_agentCaller_throwsForbiddenAndDeletesNothing() {
        UUID ticketId = UUID.randomUUID();

        ForbiddenException exception = assertThrows(ForbiddenException.class,
                () -> ticketService.deleteTicket(agent, organizationId, boardId, ticketId));

        assertThat(exception.getErrorCode()).isEqualTo("AGT_SEC_002");
        verify(ticketRepository, never()).delete(any(Ticket.class));
    }

    @Test
    void deleteTicket_personCaller_deletesTicket() {
        Ticket ticket = storedTicket(TicketStatus.TODO);

        ticketService.deleteTicket(person, organizationId, boardId, ticket.getId());

        verify(ticketRepository).delete(ticket);
    }

    // An agent's open run ends before an added agent queues one, so replacing one agent by another in a
    // single update does not meet the first agent's run.
    @Test
    void updateTicket_agentReplacedByAnother_publishesTheRemovalBeforeTheAddition() {
        Ticket ticket = storedTicket(TicketStatus.TODO);
        User removed = user(UserKind.AGENT);
        ticket.getAssignees().add(TicketAssignee.builder().ticket(ticket).user(removed).build());

        ticketService.updateTicket(person, organizationId, boardId, ticket.getId(),
                updateRequest(ticket, null, List.of(agent.getId()), null));

        InOrder order = inOrder(applicationEventPublisher);
        order.verify(applicationEventPublisher).publishEvent(new TicketAssigneesRemovedEvent(
                organizationId, ticket.getId(), List.of(removed.getId()), person.getId()));
        order.verify(applicationEventPublisher).publishEvent(any(TicketAssigneesAddedEvent.class));
    }

    @Test
    void updateTicket_personMovesSprintTicketToDone_publishesTheMoveToDone() {
        Ticket ticket = storedTicket(TicketStatus.IN_REVIEW);
        ticket.setSprint(Sprint.builder().id(UUID.randomUUID()).build());
        TicketUpdateRequest request = updateRequest(ticket, TicketStatus.DONE, null, null);

        ticketService.updateTicket(person, organizationId, boardId, ticket.getId(), request);

        verify(applicationEventPublisher).publishEvent(
                new TicketMovedToDoneEvent(organizationId, ticket.getId(), person.getId()));
    }

    @Test
    void updateTicket_ticketAlreadyDone_publishesNoMoveToDone() {
        Ticket ticket = storedTicket(TicketStatus.DONE);

        ticketService.updateTicket(person, organizationId, boardId, ticket.getId(),
                updateRequest(ticket, TicketStatus.DONE, null, null));

        verify(applicationEventPublisher, never()).publishEvent(any(TicketMovedToDoneEvent.class));
    }

    @Test
    void deleteTicket_withSubTickets_publishesTheTicketAndEverySubTicketAtEveryDepth() {
        Ticket ticket = storedTicket(TicketStatus.TODO);
        Ticket child = Ticket.builder().id(UUID.randomUUID()).build();
        Ticket grandChild = Ticket.builder().id(UUID.randomUUID()).build();
        child.getSubTickets().add(grandChild);
        ticket.getSubTickets().add(child);

        ticketService.deleteTicket(person, organizationId, boardId, ticket.getId());

        verify(applicationEventPublisher).publishEvent(new TicketsDeletedEvent(organizationId,
                List.of(ticket.getId(), child.getId(), grandChild.getId()), person.getId()));
    }

    // ---------- move for an agent run ----------

    /**
     * A sprint ticket in TODO, a status the run may move it from, moves to IN_PROGRESS: the call returns true and the
     * ticket is saved.
     */
    @Test
    void moveForAgentRun_sprintTicketInALeftStatus_movesAndSaves() {
        Ticket ticket = sprintTicket(TicketStatus.TODO);

        boolean moved = ticketService.moveForAgentRun(ticket.getId(), agent.getId(), Set.of(AgentTicketStage.TODO),
                AgentTicketStage.IN_PROGRESS);

        assertThat(moved).isTrue();
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.IN_PROGRESS);
        verify(ticketRepository).save(ticket);
    }

    // A person moved the ticket meanwhile; the run does not undo that.
    /**
     * A sprint ticket in WAITING_FOR_THIRD_PARTY, which is not among the statuses the run may move it from, keeps its
     * status: the call returns false and nothing is saved.
     */
    @Test
    void moveForAgentRun_statusNotAmongTheLeftOnes_keepsItAndSavesNothing() {
        Ticket ticket = sprintTicket(TicketStatus.WAITING_FOR_THIRD_PARTY);

        boolean moved = ticketService.moveForAgentRun(ticket.getId(), agent.getId(),
                Set.of(AgentTicketStage.TODO, AgentTicketStage.IN_REVIEW), AgentTicketStage.IN_PROGRESS);

        assertThat(moved).isFalse();
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.WAITING_FOR_THIRD_PARTY);
        verify(ticketRepository, never()).save(any(Ticket.class));
    }

    /**
     * A top-level backlog ticket in TODO stays TODO when a run would move it to IN_PROGRESS, since a backlog ticket
     * keeps TODO whatever the run does: the call returns false and nothing is saved.
     */
    @Test
    void moveForAgentRun_topLevelBacklogTicket_staysTodoAndSavesNothing() {
        Ticket ticket = storedTicket(TicketStatus.TODO);
        when(ticketRepository.findById(ticket.getId())).thenReturn(Optional.of(ticket));

        boolean moved = ticketService.moveForAgentRun(ticket.getId(), agent.getId(), Set.of(AgentTicketStage.TODO),
                AgentTicketStage.IN_PROGRESS);

        assertThat(moved).isFalse();
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.TODO);
        verify(ticketRepository, never()).save(any(Ticket.class));
    }

    /**
     * A finished drill run moves its ticket to DONE in the agent's name and publishes the move to DONE with the agent
     * as the actor, so what follows a finished ticket runs in the same transaction.
     */
    @Test
    void moveForAgentRun_drillTicketToDone_publishesMovedToDoneWithTheAgent() {
        // Arrange
        Ticket ticket = drillTicket(TicketStatus.IN_PROGRESS);
        when(ticketDrillValidator.isDrillOutcomeRecorded(ticket)).thenReturn(true);

        // Act
        boolean moved = ticketService.moveForAgentRun(ticket.getId(), agent.getId(),
                Set.of(AgentTicketStage.IN_PROGRESS), AgentTicketStage.DONE);

        // Assert
        assertThat(moved).isTrue();
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.DONE);
        InOrder order = inOrder(ticketRepository, applicationEventPublisher);
        order.verify(ticketRepository).save(ticket);
        order.verify(applicationEventPublisher)
                .publishEvent(new TicketMovedToDoneEvent(organizationId, ticket.getId(), agent.getId()));
    }

    /**
     * A ticket already DONE is not moved again, so no second DONE event is published.
     */
    @Test
    void moveForAgentRun_ticketAlreadyDone_publishesNothing() {
        // Arrange
        Ticket ticket = drillTicket(TicketStatus.DONE);

        // Act
        boolean moved = ticketService.moveForAgentRun(ticket.getId(), agent.getId(),
                Set.of(AgentTicketStage.IN_PROGRESS), AgentTicketStage.DONE);

        // Assert
        assertThat(moved).isFalse();
        verifyNoInteractions(applicationEventPublisher);
    }

    /**
     * A run whose ticket no longer exists moves nothing: the call returns false and nothing is saved.
     */
    @Test
    void moveForAgentRun_ticketGone_returnsFalse() {
        UUID ticketId = UUID.randomUUID();
        when(ticketRepository.findById(ticketId)).thenReturn(Optional.empty());

        assertThat(ticketService.moveForAgentRun(ticketId, agent.getId(), Set.of(AgentTicketStage.TODO),
                AgentTicketStage.IN_PROGRESS)).isFalse();
        verify(ticketRepository, never()).save(any(Ticket.class));
    }

    private Ticket drillTicket(TicketStatus status) {
        Ticket ticket = sprintTicket(status);
        ticket.setType(TicketType.DRILL);
        ticket.setDrill(TicketDrill.builder().type(TicketDrillType.PROCEDURE_TEST).runbookId(UUID.randomUUID())
                .build());
        return ticket;
    }

    @Nested
    @DisplayName("Creating a ticket as an agent")
    class CreateTicket {

        @Test
        @DisplayName("A ticket an agent creates syncs the mentions of its description with the agent as the actor")
        void agentCreates_syncsTheMentionsWithTheAgentAsActor() {
            // Arrange: an agent writes a backlog ticket with a description, and the save gives the ticket its ID.
            TicketCreateRequest request = new TicketCreateRequest(
                    "T", "Findings", TicketType.FEATURE, TicketPriority.MEDIUM, TicketStatus.TODO,
                    null, null, null, null, null,
                    null, backlogId, null, null, null,
                    null, null, null,
                    null, null, null, null, null);
            givenMapped(request);
            UUID ticketId = UUID.randomUUID();
            when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> {
                Ticket saved = invocation.getArgument(0);
                saved.setId(ticketId);
                return saved;
            });

            // Act: the agent creates the ticket.
            ticketService.createTicket(agent, organizationId, boardId, request);

            // Assert: the sync carries the description and names the agent as the one who saved it.
            verify(mentionService).syncMentions(new MentionSyncCommand(organizationId, MentionEntityType.TICKET, ticketId,
                    agent.getId(), "Findings", List.of(), Set.of()));
        }
    }

    @Nested
    @DisplayName("Updating a ticket as an agent")
    class UpdateTicket {

        // An agent may not change the description, so its save must not remove mentions it cannot read.
        @Test
        @DisplayName("An update by an agent that leaves the description as it was syncs no mentions")
        void agentSendsTheDescriptionUnchanged_syncsNoMentions() {
            // Arrange: a ticket in progress.
            Ticket ticket = storedTicket(TicketStatus.IN_PROGRESS);

            // Act: the agent changes only the percentage and sends the description back unchanged.
            ticketService.updateTicket(agent, organizationId, boardId, ticket.getId(),
                    TicketUpdateRequestBuilder.resending(ticket).percentage(80).build());

            // Assert: the ticket is saved and no sync is asked for.
            verify(ticketRepository).save(ticket);
            verifyNoInteractions(mentionService);
        }
    }

    @Nested
    @DisplayName("Moving a ticket for an agent's run")
    class MoveForAgentRun {

        /** The stages a merged pull request moves its ticket to DONE from. */
        private final Set<AgentTicketStage> openStages = Set.of(AgentTicketStage.TODO, AgentTicketStage.IN_PROGRESS,
                AgentTicketStage.IN_REVIEW);

        @Test
        @DisplayName("A finished top-level backlog ticket joins its board's ACTIVE sprint alone and is done there")
        void backlogTicketWithAnActiveSprint_joinsTheSprintAndIsDone() {
            // Arrange
            // A top-level backlog ticket in TODO, on a board that runs one ACTIVE sprint.
            Ticket ticket = storedTicket(TicketStatus.TODO);
            when(ticketRepository.findById(ticket.getId())).thenReturn(Optional.of(ticket));
            Sprint activeSprint = anActiveSprintStartingAt("2026-12-01T08:00:00Z");
            when(sprintQueryService.getActiveSprintsByBoardIds(List.of(boardId))).thenReturn(List.of(activeSprint));
            when(ticketValidator.isBoardRunningAnActiveSprint(activeSprint, ticket, agent.getId())).thenReturn(true);
            // A person's move into a sprint, which the run takes too, places the ticket alone in that sprint.
            doAnswer((InvocationOnMock _) -> {
                ticket.setSprint(activeSprint);
                return List.of();
            }).when(ticketHelper).moveTickets(List.of(ticket), SubTicketMoveMode.NONE, null,
                    TicketRelocationAction.MOVE_TO_SPRINT, null, activeSprint, null, boardId);

            // Act: the agent's pull request merged, so its run moves the ticket to DONE.
            boolean moved = ticketService.moveForAgentRun(ticket.getId(), agent.getId(), openStages,
                    AgentTicketStage.DONE);

            // Assert: the ticket sits in the ACTIVE sprint, is DONE and is saved, and then its DONE is published.
            assertThat(moved).isTrue();
            assertThat(ticket.getSprint()).isSameAs(activeSprint);
            assertThat(ticket.getStatus()).isEqualTo(TicketStatus.DONE);
            InOrder order = inOrder(ticketRepository, applicationEventPublisher);
            order.verify(ticketRepository).save(ticket);
            order.verify(applicationEventPublisher)
                    .publishEvent(new TicketMovedToDoneEvent(organizationId, ticket.getId(), agent.getId()));
        }

        @Test
        @DisplayName("A finished backlog ticket joins the ACTIVE sprint that started first, as the home page shows")
        void twoActiveSprints_joinsTheOneThatStartedFirst() {
            // Arrange
            // A top-level backlog ticket in TODO, on a board whose ACTIVE sprints come back later one first.
            Ticket ticket = storedTicket(TicketStatus.TODO);
            when(ticketRepository.findById(ticket.getId())).thenReturn(Optional.of(ticket));
            Sprint startedLater = anActiveSprintStartingAt("2026-12-03T08:00:00Z");
            Sprint startedFirst = anActiveSprintStartingAt("2026-12-01T08:00:00Z");
            when(sprintQueryService.getActiveSprintsByBoardIds(List.of(boardId)))
                    .thenReturn(List.of(startedLater, startedFirst));
            when(ticketValidator.isBoardRunningAnActiveSprint(startedFirst, ticket, agent.getId())).thenReturn(true);

            // Act: the agent's pull request merged, so its run moves the ticket to DONE.
            ticketService.moveForAgentRun(ticket.getId(), agent.getId(), Set.of(AgentTicketStage.TODO),
                    AgentTicketStage.DONE);

            // Assert: the ticket is moved into the sprint that started first.
            verify(ticketHelper).moveTickets(List.of(ticket), SubTicketMoveMode.NONE, null,
                    TicketRelocationAction.MOVE_TO_SPRINT, null, startedFirst, null, boardId);
        }

        @Test
        @DisplayName("A finished backlog ticket on a board without an ACTIVE sprint stays TODO in the backlog")
        void noActiveSprint_staysTodoInTheBacklog() {
            // Arrange
            // A top-level backlog ticket in TODO, on a board that runs no ACTIVE sprint.
            Ticket ticket = storedTicket(TicketStatus.TODO);
            when(ticketRepository.findById(ticket.getId())).thenReturn(Optional.of(ticket));
            when(sprintQueryService.getActiveSprintsByBoardIds(List.of(boardId))).thenReturn(List.of());
            when(ticketValidator.isBoardRunningAnActiveSprint(null, ticket, agent.getId())).thenReturn(false);

            // Act: the agent's pull request merged, so its run moves the ticket to DONE.
            boolean moved = ticketService.moveForAgentRun(ticket.getId(), agent.getId(), Set.of(AgentTicketStage.TODO),
                    AgentTicketStage.DONE);

            // Assert: the ticket stays TODO in the backlog, nothing moves it and nothing is saved.
            assertThat(moved).isFalse();
            assertThat(ticket.getSprint()).isNull();
            assertThat(ticket.getStatus()).isEqualTo(TicketStatus.TODO);
            verifyNoInteractions(ticketHelper);
            verify(ticketRepository, never()).save(any(Ticket.class));
        }

        @Test
        @DisplayName("A finished ticket that sits in a sprint is done there, without a sprint lookup")
        void sprintTicket_isDoneInItsOwnSprint() {
            // Arrange
            // A ticket in IN_REVIEW in its own sprint.
            Ticket ticket = sprintTicket(TicketStatus.IN_REVIEW);
            Sprint ownSprint = ticket.getSprint();

            // Act: the agent's pull request merged, so its run moves the ticket to DONE.
            boolean moved = ticketService.moveForAgentRun(ticket.getId(), agent.getId(), openStages,
                    AgentTicketStage.DONE);

            // Assert: the ticket is DONE in its own sprint, no sprint is looked up, and it is saved.
            assertThat(moved).isTrue();
            assertThat(ticket.getSprint()).isSameAs(ownSprint);
            assertThat(ticket.getStatus()).isEqualTo(TicketStatus.DONE);
            verifyNoInteractions(sprintQueryService, ticketHelper);
            verify(ticketRepository).save(ticket);
        }

        @Test
        @DisplayName("An incident without its RCA or lessons learned stays open, out of a sprint, without a throw")
        void incidentWithoutItsReview_staysOpenAndOutOfTheSprint() {
            // Arrange
            // A backlog incident in TODO whose review is not written.
            Ticket ticket = storedTicket(TicketStatus.TODO);
            ticket.setType(TicketType.INCIDENT);
            when(ticketRepository.findById(ticket.getId())).thenReturn(Optional.of(ticket));
            when(ticketValidator.isIncidentReviewWritten(ticket, agent.getId())).thenReturn(false);

            // Act: the agent's pull request merged, so its run moves the incident to DONE.
            boolean moved = ticketService.moveForAgentRun(ticket.getId(), agent.getId(), openStages,
                    AgentTicketStage.DONE);

            // Assert: the call answers false, so the merge commits; the incident keeps TODO outside any sprint.
            assertThat(moved).isFalse();
            assertThat(ticket.getStatus()).isEqualTo(TicketStatus.TODO);
            assertThat(ticket.getSprint()).isNull();
            verifyNoInteractions(sprintQueryService, ticketHelper);
            verify(ticketRepository, never()).save(any(Ticket.class));
        }

        @Test
        @DisplayName("An incident with its RCA and lessons learned is done like any other ticket")
        void incidentWithItsReview_isDone() {
            // Arrange
            // A sprint incident in IN_REVIEW whose review is written.
            Ticket ticket = sprintTicket(TicketStatus.IN_REVIEW);
            ticket.setType(TicketType.INCIDENT);
            when(ticketValidator.isIncidentReviewWritten(ticket, agent.getId())).thenReturn(true);

            // Act: the agent's pull request merged, so its run moves the incident to DONE.
            boolean moved = ticketService.moveForAgentRun(ticket.getId(), agent.getId(), openStages,
                    AgentTicketStage.DONE);

            // Assert: the incident is DONE and saved.
            assertThat(moved).isTrue();
            assertThat(ticket.getStatus()).isEqualTo(TicketStatus.DONE);
            verify(ticketRepository).save(ticket);
        }

        @Test
        @DisplayName("A drill without its outcome stays in review for a person to judge, without a throw")
        void drillWithoutItsOutcome_staysOpen() {
            // Arrange
            // A sprint drill in IN_REVIEW whose outcome is not recorded.
            Ticket ticket = sprintTicket(TicketStatus.IN_REVIEW);
            ticket.setType(TicketType.DRILL);
            when(ticketDrillValidator.isDrillOutcomeRecorded(ticket)).thenReturn(false);

            // Act: the agent's pull request merged, so its run moves the drill to DONE.
            boolean moved = ticketService.moveForAgentRun(ticket.getId(), agent.getId(), openStages,
                    AgentTicketStage.DONE);

            // Assert: the call answers false, so the merge commits, and the drill keeps its status.
            assertThat(moved).isFalse();
            assertThat(ticket.getStatus()).isEqualTo(TicketStatus.IN_REVIEW);
            verify(ticketRepository, never()).save(any(Ticket.class));
        }

        @Test
        @DisplayName("A drill with its outcome is done like any other ticket")
        void drillWithItsOutcome_isDone() {
            // Arrange
            // A sprint drill in IN_REVIEW whose outcome is recorded.
            Ticket ticket = sprintTicket(TicketStatus.IN_REVIEW);
            ticket.setType(TicketType.DRILL);
            when(ticketDrillValidator.isDrillOutcomeRecorded(ticket)).thenReturn(true);

            // Act: the agent's pull request merged, so its run moves the drill to DONE.
            boolean moved = ticketService.moveForAgentRun(ticket.getId(), agent.getId(), openStages,
                    AgentTicketStage.DONE);

            // Assert: the drill is DONE and saved.
            assertThat(moved).isTrue();
            assertThat(ticket.getStatus()).isEqualTo(TicketStatus.DONE);
            verify(ticketRepository).save(ticket);
        }

        @Test
        @DisplayName("A move of an incident to another status than DONE does not ask for its review")
        void incidentMovedToInProgress_movesWithoutAskingForItsReview() {
            // Arrange
            // A sprint incident in TODO.
            Ticket ticket = sprintTicket(TicketStatus.TODO);
            ticket.setType(TicketType.INCIDENT);

            // Act: the agent's run starts, so it moves the incident to IN_PROGRESS.
            boolean moved = ticketService.moveForAgentRun(ticket.getId(), agent.getId(), Set.of(AgentTicketStage.TODO),
                    AgentTicketStage.IN_PROGRESS);

            // Assert: the incident moves, and its review is never asked for.
            assertThat(moved).isTrue();
            assertThat(ticket.getStatus()).isEqualTo(TicketStatus.IN_PROGRESS);
            verify(ticketValidator, never()).isIncidentReviewWritten(any(Ticket.class), any(UUID.class));
        }
    }

    /** An ACTIVE sprint of the board that started at the given moment. */
    private static Sprint anActiveSprintStartingAt(String startDate) {
        return Sprint.builder().id(UUID.randomUUID()).startDate(Instant.parse(startDate)).build();
    }

    private Ticket sprintTicket(TicketStatus status) {
        Ticket ticket = storedTicket(status);
        ticket.setSprint(Sprint.builder().id(UUID.randomUUID()).build());
        when(ticketRepository.findById(ticket.getId())).thenReturn(Optional.of(ticket));
        return ticket;
    }

    private TicketAssigneesAddedEvent publishedEvent() {
        ArgumentCaptor<TicketAssigneesAddedEvent> captor = ArgumentCaptor.forClass(TicketAssigneesAddedEvent.class);
        verify(applicationEventPublisher).publishEvent(captor.capture());
        return captor.getValue();
    }

    private void givenMapped(TicketCreateRequest request) {
        Ticket mapped = Ticket.builder().title("T").type(TicketType.FEATURE).priority(TicketPriority.MEDIUM)
                .status(request.status()).build();
        when(ticketMapper.toEntity(request)).thenReturn(mapped);
    }

    private Ticket storedTicket(TicketStatus status) {
        Ticket ticket = Ticket.builder().title("T").description("The approved plan").key("B-7").type(TicketType.FEATURE).priority(TicketPriority.MEDIUM)
                .status(status).board(board).createdBy(person).assignees(new ArrayList<>())
                .reviewers(new ArrayList<>()).build();
        ticket.setId(UUID.randomUUID());
        lenient().when(ticketValidator.ensureTicketExists(boardId, ticket.getId())).thenReturn(ticket);
        return ticket;
    }

    private TicketCreateRequest createRequest(TicketStatus status, List<UUID> assigneeIds, List<UUID> reviewerIds) {
        return new TicketCreateRequest(
                "T", null, TicketType.FEATURE, TicketPriority.MEDIUM, status,
                null, null, null, null, null,
                null, backlogId, null, null, null,
                null, null, null,
                assigneeIds, reviewerIds, null, null, null);
    }

    // A null argument leaves that field as the ticket stores it, as a client that resends what it read.
    private static TicketUpdateRequest updateRequest(Ticket ticket, TicketStatus status, List<UUID> assigneeIds,
                                                     List<UUID> reviewerIds) {
        TicketUpdateRequestBuilder builder = TicketUpdateRequestBuilder.resending(ticket);
        if (status != null) {
            builder.status(status);
        }
        if (assigneeIds != null) {
            builder.assigneeIds(assigneeIds);
        }
        if (reviewerIds != null) {
            builder.reviewerIds(reviewerIds);
        }
        return builder.build();
    }

    private Ticket storedDrillWithText() {
        Ticket ticket = storedTicket(TicketStatus.IN_PROGRESS);
        ticket.setType(TicketType.DRILL);
        ticket.setDrill(TicketDrill.builder().type(TicketDrillType.PROCEDURE_TEST).runbookId(UUID.randomUUID())
                .scenario("Server deleted").successCriteria("All rows are back").build());
        return ticket;
    }

    private static TicketUpdateRequest drillRequest(Ticket ticket, String scenario, String successCriteria,
                                                    TicketDrillOutcome outcome) {
        return TicketUpdateRequestBuilder.resending(ticket)
                .drill(new TicketDrillRequest(TicketDrillType.PROCEDURE_TEST, ticket.getDrill().getRunbookId(), null,
                        null, null, null, null, null, null, scenario, successCriteria, outcome))
                .build();
    }

    private static TicketUpdateRequest textRequest(Ticket ticket, String title, String description) {
        TicketUpdateRequestBuilder builder = TicketUpdateRequestBuilder.resending(ticket);
        if (title != null) {
            builder.title(title);
        }
        if (description != null) {
            builder.description(description);
        }
        return builder.build();
    }

    private static User user(UserKind kind) {
        return User.builder().id(UUID.randomUUID()).kind(kind).build();
    }
}
