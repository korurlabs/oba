package com.korur.oba.apps.kazan.ticket.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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
import static org.mockito.ArgumentMatchers.eq;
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
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backlog.entity.Backlog;
import com.korur.oba.apps.kazan.backlog.validator.BacklogValidator;
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.board.repository.BoardRepository;
import com.korur.oba.apps.kazan.board.service.BoardAccessService;
import com.korur.oba.apps.kazan.board.service.BoardQueryService;
import com.korur.oba.apps.kazan.board.validator.BoardValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.systemactor.entity.SystemActor;
import com.korur.oba.apps.kazan.systemactor.enums.SystemActorType;
import com.korur.oba.apps.kazan.ticket.dto.command.IncidentReport;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.enums.IncidentOutcome;
import com.korur.oba.apps.kazan.ticket.event.IncidentOpenedEvent;
import com.korur.oba.apps.kazan.ticket.enums.MissionRank;
import com.korur.oba.apps.kazan.ticket.enums.TicketPriority;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.helper.TicketStatusNormalizer;
import com.korur.oba.apps.kazan.ticket.helper.TicketTypeNormalizer;
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.apps.kazan.ticket.validator.TicketDrillValidator;
import com.korur.oba.apps.kazan.ticket.validator.TicketExpirationValidator;
import com.korur.oba.apps.kazan.ticket.validator.TicketLinkValidator;
import com.korur.oba.connect.azure.service.BlobUrlRewriter;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.apps.kazan.board.service.BoardMemberQueryService;
import com.korur.oba.apps.kazan.comment.repository.CommentRepository;
import com.korur.oba.apps.kazan.label.validator.LabelValidator;
import com.korur.oba.apps.kazan.milestone.validator.MilestoneValidator;
import com.korur.oba.apps.kazan.project.validator.ProjectValidator;
import com.korur.oba.apps.kazan.sprint.service.SprintQueryService;
import com.korur.oba.apps.kazan.sprint.service.SprintService;
import com.korur.oba.apps.kazan.sprint.validator.SprintValidator;
import com.korur.oba.apps.kazan.ticket.helper.TicketCreationHelper;
import com.korur.oba.apps.kazan.ticket.helper.TicketHelper;
import com.korur.oba.apps.kazan.ticket.mapper.TicketMapper;
import com.korur.oba.apps.kazan.ticket.repository.TicketAssigneeRepository;
import com.korur.oba.apps.kazan.ticket.repository.TicketLabelRepository;
import com.korur.oba.apps.kazan.ticket.repository.TicketReviewerRepository;
import com.korur.oba.apps.kazan.ticket.validator.TicketValidator;
import com.korur.oba.shrine.access.validator.AppAccessValidator;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.mention.service.MentionService;

@ExtendWith(MockitoExtension.class)
class TicketServiceImplIncidentUnitTest {

    private final UUID organizationId = UUID.randomUUID();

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
    private BacklogValidator backlogValidator;

    @Mock
    private TicketStatusNormalizer ticketStatusNormalizer;

    @Mock
    private TicketTypeNormalizer ticketTypeNormalizer;

    @Mock
    private LoggingService loggingService;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @Mock
    private AgentValidator agentValidator;

    @Mock
    private TicketQueryService ticketQueryService;

    @Mock
    private TicketDrillValidator ticketDrillValidator;

    @Mock
    private TicketLinkValidator ticketLinkValidator;

    private TicketServiceImpl ticketServiceImpl;

    private UUID boardId;
    private Board board;
    private Backlog backlog;
    private SystemActor actor;
    private IncidentReport report;

