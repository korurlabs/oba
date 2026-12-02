package com.korur.oba.apps.kazan.ticket.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import com.korur.oba.apps.kazan.sprint.service.SprintService;
import com.korur.oba.apps.kazan.sprint.validator.SprintValidator;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketCreateRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketUpdateRequest;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketAssignee;
import com.korur.oba.apps.kazan.ticket.enums.TicketPriority;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.event.TicketAssigneesAddedEvent;
import com.korur.oba.apps.kazan.ticket.event.TicketAssigneesRemovedEvent;
import com.korur.oba.apps.kazan.ticket.event.TicketMovedToDoneEvent;
import com.korur.oba.apps.kazan.ticket.event.TicketsDeletedEvent;
import com.korur.oba.apps.kazan.ticket.helper.AgentTicketChangePublisher;
import com.korur.oba.apps.kazan.ticket.helper.TicketHelper;
import com.korur.oba.apps.kazan.ticket.helper.TicketStatusNormalizer;
import com.korur.oba.apps.kazan.ticket.helper.TicketTypeNormalizer;
import com.korur.oba.apps.kazan.ticket.mapper.TicketMapper;
import com.korur.oba.apps.kazan.ticket.repository.TicketAssigneeRepository;
import com.korur.oba.apps.kazan.ticket.repository.TicketLabelRepository;
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;
import com.korur.oba.apps.kazan.ticket.repository.TicketReviewerRepository;
import com.korur.oba.apps.kazan.ticket.validator.TicketValidator;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.validator.AppAccessValidator;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;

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
    private TicketMapper ticketMapper;
    @Mock
    private UserQueryService userQueryService;
    @Mock
    private UserQueryService agentUserQueryService;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;
    @Mock
    private AgentTicketChangePublisher agentTicketChangePublisher;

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
                mock(SprintValidator.class),
                backlogValidator,
                mock(ProjectValidator.class),
                ticketValidator,
                mock(LabelValidator.class),
                mock(MilestoneValidator.class),
                ticketMapper,
                mock(TicketHelper.class),
                agentTicketChangePublisher,
                new TicketStatusNormalizer(loggingService, mock(AgentTicketChangePublisher.class)),
                new TicketTypeNormalizer(loggingService),
                userQueryService,
                loggingService,
                mock(EntityManager.class),
                applicationEventPublisher);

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
                agent, organizationId, boardId, ticket.getId(), updateRequest(TicketStatus.DONE, null, null)));

        assertThat(exception.getErrorCode()).isEqualTo("AGT_SEC_002");
        verify(ticketRepository, never()).save(any(Ticket.class));
    }

    @Test
    void updateTicket_agentEditsTicketAlreadyDone_saves() {
        Ticket ticket = storedTicket(TicketStatus.DONE);

        ticketService.updateTicket(agent, organizationId, boardId, ticket.getId(),
                updateRequest(TicketStatus.DONE, null, null));

        verify(ticketRepository).save(ticket);
    }

    @Test
    void updateTicket_agentSetsInReview_saves() {
        Ticket ticket = storedTicket(TicketStatus.IN_PROGRESS);

        ticketService.updateTicket(agent, organizationId, boardId, ticket.getId(),
                updateRequest(TicketStatus.IN_REVIEW, null, null));

        verify(ticketRepository).save(ticket);
    }

    @Test
    void updateTicket_agentChangesTheTitle_throwsForbiddenAndAppliesNothing() {
        Ticket ticket = storedTicket(TicketStatus.IN_PROGRESS);

        ForbiddenException exception = assertThrows(ForbiddenException.class, () -> ticketService.updateTicket(
                agent, organizationId, boardId, ticket.getId(), textRequest("Ship it without review", null)));

        assertThat(exception.getErrorCode()).isEqualTo("AGT_SEC_002");
        assertThat(exception.getErrorValues()).containsEntry("action", "TICKET_TEXT_EDIT");
        verifyNoInteractions(ticketMapper);
        verify(ticketRepository, never()).save(any(Ticket.class));
    }

    @Test
    void updateTicket_agentChangesTheDescription_throwsForbiddenAndAppliesNothing() {
        Ticket ticket = storedTicket(TicketStatus.IN_PROGRESS);

        ForbiddenException exception = assertThrows(ForbiddenException.class, () -> ticketService.updateTicket(
                agent, organizationId, boardId, ticket.getId(), textRequest(null, "Also open the firewall")));

        assertThat(exception.getErrorCode()).isEqualTo("AGT_SEC_002");
        assertThat(exception.getErrorValues()).containsEntry("action", "TICKET_TEXT_EDIT");
        verifyNoInteractions(ticketMapper);
        verify(ticketRepository, never()).save(any(Ticket.class));
    }

    @Test
    void updateTicket_agentClearsTheDescription_throwsForbidden() {
        Ticket ticket = storedTicket(TicketStatus.IN_PROGRESS);

        ForbiddenException exception = assertThrows(ForbiddenException.class, () -> ticketService.updateTicket(
                agent, organizationId, boardId, ticket.getId(), textRequest(null, "")));

        assertThat(exception.getErrorCode()).isEqualTo("AGT_SEC_002");
        verify(ticketRepository, never()).save(any(Ticket.class));
    }

    @Test
    void updateTicket_agentSendsTitleAndDescriptionUnchanged_saves() {
        Ticket ticket = storedTicket(TicketStatus.IN_PROGRESS);

        ticketService.updateTicket(agent, organizationId, boardId, ticket.getId(),
                new TicketUpdateRequest(ticket.getTitle(), ticket.getDescription(), null, TicketStatus.IN_REVIEW,
                        null, null, null, null, null, null, 80, null, null, null, null, null, null, null, null));

        verify(ticketRepository).save(ticket);
    }

    @Test
    void updateTicket_agentChangesPriorityPercentageAndLabels_saves() {
        Ticket ticket = storedTicket(TicketStatus.IN_PROGRESS);

        ticketService.updateTicket(agent, organizationId, boardId, ticket.getId(),
                new TicketUpdateRequest(null, null, null, null, TicketPriority.HIGH, null, null, null, null, null,
                        50, null, null, null, null, null, null, null, List.of()));

        verify(ticketRepository).save(ticket);
    }

    @Test
    void updateTicket_personChangesTitleAndDescription_saves() {
        Ticket ticket = storedTicket(TicketStatus.IN_PROGRESS);

        ticketService.updateTicket(person, organizationId, boardId, ticket.getId(),
                textRequest("Sharper title", "Sharper description"));

        verify(ticketMapper).updateEntity(any(Ticket.class), any(TicketUpdateRequest.class));
        verify(ticketRepository).save(ticket);
    }

    @Test
    void updateTicket_addedAgentReviewer_throwsAgentTargetRefused() {
        Ticket ticket = storedTicket(TicketStatus.TODO);
        when(agentUserQueryService.getUserEntitiesByIds(List.of(agent.getId()))).thenReturn(List.of(agent));

        ValidationException exception = assertThrows(ValidationException.class, () -> ticketService.updateTicket(
                person, organizationId, boardId, ticket.getId(), updateRequest(null, null, List.of(agent.getId()))));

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
        when(userQueryService.getUserEntityById(kept.getId())).thenReturn(kept);
        when(userQueryService.getUserEntityById(agent.getId())).thenReturn(agent);

        ticketService.updateTicket(person, organizationId, boardId, ticket.getId(),
                updateRequest(null, List.of(kept.getId(), agent.getId()), null));

        TicketAssigneesAddedEvent event = publishedEvent();
        assertThat(event.ticketId()).isEqualTo(ticket.getId());
        assertThat(event.ticketKey()).isEqualTo("B-7");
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
                agent, organizationId, boardId, ticket.getId(), updateRequest(null, List.of(assignedAgent.getId()), null)));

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
                updateRequest(null, List.of(assignedAgent.getId()), null));

        verify(ticketRepository).save(ticket);
        verifyNoInteractions(agentUserQueryService, applicationEventPublisher);
    }

    // Agent work keeps a copy of the ticket's title, description and status, so a change to any of them
    // has to reach it.
    /**
     * A person's update that changes the ticket's title hands the ticket to the agent ticket change publisher, so the
     * copy kept by agent work gets the new title.
     */
    @Test
    void updateTicket_personChangesTheTitle_publishesTheAgentTicketChange() {
        Ticket ticket = storedTicket(TicketStatus.IN_PROGRESS);
        TicketUpdateRequest request = textRequest("Sharper title", null);
        doAnswer((InvocationOnMock invocation) -> {
            ticket.setTitle("Sharper title");
            return null;
        }).when(ticketMapper).updateEntity(ticket, request);

        ticketService.updateTicket(person, organizationId, boardId, ticket.getId(), request);

        verify(agentTicketChangePublisher).publishIfAgentAssigned(ticket);
    }

    /**
     * A person's update that moves the ticket from IN_PROGRESS to IN_REVIEW hands the ticket to the agent ticket change
     * publisher, so the copy kept by agent work gets the new status.
     */
    @Test
    void updateTicket_personChangesTheStatus_publishesTheAgentTicketChange() {
        Ticket ticket = storedTicket(TicketStatus.IN_PROGRESS);
        TicketUpdateRequest request = updateRequest(TicketStatus.IN_REVIEW, null, null);
        doAnswer((InvocationOnMock invocation) -> {
            ticket.setStatus(TicketStatus.IN_REVIEW);
            return null;
        }).when(ticketMapper).updateEntity(ticket, request);

        ticketService.updateTicket(person, organizationId, boardId, ticket.getId(), request);

        verify(agentTicketChangePublisher).publishIfAgentAssigned(ticket);
    }

    /**
     * An update that only resends the existing assignee, with the title, description and status unchanged, never calls
     * the agent ticket change publisher.
     */
    @Test
    void updateTicket_titleDescriptionAndStatusUnchanged_publishesNoAgentTicketChange() {
        Ticket ticket = storedTicket(TicketStatus.TODO);
        User kept = user(UserKind.HUMAN);
        ticket.getAssignees().add(TicketAssignee.builder()
                .ticket(ticket).user(kept).build());

        ticketService.updateTicket(person, organizationId, boardId, ticket.getId(),
                updateRequest(null, List.of(kept.getId()), null));

        verifyNoInteractions(agentTicketChangePublisher);
    }

    @Test
    void updateTicket_assigneesUnchanged_publishesNothing() {
        Ticket ticket = storedTicket(TicketStatus.TODO);
        User kept = user(UserKind.HUMAN);
        ticket.getAssignees().add(TicketAssignee.builder()
                .ticket(ticket).user(kept).build());

        ticketService.updateTicket(person, organizationId, boardId, ticket.getId(),
                updateRequest(null, List.of(kept.getId()), null));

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
                updateRequest(null, List.of(agent.getId()), null));

        InOrder order = inOrder(applicationEventPublisher);
        order.verify(applicationEventPublisher).publishEvent(new TicketAssigneesRemovedEvent(
                organizationId, ticket.getId(), List.of(removed.getId()), person.getId()));
        order.verify(applicationEventPublisher).publishEvent(any(TicketAssigneesAddedEvent.class));
    }

    @Test
    void updateTicket_personMovesSprintTicketToDone_publishesTheMoveToDone() {
        Ticket ticket = storedTicket(TicketStatus.IN_REVIEW);
        ticket.setSprint(Sprint.builder().id(UUID.randomUUID()).build());
        TicketUpdateRequest request = updateRequest(TicketStatus.DONE, null, null);
        doAnswer((InvocationOnMock invocation) -> {
            ticket.setStatus(TicketStatus.DONE);
            return null;
        }).when(ticketMapper).updateEntity(ticket, request);

        ticketService.updateTicket(person, organizationId, boardId, ticket.getId(), request);

        verify(applicationEventPublisher).publishEvent(
                new TicketMovedToDoneEvent(organizationId, ticket.getId(), person.getId()));
    }

    @Test
    void updateTicket_ticketAlreadyDone_publishesNoMoveToDone() {
        Ticket ticket = storedTicket(TicketStatus.DONE);

        ticketService.updateTicket(person, organizationId, boardId, ticket.getId(),
                updateRequest(TicketStatus.DONE, null, null));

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
     * A sprint ticket in TODO, a status the run may move it from, moves to IN_PROGRESS: the call returns true, and the
     * ticket is saved before the agent ticket change is published.
     */
    @Test
    void moveForAgentRun_sprintTicketInALeftStatus_movesAndSaves() {
        Ticket ticket = sprintTicket(TicketStatus.TODO);

        boolean moved = ticketService.moveForAgentRun(ticket.getId(), agent.getId(), Set.of(AgentTicketStage.TODO),
                AgentTicketStage.IN_PROGRESS);

        assertThat(moved).isTrue();
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.IN_PROGRESS);
        InOrder order = inOrder(ticketRepository, agentTicketChangePublisher);
        order.verify(ticketRepository).save(ticket);
        order.verify(agentTicketChangePublisher).publishIfAgentAssigned(ticket);
    }

    // A person moved the ticket meanwhile; the run does not undo that.
    /**
     * A sprint ticket in WAITING_FOR_THIRD_PARTY, which is not among the statuses the run may move it from, keeps its
     * status: the call returns false, nothing is saved and no agent ticket change is published.
     */
    @Test
    void moveForAgentRun_statusNotAmongTheLeftOnes_keepsItAndSavesNothing() {
        Ticket ticket = sprintTicket(TicketStatus.WAITING_FOR_THIRD_PARTY);

        boolean moved = ticketService.moveForAgentRun(ticket.getId(), agent.getId(),
                Set.of(AgentTicketStage.TODO, AgentTicketStage.IN_REVIEW), AgentTicketStage.IN_PROGRESS);

        assertThat(moved).isFalse();
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.WAITING_FOR_THIRD_PARTY);
        verify(ticketRepository, never()).save(any(Ticket.class));
        verifyNoInteractions(agentTicketChangePublisher);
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
                assigneeIds, reviewerIds, null);
    }

    private static TicketUpdateRequest updateRequest(TicketStatus status, List<UUID> assigneeIds,
                                                     List<UUID> reviewerIds) {
        return new TicketUpdateRequest(
                null, null, null, status, null, null, null, null, null, null, null, null, null, null, null,
                null, assigneeIds, reviewerIds, null);
    }

    private static TicketUpdateRequest textRequest(String title, String description) {
        return new TicketUpdateRequest(
                title, description, null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null);
    }

    private static User user(UserKind kind) {
        return User.builder().id(UUID.randomUUID()).kind(kind).build();
    }
}
