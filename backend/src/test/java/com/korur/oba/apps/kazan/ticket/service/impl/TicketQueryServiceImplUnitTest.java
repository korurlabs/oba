package com.korur.oba.apps.kazan.ticket.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.springframework.data.domain.Sort;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

// 3. Java SDK
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Root;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.korur.oba.apps.kazan.backlog.entity.Backlog;
import com.korur.oba.apps.kazan.board.entity.Board;
// 4. Internal
import com.korur.oba.apps.kazan.board.enums.BoardMemberRole;
import com.korur.oba.apps.kazan.board.helper.BoardHelper;
import com.korur.oba.apps.kazan.board.service.BoardAccessService;
import com.korur.oba.apps.kazan.board.service.BoardMemberQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.apps.kazan.playbook.service.PlaybookQueryService;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.apps.kazan.runbook.service.RunbookQueryService;
import com.korur.oba.apps.kazan.sprint.service.SprintQueryService;
import com.korur.oba.apps.kazan.ticket.dto.internal.TicketComplianceLinksInternal;
import com.korur.oba.apps.kazan.ticket.dto.request.AllTicketQueryRequest;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketQueryRequest;
import com.korur.oba.apps.kazan.ticket.dto.response.AllTicketListResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.HomeSummaryResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketDetailResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketDrillResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketListResponse;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketDrill;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketIncident;
import com.korur.oba.apps.kazan.ticket.enums.TicketDrillType;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.helper.TicketComplianceLinkReader;
import com.korur.oba.apps.kazan.ticket.mapper.TicketMapper;
import com.korur.oba.apps.kazan.ticket.entity.TicketAssignee;
import com.korur.oba.apps.kazan.ticket.repository.TicketAssigneeRepository;
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;
import com.korur.oba.apps.kazan.ticket.specification.TicketSpecification;
import com.korur.oba.apps.kazan.ticket.validator.TicketValidator;
import com.korur.oba.dojo.exception.enums.ExceptionNotFoundError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.service.AgentTicketRunReader;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.dojo.dto.SortResolver;