    @BeforeEach
    void setUp() {
        // The service stores incident tickets through the real creation helper, so the saved ticket is checked.
        TicketCreationHelper ticketCreationHelper = new TicketCreationHelper(boardRepository, ticketRepository,
                ticketStatusNormalizer, ticketTypeNormalizer);
        ticketServiceImpl = new TicketServiceImpl(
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
                mock(AppAccessValidator.class),
                agentValidator,
                mock(SprintService.class),
                mock(SprintQueryService.class),
                mock(SprintValidator.class),
                backlogValidator,
                mock(ProjectValidator.class),
                mock(TicketValidator.class),
                mock(LabelValidator.class),
                mock(MilestoneValidator.class),
                ticketLinkValidator,
                mock(TicketMapper.class),
                ticketQueryService,
                ticketDrillValidator,
                mock(TicketExpirationValidator.class),
                mock(TicketHelper.class),
                ticketCreationHelper,
                ticketStatusNormalizer,
                ticketTypeNormalizer,
                mock(UserQueryService.class),
                mock(BlobUrlRewriter.class),
                loggingService,
                mock(EntityManager.class),
                applicationEventPublisher,
                mock(MentionService.class));
        boardId = UUID.randomUUID();
        board = Board.builder().prefix("OPS").build();
        board.setId(boardId);
        board.setOrganizationId(organizationId);
        lenient().when(boardValidator.ensureBoardInOrganization(organizationId, boardId)).thenReturn(board);
        backlog = Backlog.builder().build();
        actor = SystemActor.builder().name("Alertmanager").type(SystemActorType.ALERTMANAGER).build();
        actor.setId(UUID.randomUUID());
        report = new IncidentReport("fp1", "KeycloakDown: down", "details");
    }

    private void stubBoardAndBacklog() {
        when(backlogValidator.ensureBacklogExistsByBoardId(boardId)).thenReturn(backlog);
        when(boardQueryService.lockForUpdate(boardId)).thenReturn(board);
    }

    private void stubOpenTicketLookup(Optional<Ticket> result) {
        when(ticketRepository.findFirstByBoard_IdAndIncident_IncidentKeyAndStatusNotOrderByCreatedAtDesc(
                boardId, "fp1", TicketStatus.DONE)).thenReturn(result);
    }

    @Test
    void reportIncident_openTicketExists_returnsIgnoredAndSavesNothing() {
        stubBoardAndBacklog();
        Ticket open = Ticket.builder().key("OPS-3").type(TicketType.INCIDENT).build();
        stubOpenTicketLookup(Optional.of(open));

        IncidentOutcome outcome = ticketServiceImpl.reportIncident(actor, organizationId, boardId, null, report, true);

        assertThat(outcome).isEqualTo(IncidentOutcome.IGNORED);
        verify(ticketRepository, never()).save(any());
        verify(boardRepository, never()).incrementAndGetTicketCounter(any());
        verify(boardAccessService, never()).verifyBoardAccess(eq(organizationId), any(), any(), any());
    }

    @Test
    void reportIncident_creationNotAllowed_returnsIgnoredAndSavesNothing() {
        stubBoardAndBacklog();
        stubOpenTicketLookup(Optional.empty());

        IncidentOutcome outcome = ticketServiceImpl.reportIncident(actor, organizationId, boardId, null, report, false);

        assertThat(outcome).isEqualTo(IncidentOutcome.IGNORED);
        verify(ticketRepository, never()).save(any());
        verify(boardRepository, never()).incrementAndGetTicketCounter(any());
    }

    @Test
    void reportIncident_noOpenTicketAndAllowed_createsP1IncidentInBacklog() {
        stubBoardAndBacklog();
        stubOpenTicketLookup(Optional.empty());
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(boardRepository.incrementAndGetTicketCounter(boardId)).thenReturn(7L);

        IncidentOutcome outcome = ticketServiceImpl.reportIncident(actor, organizationId, boardId, null, report, true);

        assertThat(outcome).isEqualTo(IncidentOutcome.CREATED);
        ArgumentCaptor<Ticket> saved = ArgumentCaptor.forClass(Ticket.class);
        verify(ticketRepository).save(saved.capture());
        Ticket ticket = saved.getValue();
        assertThat(ticket.getType()).isEqualTo(TicketType.INCIDENT);
        assertThat(ticket.getPriority()).isEqualTo(TicketPriority.P1);
        assertThat(ticket.getStatus()).isEqualTo(TicketStatus.TODO);
        assertThat(ticket.getKey()).isEqualTo("OPS-7");
        assertThat(ticket.getTitle()).isEqualTo("KeycloakDown: down");
        assertThat(ticket.getDescription()).isEqualTo("details");
        assertThat(ticket.getBoard()).isSameAs(board);
        assertThat(ticket.getBacklog()).isSameAs(backlog);
        assertThat(ticket.getCreatedBySystemActor()).isSameAs(actor);
        assertThat(ticket.getIncident().getIncidentKey()).isEqualTo("fp1");
        assertThat(ticket.getIncident().getPlaybookId()).isNull();
        assertThat(ticket.getCreatedBy()).isNull();
    }

    @Test
    @DisplayName("A new incident opened through a route with a playbook is worked by that playbook")
    void reportIncident_routeWithPlaybook_storesThePlaybookOnTheIncident() {
        // Arrange: no open incident with this key yet.
        stubBoardAndBacklog();
        stubOpenTicketLookup(Optional.empty());
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(boardRepository.incrementAndGetTicketCounter(boardId)).thenReturn(7L);
        UUID playbookId = UUID.randomUUID();

        // Act: the alert reports the incident with the route's playbook.
        ticketServiceImpl.reportIncident(actor, organizationId, boardId, playbookId, report, true);

        // Assert: the saved incident names the playbook and has no assignee.
        ArgumentCaptor<Ticket> saved = ArgumentCaptor.forClass(Ticket.class);
        verify(ticketRepository).save(saved.capture());
        assertThat(saved.getValue().getIncident().getPlaybookId()).isEqualTo(playbookId);
        assertThat(saved.getValue().getAssignees()).isNullOrEmpty();
    }

    @Test
    @DisplayName("A repeated alert of an open incident writes nothing, so the playbook of the open incident stays")
    void reportIncident_repeatedAlertWithPlaybook_savesNothing() {
        // Arrange: an open incident with this key exists.
        stubBoardAndBacklog();
        stubOpenTicketLookup(Optional.of(Ticket.builder().key("OPS-3").type(TicketType.INCIDENT).build()));

        // Act: the alert fires again through a route with a playbook.
        IncidentOutcome outcome = ticketServiceImpl.reportIncident(actor, organizationId, boardId, UUID.randomUUID(),
                report, true);

        // Assert: nothing is saved.
        assertThat(outcome).isEqualTo(IncidentOutcome.IGNORED);
        verify(ticketRepository, never()).save(any());
    }

    @Test
    void reportIncident_newIncident_storesMissionRankM() {
        stubBoardAndBacklog();
        stubOpenTicketLookup(Optional.empty());
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(boardRepository.incrementAndGetTicketCounter(boardId)).thenReturn(7L);

        ticketServiceImpl.reportIncident(actor, organizationId, boardId, null, report, true);

        ArgumentCaptor<Ticket> saved = ArgumentCaptor.forClass(Ticket.class);
        verify(ticketRepository).save(saved.capture());
        assertThat(saved.getValue().getMissionRank()).isEqualTo(MissionRank.M);
    }

    @Test
    void reportIncident_newIncident_publishesTheP1IncidentWithoutAnActor() {
        stubBoardAndBacklog();
        stubOpenTicketLookup(Optional.empty());
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(boardRepository.incrementAndGetTicketCounter(boardId)).thenReturn(7L);
        board.setName("Operations");

        ticketServiceImpl.reportIncident(actor, organizationId, boardId, null, report, true);

        ArgumentCaptor<IncidentOpenedEvent> published = ArgumentCaptor.forClass(IncidentOpenedEvent.class);
        verify(applicationEventPublisher).publishEvent(published.capture());
        IncidentOpenedEvent event = published.getValue();
        assertThat(event.organizationId()).isEqualTo(organizationId);
        assertThat(event.boardId()).isEqualTo(boardId);
        assertThat(event.boardName()).isEqualTo("Operations");
        assertThat(event.ticketKey()).isEqualTo("OPS-7");
        assertThat(event.title()).isEqualTo("KeycloakDown: down");
        assertThat(event.priority()).isEqualTo(TicketPriority.P1);
        assertThat(event.actorId()).isNull();
    }