@ExtendWith(MockitoExtension.class)
class TicketQueryServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private TicketRepository ticketRepository;

    @Mock
    private TicketValidator ticketValidator;

    @Mock
    private TicketMapper ticketMapper;

    @Mock
    private BoardHelper boardHelper;

    @Mock
    private BoardMemberQueryService boardMemberQueryService;

    @Mock
    private BoardAccessService boardAccessService;

    @Mock
    private SprintQueryService sprintQueryService;

    @Mock
    private TicketAssigneeRepository ticketAssigneeRepository;

    @Mock
    private LoggingService loggingService;

    @Spy
    private SortResolver sortResolver = new SortResolver(new LoggingService());

    @Mock
    private RunbookQueryService runbookQueryService;

    @Mock
    private PlaybookQueryService playbookQueryService;

    @Mock
    private TicketComplianceLinkReader ticketComplianceLinkReader;

    @Mock
    private AgentTicketRunReader agentTicketRunReader;

    @InjectMocks
    private TicketQueryServiceImpl ticketQueryServiceImpl;

    @Nested
    class ListTickets {

        @Test
        void userIsNotBoardMember_throwsNotFoundException() {
            // Arrange
            UUID boardId = UUID.randomUUID();

            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            TicketQueryRequest queryRequest = new TicketQueryRequest();

            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.VIEWER))
                    .thenThrow(new NotFoundException(ExceptionNotFoundError.RESOURCE_FOUND));

            // Act & Assert
            assertThrows(NotFoundException.class, () ->
                    ticketQueryServiceImpl.listTickets(user, organizationId, boardId, queryRequest));
        }

        @Test
        void userIsBoardMember_returnsTicketList() {
            // Arrange
            UUID boardId = UUID.randomUUID();
            UUID ticketId = UUID.randomUUID();

            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            Board board = Board.builder().id(boardId).build();

            Ticket ticket = Ticket.builder()
                    .title("Fix bug")
                    .key("B-1")
                    .type(TicketType.FEATURE)
                    .createdBy(user)
                    .board(board)
                    .build();
            ticket.setId(ticketId);

            TicketQueryRequest queryRequest = new TicketQueryRequest();

            TicketListResponse expectedResponse = mock(TicketListResponse.class);

            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.VIEWER)).thenReturn(board);
            doNothing().when(ticketValidator).ensureTicketHasCorrectPlacement(
                    queryRequest.getSprintId(), queryRequest.getBacklogId());
            when(ticketRepository.findAll(any(Specification.class), any(Sort.class)))
                    .thenReturn(List.of(ticket));
            when(ticketMapper.toListResponses(organizationId, user.getId(), List.of(ticket)))
                    .thenReturn(List.of(expectedResponse));

            // Act
            List<TicketListResponse> result = ticketQueryServiceImpl.listTickets(user, organizationId, boardId, queryRequest);

            // Assert
            assertThat(result).containsExactly(expectedResponse);
            verify(boardAccessService).verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.VIEWER);
            verify(ticketValidator).ensureTicketHasCorrectPlacement(
                    queryRequest.getSprintId(), queryRequest.getBacklogId());
        }

        @Test
        void includeAllBoards_true_noRelatedBoards_onlyPrimaryBoardSentToSpecification() {
            // Arrange
            UUID boardId = UUID.randomUUID();

            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            Board board = Board.builder().id(boardId).build();

            TicketQueryRequest queryRequest = new TicketQueryRequest();
            queryRequest.setSprintId(UUID.randomUUID());
            queryRequest.setIncludeAllBoards(true);

            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.VIEWER))
                    .thenReturn(board);
            doNothing().when(ticketValidator).ensureTicketHasCorrectPlacement(any(), any());
            when(boardHelper.resolveRelatedBoardEntities(board, user.getId()))
                    .thenReturn(Collections.emptyList());
            when(ticketRepository.findAll(any(Specification.class), any(Sort.class)))
                    .thenReturn(List.of());

            // Act
            List<TicketListResponse> result = ticketQueryServiceImpl.listTickets(user, organizationId, boardId, queryRequest);

            // Assert
            assertNotNull(result);
            verify(boardHelper).resolveRelatedBoardEntities(board, user.getId());
            verify(ticketRepository).findAll(any(Specification.class), any(Sort.class));
        }

        @Test
        void includeAllBoards_true_withRelatedBoards_primaryAndRelatedBoardsIncluded() {
            // Arrange
            UUID boardId = UUID.randomUUID();
            UUID childBoardId = UUID.randomUUID();

            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            Board board = Board.builder().id(boardId).build();
            Board childBoard = Board.builder().id(childBoardId).build();

            TicketQueryRequest queryRequest = new TicketQueryRequest();
            queryRequest.setSprintId(UUID.randomUUID());
            queryRequest.setIncludeAllBoards(true);

            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.VIEWER))
                    .thenReturn(board);
            doNothing().when(ticketValidator).ensureTicketHasCorrectPlacement(any(), any());
            when(boardHelper.resolveRelatedBoardEntities(board, user.getId()))
                    .thenReturn(List.of(childBoard));
            when(ticketRepository.findAll(any(Specification.class), any(Sort.class)))
                    .thenReturn(List.of());

            // Act
            List<TicketListResponse> result = ticketQueryServiceImpl.listTickets(user, organizationId, boardId, queryRequest);

            // Assert
            assertNotNull(result);
            verify(boardHelper).resolveRelatedBoardEntities(board, user.getId());
            verify(ticketRepository).findAll(any(Specification.class), any(Sort.class));
        }

        @Test
        void includeAllBoards_false_resolveRelatedBoardEntitiesNotCalled() {
            // Arrange
            UUID boardId = UUID.randomUUID();

            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            Board board = Board.builder().id(boardId).build();

            TicketQueryRequest queryRequest = new TicketQueryRequest();
            queryRequest.setSprintId(UUID.randomUUID());
            queryRequest.setIncludeAllBoards(false);

            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.VIEWER))
                    .thenReturn(board);
            doNothing().when(ticketValidator).ensureTicketHasCorrectPlacement(any(), any());
            when(ticketRepository.findAll(any(Specification.class), any(Sort.class)))
                    .thenReturn(List.of());

            // Act
            ticketQueryServiceImpl.listTickets(user, organizationId, boardId, queryRequest);

            // Assert
            verifyNoInteractions(boardHelper);
        }
    }

    @Nested
    class ListAllTickets {

        @Test
        void userIsNotMemberOfAnyBoard_returnsEmptyList() {
            // Arrange
            UUID userId = UUID.randomUUID();
            AllTicketQueryRequest queryRequest = new AllTicketQueryRequest();

            when(boardMemberQueryService.getMemberBoardIds(userId, organizationId)).thenReturn(List.of());

            // Act
            List<AllTicketListResponse> result = ticketQueryServiceImpl.listAllTickets(userId, organizationId, queryRequest);

            // Assert
            assertNotNull(result);
            assertTrue(result.isEmpty());
            verify(boardMemberQueryService).getMemberBoardIds(userId, organizationId);
            verifyNoInteractions(ticketRepository);
        }

        @Test
        void requestedBoardIdsContainNonMemberBoard_intersectionFiltersToMemberOnly() {
            // Arrange
            UUID userId = UUID.randomUUID();
            UUID memberBoardId = UUID.randomUUID();
            UUID nonMemberBoardId = UUID.randomUUID();

            AllTicketQueryRequest queryRequest = new AllTicketQueryRequest();
            queryRequest.setBoardIds(List.of(memberBoardId, nonMemberBoardId));

            when(boardMemberQueryService.getMemberBoardIds(userId, organizationId)).thenReturn(List.of(memberBoardId));
            when(ticketRepository.findAll(any(Specification.class), any(Sort.class)))
                    .thenReturn(List.of());

            // Act
            List<AllTicketListResponse> result = ticketQueryServiceImpl.listAllTickets(userId, organizationId, queryRequest);

            // Assert
            assertNotNull(result);
            verify(boardMemberQueryService).getMemberBoardIds(userId, organizationId);
            verify(ticketRepository).findAll(any(Specification.class), any(Sort.class));
        }

        @Test
        void createdByIdsSet_queriesWithASpecificationFilteringOnTheCreatorOfMemberBoards() {
            // Arrange
            UUID userId = UUID.randomUUID();
            UUID memberBoardId = UUID.randomUUID();
            UUID creatorId = UUID.randomUUID();

            AllTicketQueryRequest queryRequest = new AllTicketQueryRequest();
            queryRequest.setCreatedByIds(List.of(creatorId));

            when(boardMemberQueryService.getMemberBoardIds(userId, organizationId)).thenReturn(List.of(memberBoardId));
            when(ticketRepository.findAll(any(Specification.class), any(Sort.class)))
                    .thenReturn(List.of());

            // Act
            List<AllTicketListResponse> result = ticketQueryServiceImpl.listAllTickets(userId, organizationId, queryRequest);

            // Assert
            assertTrue(result.isEmpty());
            ArgumentCaptor<Specification<Ticket>> specCaptor = ArgumentCaptor.forClass(Specification.class);
            verify(ticketRepository).findAll(specCaptor.capture(), any(Sort.class));
            Root<Ticket> root = mock(Root.class, RETURNS_DEEP_STUBS);
            specCaptor.getValue().toPredicate(root, mock(CriteriaQuery.class), mock(CriteriaBuilder.class));
            verify(root.get("board").get("id")).in(List.of(memberBoardId));
            verify(root.get("createdBy").get("id")).in(List.of(creatorId));
        }

        @Test
        void createdByIdsNullOrEmpty_queriesWithoutACreatorPredicate() {
            // Arrange
            UUID userId = UUID.randomUUID();
            UUID memberBoardId = UUID.randomUUID();

            when(boardMemberQueryService.getMemberBoardIds(userId, organizationId)).thenReturn(List.of(memberBoardId));
            when(ticketRepository.findAll(any(Specification.class), any(Sort.class)))
                    .thenReturn(List.of());

            AllTicketQueryRequest nullRequest = new AllTicketQueryRequest();
            AllTicketQueryRequest emptyRequest = new AllTicketQueryRequest();
            emptyRequest.setCreatedByIds(List.of());

            // Act
            ticketQueryServiceImpl.listAllTickets(userId, organizationId, nullRequest);
            ticketQueryServiceImpl.listAllTickets(userId, organizationId, emptyRequest);

            // Assert
            ArgumentCaptor<Specification<Ticket>> specCaptor = ArgumentCaptor.forClass(Specification.class);
            verify(ticketRepository, times(2)).findAll(specCaptor.capture(), any(Sort.class));
            for (Specification<Ticket> captured : specCaptor.getAllValues()) {
                Root<Ticket> root = mock(Root.class, RETURNS_DEEP_STUBS);
                captured.toPredicate(root, mock(CriteriaQuery.class), mock(CriteriaBuilder.class));
                verify(root, never()).get("createdBy");
            }
        }

        @Test
        void incidentTypeAndCreatorOnlyOnNonMemberBoard_returnsNothingWithoutQueryingTickets() {
            // Arrange
            UUID userId = UUID.randomUUID();
            UUID memberBoardId = UUID.randomUUID();
            UUID nonMemberBoardId = UUID.randomUUID();

            AllTicketQueryRequest queryRequest = new AllTicketQueryRequest();
            queryRequest.setTypes(List.of(TicketType.INCIDENT));
            queryRequest.setCreatedByIds(List.of(UUID.randomUUID()));
            queryRequest.setBoardIds(List.of(nonMemberBoardId));

            when(boardMemberQueryService.getMemberBoardIds(userId, organizationId)).thenReturn(List.of(memberBoardId));

            // Act
            List<AllTicketListResponse> result = ticketQueryServiceImpl.listAllTickets(userId, organizationId, queryRequest);

            // Assert
            assertTrue(result.isEmpty());
            verifyNoInteractions(ticketRepository);
        }
    }

    @Nested
    class GetTicket {

        @Test
        void userIsNotBoardMember_throwsNotFoundException() {
            // Arrange
            UUID boardId = UUID.randomUUID();
            UUID ticketId = UUID.randomUUID();

            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.VIEWER))
                    .thenThrow(new NotFoundException(ExceptionNotFoundError.RESOURCE_FOUND));

            // Act & Assert
            assertThrows(NotFoundException.class, () ->
                    ticketQueryServiceImpl.getTicket(user, organizationId, boardId, ticketId));
        }

        @Test
        void userIsBoardMember_returnsTicketDetail() {
            // Arrange
            UUID boardId = UUID.randomUUID();
            UUID ticketId = UUID.randomUUID();

            User user = User.builder().build();
            user.setId(UUID.randomUUID());

            Board board = Board.builder().id(boardId).build();

            Ticket ticket = Ticket.builder()
                    .title("Fix bug")
                    .key("B-1")
                    .type(TicketType.FEATURE)
                    .createdBy(user)
                    .build();
            ticket.setId(ticketId);

            TicketDetailResponse expectedResponse = mock(TicketDetailResponse.class);

            when(boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.VIEWER)).thenReturn(board);
            when(ticketValidator.ensureTicketExists(boardId, ticketId)).thenReturn(ticket);
            when(ticketMapper.toDetailResponse(eq(ticket), isNull(), isNull(), eq(false), any())).thenReturn(expectedResponse);

            // Act
            TicketDetailResponse result = ticketQueryServiceImpl.getTicket(user, organizationId, boardId, ticketId);

            // Assert
            assertNotNull(result);
            verify(boardAccessService).verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.VIEWER);
            verify(ticketValidator).ensureTicketExists(boardId, ticketId);
        }
    }

    @Nested
    class GetEntityById {

        @Test
        void liveTicket_isReturnedWithoutAnAccessCheck() {
            // Arrange
            UUID ticketId = UUID.randomUUID();
            Ticket ticket = Ticket.builder()
                    .title("Fix bug")
                    .key("KAGI-40")
                    .type(TicketType.FEATURE)
                    .build();
            when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));

            // Act
            Ticket result = ticketQueryServiceImpl.getEntityById(ticketId);

            // Assert
            assertSame(ticket, result);
            verifyNoInteractions(boardAccessService, boardMemberQueryService);
        }

        @Test
        void missingTicket_throwsNotFoundException() {
            // Arrange
            UUID ticketId = UUID.randomUUID();
            when(ticketRepository.findById(ticketId)).thenReturn(Optional.empty());

            // Act & Assert
            NotFoundException exception = assertThrows(NotFoundException.class, () ->
                    ticketQueryServiceImpl.getEntityById(ticketId));
            assertEquals(ExceptionDomainKazanError.NOT_TICKET_FOUND.getCode(), exception.getErrorCode());
        }
    }

    @Nested
    class GetOpenDrillKeysByRunbookId {

        @Test
        void openDrillKeys_areReadWithoutTheDoneDrills() {
            // Arrange: the repository answers the keys of the drills that are not DONE.
            UUID organizationId = UUID.randomUUID();
            UUID runbookId = UUID.randomUUID();
            List<String> openKeys = List.of("KZN-302", "OPS-15");
            when(ticketRepository.findKeysByOrganizationIdAndDrillRunbookIdAndStatusNot(
                    organizationId, runbookId, TicketStatus.DONE)).thenReturn(openKeys);

            // Act
            List<String> result = ticketQueryServiceImpl.getOpenDrillKeysByRunbookId(organizationId, runbookId);

            // Assert: a DONE drill is history, so the read leaves it out and returns the open keys as they are.
            assertEquals(openKeys, result);
        }
    }

    @Nested
    @DisplayName("Naming the open tickets worked by a playbook")
    class GetOpenKeysByPlaybookId {

        @Test
        @DisplayName("The open incidents and drills that name the playbook are read without the DONE ones")
        void openTicketKeys_areReadWithoutTheDoneTickets() {
            // Arrange: the repository answers the keys of the tickets that are not DONE.
            UUID organizationId = UUID.randomUUID();
            UUID playbookId = UUID.randomUUID();
            List<String> openKeys = List.of("OPS-4", "OPS-9");
            when(ticketRepository.findKeysByOrganizationIdAndPlaybookIdAndStatusNot(
                    organizationId, playbookId, TicketStatus.DONE)).thenReturn(openKeys);

            // Act
            List<String> result = ticketQueryServiceImpl.getOpenKeysByPlaybookId(organizationId, playbookId);

            // Assert: a DONE ticket is history, so the read leaves it out and returns the open keys as they are.
            assertEquals(openKeys, result);
        }
    }

    @Nested
    class ListTicketsBoardIds {

        private User user;
        private Board primary;
        private Board child;
        private Board outside;

        @BeforeEach
        void setUp() {
            user = User.builder().build();
            user.setId(UUID.randomUUID());
            primary = Board.builder().id(UUID.randomUUID()).backlog(backlog()).build();
            child = Board.builder().id(UUID.randomUUID()).backlog(backlog()).build();
            outside = Board.builder().id(UUID.randomUUID()).backlog(backlog()).build();
            when(boardAccessService.verifyBoardAccess(organizationId, primary.getId(), user.getId(), BoardMemberRole.VIEWER))
                    .thenReturn(primary);
        }

        private Backlog backlog() {
            Backlog backlog = Backlog.builder().build();
            backlog.setId(UUID.randomUUID());
            return backlog;
        }

        private TicketQueryRequest request(boolean includeAllBoards, UUID... boardIds) {
            TicketQueryRequest request = new TicketQueryRequest();
            request.setSprintId(UUID.randomUUID());
            request.setIncludeAllBoards(includeAllBoards);
            request.setBoardIds(boardIds.length == 0 ? null : List.of(boardIds));
            return request;
        }

        private List<UUID> listAndCaptureBoardIds(TicketQueryRequest request, boolean relatedBoards) {
            if (relatedBoards) {
                when(boardHelper.resolveRelatedBoardEntities(primary, user.getId())).thenReturn(List.of(child));
            }
            try (MockedStatic<TicketSpecification> specification = mockStatic(TicketSpecification.class)) {
                specification.when(() -> TicketSpecification.filterBy(any(), any(), any()))
                        .thenReturn(mock(Specification.class));
                when(ticketRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of());

                ticketQueryServiceImpl.listTickets(user, organizationId, primary.getId(), request);

                ArgumentCaptor<List<UUID>> boardIds = ArgumentCaptor.forClass(List.class);
                specification.verify(() -> TicketSpecification.filterBy(boardIds.capture(), any(), eq(request)));
                return boardIds.getValue();
            }
        }

        @Test
        void noBoardIds_includeAllBoards_usesPrimaryAndRelatedBoards() {
            List<UUID> used = listAndCaptureBoardIds(request(true), true);

            assertThat(used).containsExactlyInAnyOrder(primary.getId(), child.getId());
        }

        @Test
        void boardIdsInsideRelatedBoards_usesOnlyThoseBoards() {
            List<UUID> used = listAndCaptureBoardIds(request(true, child.getId()), true);

            assertThat(used).containsExactly(child.getId());
        }

        @Test
        void boardIdsPartlyOutsideRelatedBoards_dropsTheOutsideIds() {
            List<UUID> used = listAndCaptureBoardIds(request(true, child.getId(), outside.getId()), true);

            assertThat(used).containsExactly(child.getId());
        }

        @Test
        void boardIdsAllOutsideRelatedBoards_returnsEmptyListWithoutQuerying() {
            when(boardHelper.resolveRelatedBoardEntities(primary, user.getId())).thenReturn(List.of(child));

            List<TicketListResponse> result = ticketQueryServiceImpl.listTickets(
                    user, organizationId, primary.getId(), request(true, outside.getId()));

            assertThat(result).isEmpty();
            verifyNoInteractions(ticketRepository);
        }

        @Test
        void includeAllBoardsOff_boardIdsOfThePrimaryBoard_usesIt() {
            List<UUID> used = listAndCaptureBoardIds(request(false, primary.getId()), false);

            assertThat(used).containsExactly(primary.getId());
        }

        @Test
        void includeAllBoardsOff_boardIdsOutsideThePrimaryBoard_returnsEmptyList() {
            List<TicketListResponse> result = ticketQueryServiceImpl.listTickets(
                    user, organizationId, primary.getId(), request(false, outside.getId()));

            assertThat(result).isEmpty();
            verifyNoInteractions(ticketRepository);
        }

        @Test
        void includeAllBoardsOff_partlyOutside_keepsOnlyThePrimaryBoard() {
            List<UUID> used = listAndCaptureBoardIds(request(false, primary.getId(), outside.getId()), false);

            assertThat(used).containsExactly(primary.getId());
        }

        @Test
        void backlogQuery_includeAll_backlogIdsFollowTheRetainedBoardsOnly() {
            when(boardHelper.resolveRelatedBoardEntities(primary, user.getId())).thenReturn(List.of(child));
            TicketQueryRequest request = new TicketQueryRequest();
            request.setBacklogId(child.getBacklog().getId());
            request.setIncludeAllBoards(true);
            request.setBoardIds(List.of(child.getId()));

            try (MockedStatic<TicketSpecification> specification = mockStatic(TicketSpecification.class)) {
                specification.when(() -> TicketSpecification.filterBy(any(), any(), any()))
                        .thenReturn(mock(Specification.class));
                when(ticketRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of());

                ticketQueryServiceImpl.listTickets(user, organizationId, primary.getId(), request);

                ArgumentCaptor<List<UUID>> backlogIds = ArgumentCaptor.forClass(List.class);
                specification.verify(() -> TicketSpecification.filterBy(any(), backlogIds.capture(), eq(request)));
                assertThat(backlogIds.getValue()).containsExactly(child.getBacklog().getId());
            }
        }
    }

    @Nested
    class GetAccessibleTickets {

        @Test
        void nullOrEmptyIds_returnsEmptyListWithoutQuerying() {
            UUID userId = UUID.randomUUID();

            assertThat(ticketQueryServiceImpl.getAccessibleTickets(userId, organizationId, null)).isEmpty();
            assertThat(ticketQueryServiceImpl.getAccessibleTickets(userId, organizationId, List.of())).isEmpty();

            verifyNoInteractions(boardMemberQueryService, ticketRepository);
        }

        @Test
        void userWithoutBoards_returnsEmptyListWithoutQueryingTickets() {
            UUID userId = UUID.randomUUID();
            when(boardMemberQueryService.getMemberBoardIds(userId, organizationId)).thenReturn(List.of());

            assertThat(ticketQueryServiceImpl.getAccessibleTickets(userId, organizationId, List.of(UUID.randomUUID()))).isEmpty();

            verifyNoInteractions(ticketRepository);
        }

        @Test
        void memberBoards_scopesTheQueryToMemberBoardsAndRequestedIds() {
            UUID userId = UUID.randomUUID();
            UUID boardId = UUID.randomUUID();
            UUID ticketId = UUID.randomUUID();
            Ticket ticket = Ticket.builder().title("T").key("B-1").type(TicketType.FEATURE).build();
            when(boardMemberQueryService.getMemberBoardIds(userId, organizationId)).thenReturn(List.of(boardId));
            try (MockedStatic<TicketSpecification> specification = mockStatic(TicketSpecification.class)) {
                Specification<Ticket> built = mock(Specification.class);
                specification.when(() -> TicketSpecification.filterByBoardsAndIds(List.of(boardId), List.of(ticketId)))
                        .thenReturn(built);
                when(ticketRepository.findAll(built)).thenReturn(List.of(ticket));

                List<Ticket> result = ticketQueryServiceImpl.getAccessibleTickets(userId, organizationId, List.of(ticketId));

                assertThat(result).containsExactly(ticket);
            }
        }
    }

    @Nested
    class GetAccessibleTicketsByKeys {

        @Test
        void nullOrEmptyKeys_returnsEmptyListWithoutQuerying() {
            UUID userId = UUID.randomUUID();

            assertThat(ticketQueryServiceImpl.getAccessibleTicketsByKeys(userId, organizationId, null)).isEmpty();
            assertThat(ticketQueryServiceImpl.getAccessibleTicketsByKeys(userId, organizationId, List.of())).isEmpty();

            verifyNoInteractions(boardMemberQueryService, ticketRepository);
        }

        @Test
        void userWithoutBoards_returnsEmptyListWithoutQueryingTickets() {
            UUID userId = UUID.randomUUID();
            when(boardMemberQueryService.getMemberBoardIds(userId, organizationId)).thenReturn(List.of());

            assertThat(ticketQueryServiceImpl.getAccessibleTicketsByKeys(userId, organizationId, List.of("B-1"))).isEmpty();

            verifyNoInteractions(ticketRepository);
        }

        @Test
        void memberBoards_scopesTheQueryToMemberBoardsAndRequestedKeys() {
            UUID userId = UUID.randomUUID();
            UUID boardId = UUID.randomUUID();
            List<String> keys = List.of("B-1", "B-2");
            Ticket ticket = Ticket.builder().title("T").key("B-1").type(TicketType.TASK).build();
            when(boardMemberQueryService.getMemberBoardIds(userId, organizationId)).thenReturn(List.of(boardId));
            try (MockedStatic<TicketSpecification> specification = mockStatic(TicketSpecification.class)) {
                Specification<Ticket> built = mock(Specification.class);
                specification.when(() -> TicketSpecification.filterByBoardsAndKeys(List.of(boardId), keys))
                        .thenReturn(built);
                when(ticketRepository.findAll(built)).thenReturn(List.of(ticket));

                List<Ticket> result = ticketQueryServiceImpl.getAccessibleTicketsByKeys(userId, organizationId, keys);

                assertThat(result).containsExactly(ticket);
            }
        }
    }

    @Nested
    class ListActiveAssignedTickets {

        @Test
        void userWithoutBoards_returnsEmptyListWithoutQuerying() {
            UUID userId = UUID.randomUUID();
            when(boardMemberQueryService.getMemberBoardIds(userId, organizationId)).thenReturn(List.of());

            assertThat(ticketQueryServiceImpl.listActiveAssignedTickets(userId, organizationId, 30)).isEmpty();

            verifyNoInteractions(ticketRepository);
        }

        @Test
        void memberBoards_queriesInProgressTicketsOfTheUserFirstPageSortedByKey() {
            UUID userId = UUID.randomUUID();
            UUID boardId = UUID.randomUUID();
            Ticket subTicket = Ticket.builder().title("Sub").key("B-2").type(TicketType.FEATURE).build();
            AllTicketListResponse mapped = mock(AllTicketListResponse.class);
            when(boardMemberQueryService.getMemberBoardIds(userId, organizationId)).thenReturn(List.of(boardId));
            when(ticketMapper.toAllTicketListResponses(List.of(subTicket))).thenReturn(List.of(mapped));
            try (MockedStatic<TicketSpecification> specification = mockStatic(TicketSpecification.class)) {
                Specification<Ticket> built = mock(Specification.class);
                specification.when(() -> TicketSpecification.filterByBoardsAssigneeAndStatuses(
                        List.of(boardId), userId, List.of(TicketStatus.IN_PROGRESS))).thenReturn(built);
                when(ticketRepository.findAll(eq(built), any(Pageable.class)))
                        .thenReturn(new PageImpl<>(List.of(subTicket)));

                List<AllTicketListResponse> result = ticketQueryServiceImpl.listActiveAssignedTickets(userId, organizationId, 30);

                assertThat(result).containsExactly(mapped);
                ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
                verify(ticketRepository).findAll(eq(built), pageable.capture());
                assertThat(pageable.getValue().getPageNumber()).isZero();
                assertThat(pageable.getValue().getPageSize()).isEqualTo(30);
                assertThat(pageable.getValue().getSort().getOrderFor("key").getDirection())
                        .isEqualTo(Sort.Direction.ASC);
            }
        }
    }

    @Nested
    class GetHomeSummary {

        @BeforeEach
        void stubMapper() {
            // The mapper only carries the two counts into the record, so the stub mirrors it.
            when(ticketMapper.toHomeSummaryResponse(anyLong(), anyLong())).thenAnswer(
                    invocation -> new HomeSummaryResponse(invocation.getArgument(0), invocation.getArgument(1)));
        }

        @Test
        void userWithoutBoards_returnsZeroCountsWithoutQuerying() {
            // Arrange
            UUID userId = UUID.randomUUID();
            when(boardMemberQueryService.getMemberBoardIds(userId, organizationId)).thenReturn(List.of());

            // Act
            HomeSummaryResponse result = ticketQueryServiceImpl.getHomeSummary(userId, organizationId);

            // Assert
            assertEquals(0L, result.openIncidents());
            assertEquals(0L, result.openSprintTickets());
            verifyNoInteractions(ticketRepository, sprintQueryService);
        }

        @Test
        void memberBoardsWithActiveSprints_returnsOpenIncidentAndOpenSprintTicketCounts() {
            // Arrange
            UUID userId = UUID.randomUUID();
            List<UUID> memberBoardIds = List.of(UUID.randomUUID(), UUID.randomUUID());
            List<UUID> activeSprintIds = List.of(UUID.randomUUID(), UUID.randomUUID());
            when(boardMemberQueryService.getMemberBoardIds(userId, organizationId)).thenReturn(memberBoardIds);
            when(ticketRepository.countRootsByBoardIdsAndTypeAndStatusNot(
                    memberBoardIds, TicketType.INCIDENT, TicketStatus.DONE)).thenReturn(3L);
            when(sprintQueryService.getActiveSprintIdsByBoardIds(memberBoardIds)).thenReturn(activeSprintIds);
            when(ticketRepository.countSprintListRootsByBoardIdsAndSprintIdsAndStatusNot(
                    memberBoardIds, activeSprintIds, TicketStatus.DONE)).thenReturn(17L);

            // Act
            HomeSummaryResponse result = ticketQueryServiceImpl.getHomeSummary(userId, organizationId);

            // Assert
            assertEquals(3L, result.openIncidents());
            assertEquals(17L, result.openSprintTickets());
        }

        @Test
        void memberBoardsWithoutActiveSprint_returnsZeroSprintTicketsWithoutCountingThem() {
            // Arrange
            UUID userId = UUID.randomUUID();
            List<UUID> memberBoardIds = List.of(UUID.randomUUID());
            when(boardMemberQueryService.getMemberBoardIds(userId, organizationId)).thenReturn(memberBoardIds);
            when(ticketRepository.countRootsByBoardIdsAndTypeAndStatusNot(
                    memberBoardIds, TicketType.INCIDENT, TicketStatus.DONE)).thenReturn(2L);
            when(sprintQueryService.getActiveSprintIdsByBoardIds(memberBoardIds)).thenReturn(List.of());

            // Act
            HomeSummaryResponse result = ticketQueryServiceImpl.getHomeSummary(userId, organizationId);

            // Assert
            assertEquals(2L, result.openIncidents());
            assertEquals(0L, result.openSprintTickets());
            verify(ticketRepository, never())
                    .countSprintListRootsByBoardIdsAndSprintIdsAndStatusNot(any(), any(), any());
        }
    }

    @Nested
    class GetDoneActiveSprintTicketsByAssignees {

        private TicketAssignee assignment(User user, Ticket ticket) {
            return TicketAssignee.builder().user(user).ticket(ticket).build();
        }

        private User user() {
            User user = User.builder().build();
            user.setId(UUID.randomUUID());
            return user;
        }

        @Test
        void noMemberBoards_returnsEmpty() {
            // Arrange
            UUID readerId = UUID.randomUUID();
            when(boardMemberQueryService.getMemberBoardIds(readerId, organizationId)).thenReturn(List.of());

            // Act
            Map<UUID, List<Ticket>> result = ticketQueryServiceImpl.getDoneActiveSprintTicketsByAssignees(readerId,
                    organizationId,
                    Set.of(UUID.randomUUID()));

            // Assert
            assertTrue(result.isEmpty());
            verifyNoInteractions(sprintQueryService, ticketAssigneeRepository);
        }

        @Test
        void noActiveSprints_returnsEmptyWithoutQuery() {
            // Arrange
            UUID readerId = UUID.randomUUID();
            List<UUID> boardIds = List.of(UUID.randomUUID());
            when(boardMemberQueryService.getMemberBoardIds(readerId, organizationId)).thenReturn(boardIds);
            when(sprintQueryService.getActiveSprintIdsByBoardIds(boardIds)).thenReturn(List.of());

            // Act
            Map<UUID, List<Ticket>> result = ticketQueryServiceImpl.getDoneActiveSprintTicketsByAssignees(readerId,
                    organizationId,
                    Set.of(UUID.randomUUID()));

            // Assert
            assertTrue(result.isEmpty());
            verifyNoInteractions(ticketAssigneeRepository);
        }

        @Test
        void emptyAssignees_returnsEmptyWithoutLookups() {
            // Act
            Map<UUID, List<Ticket>> result = ticketQueryServiceImpl
                    .getDoneActiveSprintTicketsByAssignees(UUID.randomUUID(), organizationId, Set.of());

            // Assert
            assertTrue(result.isEmpty());
            verifyNoInteractions(boardMemberQueryService, sprintQueryService, ticketAssigneeRepository);
        }

        @Test
        void ticketOfTwoAssignees_listedUnderBoth() {
            // Arrange
            UUID readerId = UUID.randomUUID();
            List<UUID> boardIds = List.of(UUID.randomUUID());
            List<UUID> sprintIds = List.of(UUID.randomUUID());
            User ada = user();
            User alan = user();
            Ticket shared = Ticket.builder().key("B-1").build();
            Ticket adaOnly = Ticket.builder().key("B-2").build();
            Set<UUID> assigneeIds = Set.of(ada.getId(), alan.getId());
            when(boardMemberQueryService.getMemberBoardIds(readerId, organizationId)).thenReturn(boardIds);
            when(sprintQueryService.getActiveSprintIdsByBoardIds(boardIds)).thenReturn(sprintIds);
            when(ticketAssigneeRepository.findByAssigneesBoardsSprintsAndStatus(assigneeIds, boardIds, sprintIds,
                    TicketStatus.DONE)).thenReturn(List.of(assignment(ada, shared), assignment(alan, shared),
                    assignment(ada, adaOnly)));

            // Act
            Map<UUID, List<Ticket>> result = ticketQueryServiceImpl.getDoneActiveSprintTicketsByAssignees(readerId,
                    organizationId,
                    assigneeIds);

            // Assert
            assertEquals(List.of(shared, adaOnly), result.get(ada.getId()));
            assertEquals(List.of(shared), result.get(alan.getId()));
            assertEquals(2, result.size());
        }

        @Test
        void queriesDoneOnly() {
            // Arrange
            UUID readerId = UUID.randomUUID();
            List<UUID> boardIds = List.of(UUID.randomUUID());
            List<UUID> sprintIds = List.of(UUID.randomUUID());
            Set<UUID> assigneeIds = Set.of(UUID.randomUUID());
            when(boardMemberQueryService.getMemberBoardIds(readerId, organizationId)).thenReturn(boardIds);
            when(sprintQueryService.getActiveSprintIdsByBoardIds(boardIds)).thenReturn(sprintIds);
            when(ticketAssigneeRepository.findByAssigneesBoardsSprintsAndStatus(any(), any(), any(), any()))
                    .thenReturn(List.of());

            // Act
            ticketQueryServiceImpl.getDoneActiveSprintTicketsByAssignees(readerId, organizationId, assigneeIds);

            // Assert
            verify(ticketAssigneeRepository).findByAssigneesBoardsSprintsAndStatus(assigneeIds, boardIds, sprintIds,
                    TicketStatus.DONE);
        }
    }

    @Nested
    @DisplayName("Building a ticket's detail")
    class ToDetailResponse {

        @Test
        @DisplayName("A procedure test's detail names its runbook and its neighbours")
        void procedureTest_buildsDrillDetailWithRunbook() {
            // Arrange: a procedure test with a live runbook and a previous and a next drill ticket.
            Board board = Board.builder().name("Board").prefix("B").build();
            board.setOrganizationId(organizationId);
            UUID runbookId = UUID.randomUUID();
            UUID previousId = UUID.randomUUID();
            TicketDrill drill = TicketDrill.builder().type(TicketDrillType.PROCEDURE_TEST).runbookId(runbookId)
                    .previousTicketId(previousId).build();
            Ticket ticket = Ticket.builder().key("B-9").type(TicketType.DRILL).board(board).drill(drill).build();
            ticket.setId(UUID.randomUUID());
            Runbook runbook = Runbook.builder().key("KRBK-01").title("Restore").build();
            Ticket previous = Ticket.builder().key("B-3").build();
            Ticket next = Ticket.builder().key("B-12").build();
            TicketDrillResponse drillResponse = mock(TicketDrillResponse.class);
            TicketDetailResponse expected = mock(TicketDetailResponse.class);
            when(runbookQueryService.getKeysByIds(organizationId, List.of(runbookId)))
                    .thenReturn(Map.of(runbookId, "KRBK-01"));
            when(runbookQueryService.getEntityById(organizationId, runbookId)).thenReturn(runbook);
            when(ticketRepository.findById(previousId)).thenReturn(Optional.of(previous));
            when(ticketRepository.findFirstByDrill_PreviousTicketId(ticket.getId())).thenReturn(Optional.of(next));
            when(ticketMapper.toDrillResponse(drill, runbook, null, previous, next)).thenReturn(drillResponse);
            TicketComplianceLinksInternal complianceLinks = new TicketComplianceLinksInternal(Map.of(), Map.of());
            when(ticketMapper.toDetailResponse(ticket, drillResponse, null, false, complianceLinks))
                    .thenReturn(expected);

            // Act
            TicketDetailResponse result = ticketQueryServiceImpl.toDetailResponse(ticket, complianceLinks);

            // Assert
            assertThat(result).isSameAs(expected);
        }

        @Test
        @DisplayName("A DRILL ticket whose runbook was deleted still opens, its runbook named by ID alone")
        void drillTicketWithDeletedRunbook_buildsWithoutRunbook() {
            // Arrange: the runbook is no longer live and there is no previous or next ticket.
            Board board = Board.builder().name("Board").prefix("B").build();
            board.setOrganizationId(organizationId);
            UUID runbookId = UUID.randomUUID();
            TicketDrill drill = TicketDrill.builder().type(TicketDrillType.PROCEDURE_TEST).runbookId(runbookId)
                    .build();
            Ticket ticket = Ticket.builder().key("B-9").type(TicketType.DRILL).board(board).drill(drill).build();
            ticket.setId(UUID.randomUUID());
            when(runbookQueryService.getKeysByIds(organizationId, List.of(runbookId))).thenReturn(Map.of());
            when(ticketRepository.findFirstByDrill_PreviousTicketId(ticket.getId())).thenReturn(Optional.empty());

            // Act
            ticketQueryServiceImpl.toDetailResponse(ticket, new TicketComplianceLinksInternal(Map.of(), Map.of()));

            // Assert
            verify(ticketMapper).toDrillResponse(drill, null, null, null, null);
            verify(runbookQueryService, never()).getEntityById(any(), any());
        }

        @Test
        @DisplayName("A chaos experiment's detail names no runbook and reads none")
        void chaosExperiment_buildsWithoutRunbookRead() {
            // Arrange: a chaos experiment names no runbook and has no previous or next ticket.
            Board board = Board.builder().name("Board").prefix("B").build();
            board.setOrganizationId(organizationId);
            TicketDrill drill = TicketDrill.builder().type(TicketDrillType.CHAOS_EXPERIMENT).hypothesis("Holds")
                    .scope("Staging").allowedFaults("Kill a pod").abortConditions("Errors").rollback("Restart")
                    .build();
            Ticket ticket = Ticket.builder().key("B-9").type(TicketType.DRILL).board(board).drill(drill).build();
            ticket.setId(UUID.randomUUID());
            when(ticketRepository.findFirstByDrill_PreviousTicketId(ticket.getId())).thenReturn(Optional.empty());

            // Act
            ticketQueryServiceImpl.toDetailResponse(ticket, new TicketComplianceLinksInternal(Map.of(), Map.of()));

            // Assert: the drill is mapped without a runbook, and the runbook domain is never asked.
            verify(ticketMapper).toDrillResponse(drill, null, null, null, null);
            verifyNoInteractions(runbookQueryService);
        }

        @Test
        @DisplayName("A response exercise's detail names its playbook and reads no runbook")
        void responseExercise_buildsDrillDetailWithPlaybook() {
            // Arrange: a response exercise with a live playbook and no previous or next ticket.
            Board board = Board.builder().name("Board").prefix("B").build();
            board.setOrganizationId(organizationId);
            UUID playbookId = UUID.randomUUID();
            TicketDrill drill = TicketDrill.builder().type(TicketDrillType.RESPONSE_EXERCISE).playbookId(playbookId)
                    .build();
            Ticket ticket = Ticket.builder().key("B-9").type(TicketType.DRILL).board(board).drill(drill).build();
            ticket.setId(UUID.randomUUID());
            Playbook playbook = Playbook.builder().key("KPBK-01").title("Ransomware").build();
            when(playbookQueryService.getEntitiesByIds(organizationId, List.of(playbookId)))
                    .thenReturn(Map.of(playbookId, playbook));
            when(ticketRepository.findFirstByDrill_PreviousTicketId(ticket.getId())).thenReturn(Optional.empty());

            // Act
            ticketQueryServiceImpl.toDetailResponse(ticket, new TicketComplianceLinksInternal(Map.of(), Map.of()));

            // Assert: the drill is mapped with its playbook, and the runbook domain is never asked.
            verify(ticketMapper).toDrillResponse(drill, null, playbook, null, null);
            verifyNoInteractions(runbookQueryService);
        }

        @Test
        @DisplayName("An incident's detail names the playbook it is worked by")
        void incidentWithPlaybook_buildsDetailWithPlaybook() {
            // Arrange: an incident worked by a live playbook.
            Board board = Board.builder().name("Board").prefix("B").build();
            board.setOrganizationId(organizationId);
            UUID playbookId = UUID.randomUUID();
            Ticket ticket = Ticket.builder().key("B-2").type(TicketType.INCIDENT).board(board)
                    .incident(TicketIncident.builder().playbookId(playbookId).build()).build();
            Playbook playbook = Playbook.builder().key("KPBK-01").title("Ransomware").build();
            when(playbookQueryService.getEntitiesByIds(organizationId, List.of(playbookId)))
                    .thenReturn(Map.of(playbookId, playbook));
            TicketComplianceLinksInternal complianceLinks = new TicketComplianceLinksInternal(Map.of(), Map.of());

            // Act
            ticketQueryServiceImpl.toDetailResponse(ticket, complianceLinks);

            // Assert: the detail is mapped with the playbook, read once.
            verify(ticketMapper).toDetailResponse(ticket, null, playbook, false, complianceLinks);
            verify(playbookQueryService).getEntitiesByIds(organizationId, List.of(playbookId));
            verify(playbookQueryService, never()).getEntityById(any(), any());
            verify(playbookQueryService, never()).getKeysByIds(any(), any());
        }

        @Test
        @DisplayName("An incident whose playbook was deleted still opens, its playbook named by ID alone")
        void incidentWithDeletedPlaybook_buildsWithoutPlaybook() {
            // Arrange: the incident's playbook is no longer live.
            Board board = Board.builder().name("Board").prefix("B").build();
            board.setOrganizationId(organizationId);
            UUID playbookId = UUID.randomUUID();
            Ticket ticket = Ticket.builder().key("B-2").type(TicketType.INCIDENT).board(board)
                    .incident(TicketIncident.builder().playbookId(playbookId).build()).build();
            when(playbookQueryService.getEntitiesByIds(organizationId, List.of(playbookId))).thenReturn(Map.of());
            TicketComplianceLinksInternal complianceLinks = new TicketComplianceLinksInternal(Map.of(), Map.of());

            // Act
            ticketQueryServiceImpl.toDetailResponse(ticket, complianceLinks);

            // Assert: the detail is mapped without the playbook, and no 404 lookup follows.
            verify(ticketMapper).toDetailResponse(ticket, null, null, false, complianceLinks);
            verify(playbookQueryService, never()).getEntityById(any(), any());
        }

        @Test
        @DisplayName("Another ticket's detail has no drill details")
        void otherTicket_buildsWithoutDrillData() {
            // Arrange
            Ticket ticket = Ticket.builder().key("B-1").type(TicketType.BUG).build();

            TicketComplianceLinksInternal complianceLinks = new TicketComplianceLinksInternal(Map.of(), Map.of());

            // Act
            ticketQueryServiceImpl.toDetailResponse(ticket, complianceLinks);

            // Assert
            verify(ticketMapper).toDetailResponse(eq(ticket), isNull(), isNull(), eq(false), eq(complianceLinks));
            verifyNoInteractions(runbookQueryService);
        }

        /**
         * A ticket agents ran on tells the mapper so, which keeps its link to the runs in Kaya after its agents are
         * unassigned.
         */
        @Test
        @DisplayName("A ticket agents ran on is marked as having agent runs")
        void ticketWithAgentRuns_marksTheDetail() {
            // Arrange: a ticket an agent ran on before it was unassigned.
            Ticket ticket = Ticket.builder().key("B-1").type(TicketType.FEATURE).build();
            ticket.setId(UUID.randomUUID());
            when(agentTicketRunReader.hasRuns(ticket.getId())).thenReturn(true);
            TicketComplianceLinksInternal complianceLinks = new TicketComplianceLinksInternal(Map.of(), Map.of());

            // Act: the ticket's detail is built.
            ticketQueryServiceImpl.toDetailResponse(ticket, complianceLinks);

            // Assert: the mapper is told the ticket has agent runs.
            verify(ticketMapper).toDetailResponse(ticket, null, null, true, complianceLinks);
        }
    }

    @Nested
    @DisplayName("Telling whether a live drill ticket follows another")
    class HasLiveDrillSuccessor {

        @Test
        @DisplayName("A drill ticket that a live ticket names as its previous ticket has a successor")
        void liveSuccessor_answersTrue() {
            // Arrange: a live ticket follows the drill ticket.
            UUID previousTicketId = UUID.randomUUID();
            when(ticketRepository.findFirstByDrill_PreviousTicketId(previousTicketId))
                    .thenReturn(Optional.of(Ticket.builder().key("OPS-12").build()));

            // Act
            boolean successorExists = ticketQueryServiceImpl.hasLiveDrillSuccessor(previousTicketId);

            // Assert
            assertThat(successorExists).isTrue();
        }

        @Test
        @DisplayName("A drill ticket that no live ticket follows has no successor")
        void noSuccessor_answersFalse() {
            // Arrange: no live ticket follows the drill ticket.
            UUID previousTicketId = UUID.randomUUID();
            when(ticketRepository.findFirstByDrill_PreviousTicketId(previousTicketId)).thenReturn(Optional.empty());

            // Act
            boolean successorExists = ticketQueryServiceImpl.hasLiveDrillSuccessor(previousTicketId);

            // Assert
            assertThat(successorExists).isFalse();
        }
    }
}