    @Test
    void reportIncident_openTicketExists_publishesNothing() {
        stubBoardAndBacklog();
        stubOpenTicketLookup(Optional.of(Ticket.builder().key("OPS-3").type(TicketType.INCIDENT).build()));

        ticketServiceImpl.reportIncident(actor, organizationId, boardId, null, report, true);

        verify(applicationEventPublisher, never()).publishEvent(any(IncidentOpenedEvent.class));
    }

    @Test
    void reportIncident_validatesThenLocksThenLooksUp() {
        stubBoardAndBacklog();
        stubOpenTicketLookup(Optional.empty());
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(boardRepository.incrementAndGetTicketCounter(boardId)).thenReturn(1L);

        ticketServiceImpl.reportIncident(actor, organizationId, boardId, null, report, true);

        InOrder order = inOrder(boardValidator, backlogValidator, boardQueryService, ticketRepository);
        order.verify(boardValidator).ensureBoardInOrganization(organizationId, boardId);
        order.verify(backlogValidator).ensureBacklogExistsByBoardId(boardId);
        order.verify(boardQueryService).lockForUpdate(boardId);
        order.verify(ticketRepository).findFirstByBoard_IdAndIncident_IncidentKeyAndStatusNotOrderByCreatedAtDesc(
                boardId, "fp1", TicketStatus.DONE);
    }

    @Test
    void reportIncident_boardMissingOrOfAnotherOrganization_throwsNotFoundAndSavesNothing() {
        // The board check takes the reporter's organization, and refuses a missing board and a
        // board of another organization alike.
        when(boardValidator.ensureBoardInOrganization(organizationId, boardId))
                .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_BOARD_FOUND));

        assertThatThrownBy(() -> ticketServiceImpl.reportIncident(actor, organizationId, boardId, null, report, true))
                .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                        assertThat(exception.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.NOT_BOARD_FOUND.getCode()));

        verifyNoInteractions(boardQueryService, ticketRepository, backlogValidator);
    }

    @Test
    void reportIncident_backlogNotFound_throwsAndSavesNothing() {
        when(backlogValidator.ensureBacklogExistsByBoardId(boardId))
                .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_BACKLOG_FOUND));

        assertThatThrownBy(() -> ticketServiceImpl.reportIncident(actor, organizationId, boardId, null, report, true))
                .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                        assertThat(exception.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.NOT_BACKLOG_FOUND.getCode()));

        verifyNoInteractions(boardQueryService, ticketRepository);
    }

    @Test
    void reportIncident_lockFindsNoBoard_propagatesAndSavesNothing() {
        when(backlogValidator.ensureBacklogExistsByBoardId(boardId)).thenReturn(backlog);
        when(boardQueryService.lockForUpdate(boardId))
                .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_BOARD_FOUND));

        assertThatThrownBy(() -> ticketServiceImpl.reportIncident(actor, organizationId, boardId, null, report, true))
                .isInstanceOf(NotFoundException.class);

        verifyNoInteractions(ticketRepository);
    }

    @Test
    void reportIncident_always_neverChecksBoardAccess() {
        stubBoardAndBacklog();
        stubOpenTicketLookup(Optional.empty());
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(boardRepository.incrementAndGetTicketCounter(boardId)).thenReturn(2L);

        ticketServiceImpl.reportIncident(actor, organizationId, boardId, null, report, true);

        verifyNoInteractions(boardAccessService);
    }
}
