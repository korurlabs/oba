package com.korur.oba.apps.kazan.dailyupdate.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import org.springframework.data.jpa.domain.Specification;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.dto.request.ChatMessageCreateRequest;
import com.korur.oba.apps.chat.dto.response.ChatMessageResponse;
import com.korur.oba.apps.chat.entity.ChatMessage;
import com.korur.oba.apps.chat.entity.ChatThread;
import com.korur.oba.apps.chat.helper.ChatTextHelper;
import com.korur.oba.apps.chat.service.ChatChannelQueryService;
import com.korur.oba.apps.chat.service.ChatMessageQueryService;
import com.korur.oba.apps.chat.service.ChatMessageService;
import com.korur.oba.apps.chat.service.ChatThreadService;
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.board.service.BoardMemberQueryService;
import com.korur.oba.apps.kazan.dailyupdate.dto.request.DailyUpdateCreateRequest;
import com.korur.oba.apps.kazan.dailyupdate.dto.request.DailyUpdateTicketRequest;
import com.korur.oba.apps.kazan.dailyupdate.dto.request.DailyUpdateUpdateRequest;
import com.korur.oba.apps.kazan.dailyupdate.dto.response.DailyUpdateResponse;
import com.korur.oba.apps.kazan.dailyupdate.entity.DailyUpdate;
import com.korur.oba.apps.kazan.dailyupdate.entity.DailyUpdateTicket;
import com.korur.oba.apps.kazan.dailyupdate.helper.DailyUpdateDeadlineResolver;
import com.korur.oba.apps.kazan.dailyupdate.helper.DailyUpdateSummaryRenderer;
import com.korur.oba.apps.kazan.dailyupdate.mapper.DailyUpdateMapperHelper;
import com.korur.oba.apps.kazan.dailyupdate.mapper.DailyUpdateMapperImpl;
import com.korur.oba.apps.kazan.dailyupdate.mock_data.DailyUpdateMocks;
import com.korur.oba.apps.kazan.dailyupdate.repository.DailyUpdateRepository;
import com.korur.oba.apps.kazan.dailyupdate.validator.DailyUpdateValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.mapper.TicketEmbeddedMapperImpl;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.apps.kazan.ticket.service.TicketService;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.agent.dto.AgentWaitingItem;
import com.korur.oba.shrine.agent.enums.AgentWorkPhase;
import com.korur.oba.shrine.agent.service.AgentChatInputWriter;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.mention.dto.internal.ParsedMentions;
import com.korur.oba.shrine.mention.helper.MentionParser;
import com.korur.oba.shrine.organization.dto.projection.OrganizationMemberSummaryProjection;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;
import com.korur.oba.shrine.organization.exception.ExceptionDomainOrganizationError;
import com.korur.oba.shrine.organization.service.OrganizationAccessService;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

@ExtendWith(MockitoExtension.class)
class DailyUpdateServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private DailyUpdateRepository dailyUpdateRepository;
    @Mock
    private TicketQueryService ticketQueryService;
    @Mock
    private BoardMemberQueryService boardMemberQueryService;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private OrganizationAccessService organizationAccessService;
    @Mock
    private AppAccessQueryService appAccessQueryService;
    @Mock
    private TicketService ticketService;
    @Mock
    private ChatMessageService chatMessageService;
    @Mock
    private ChatMessageQueryService chatMessageQueryService;
    @Mock
    private ChatChannelQueryService chatChannelQueryService;
    @Mock
    private ChatThreadService chatThreadService;
    @Mock
    private UserQueryService userQueryService;
    @Mock
    private AgentTicketReader agentTicketReader;
    @Mock
    private AgentChatInputWriter agentChatInputWriter;

    private DailyUpdateServiceImpl service;
    private User user;
    private Board board;
    private final List<Ticket> accessibleTickets = new ArrayList<>();

    @BeforeEach
    void setUp() {
        LoggingService loggingService = new LoggingService();
        MentionParser mentionParser = new MentionParser(loggingService);
        DailyUpdateValidator validator = new DailyUpdateValidator(dailyUpdateRepository, userQueryService,
                organizationAccessService, loggingService);
        DailyUpdateMapperImpl mapper = new DailyUpdateMapperImpl(new TicketEmbeddedMapperImpl());
        DailyUpdateMapperHelper mapperHelper = new DailyUpdateMapperHelper(
                ticketQueryService, mapper, new DailyUpdateSummaryRenderer(), validator, organizationMemberQueryService);
        Clock clock = Clock.systemUTC();
        BusinessCalendar businessCalendar = new BusinessCalendar(clock);
        DailyUpdateQueryServiceImpl queryService = new DailyUpdateQueryServiceImpl(
                dailyUpdateRepository, validator, mapper, mapperHelper,
                new DailyUpdateDeadlineResolver(validator, businessCalendar, clock), ticketQueryService,
                boardMemberQueryService, organizationMemberQueryService, organizationAccessService,
                appAccessQueryService, businessCalendar, new SortResolver(new LoggingService()));
        service = new DailyUpdateServiceImpl(dailyUpdateRepository, queryService, validator, mapper, mapperHelper,
                ticketService, ticketQueryService, organizationMemberQueryService, chatMessageService,
                chatMessageQueryService, chatChannelQueryService, chatThreadService, mentionParser,
                new ChatTextHelper(mentionParser, loggingService), appAccessQueryService,
                new BusinessCalendar(Clock.fixed(Instant.parse("2026-12-08T09:00:00Z"), ZoneOffset.UTC)),
                agentTicketReader, agentChatInputWriter, loggingService);

        user = DailyUpdateMocks.user();
        board = DailyUpdateMocks.board("Fabrikam Board");
        // The author's primary organization: updates posted without a header land there, and only
        // tickets of that organization are reachable.
        lenient().when(organizationMemberQueryService.findPrimaryActiveOrganizationId(user.getId()))
                .thenReturn(Optional.of(organizationId));
        lenient().when(organizationMemberQueryService.findMember(organizationId, user.getId()))
                .thenReturn(Optional.of(DailyUpdateMocks.membership(OrganizationStatus.ACTIVE,
                        OrganizationMemberStatus.ACTIVE)));
    }

    /**
     * Makes exactly the given tickets reachable for the caller, as the real query would for
     * non-deleted tickets on member boards, and the caller a contributor on their boards.
     */
    private void givenAccessible(Ticket... tickets) {
        accessibleTickets.clear();
        accessibleTickets.addAll(List.of(tickets));
        lenient().when(ticketQueryService.getAccessibleTickets(eq(user.getId()), any(), anyList())).thenAnswer(invocation -> {
            List<UUID> requested = invocation.getArgument(2);
            return accessibleTickets.stream().filter((Ticket ticket) -> requested.contains(ticket.getId())).toList();
        });
    }

    private DailyUpdate storedUpdate(User author, String focus, String questions, DailyUpdateTicket... items) {
        DailyUpdate dailyUpdate = DailyUpdateMocks.dailyUpdate(author, focus, questions, items);
        dailyUpdate.setOrganizationId(organizationId);
        return dailyUpdate;
    }

    private void givenContributorOn(Board... boards) {
        // Lenient: the lookup is skipped when no line is a write-back candidate.
        lenient().when(boardMemberQueryService.getContributorBoardIds(eq(user.getId()), any()))
                .thenReturn(Arrays.stream(boards).map(Board::getId).toList());
    }

    private void givenVisible(DailyUpdate dailyUpdate) {
        when(organizationMemberQueryService.getColleagueUserIds(user.getId())).thenReturn(Set.of(user.getId()));
        when(dailyUpdateRepository.findOne(any(Specification.class))).thenReturn(Optional.of(dailyUpdate));
    }

    private void givenSaveReturnsArgument() {
        when(dailyUpdateRepository.save(any(DailyUpdate.class))).thenAnswer(invocation -> {
            DailyUpdate dailyUpdate = invocation.getArgument(0);
            if (dailyUpdate.getId() == null) {
                dailyUpdate.setId(UUID.randomUUID());
            }
            return dailyUpdate;
        });
    }

    private static DailyUpdateCreateRequest create(String focus, String questions, DailyUpdateTicketRequest... lines) {
        return new DailyUpdateCreateRequest(List.of(lines), focus, questions);
    }

    private static DailyUpdateUpdateRequest edit(String focus, String questions, DailyUpdateTicketRequest... lines) {
        return new DailyUpdateUpdateRequest(List.of(lines), focus, questions);
    }

    @Nested
    class CreateDailyUpdate {

        @Test
        void validRequest_savesUpdateWithSnapshotsInOrderAndNullForBlankText() {
            Ticket first = DailyUpdateMocks.ticket(board, "ACME-1", "First", 0, user);
            Ticket second = DailyUpdateMocks.ticket(board, "ACME-2", "Second", 50);
            givenAccessible(first, second);
            givenContributorOn(board);
            givenSaveReturnsArgument();

            DailyUpdateResponse response = service.createDailyUpdate(user, null, create("  Ship it \n", "Who reviews?",
                    DailyUpdateMocks.line(second, 50, " "),
                    DailyUpdateMocks.line(first, 20, "Waiting")));

            ArgumentCaptor<DailyUpdate> saved = ArgumentCaptor.forClass(DailyUpdate.class);
            verify(dailyUpdateRepository).save(saved.capture());
            DailyUpdate dailyUpdate = saved.getValue();
            assertThat(dailyUpdate.getAuthor()).isSameAs(user);
            assertThat(dailyUpdate.getFocus()).isEqualTo("Ship it");
            assertThat(dailyUpdate.getQuestions()).isEqualTo("Who reviews?");
            assertThat(dailyUpdate.getEditedAt()).isNull();
            assertThat(dailyUpdate.getItems()).extracting(DailyUpdateTicket::getTicketKey)
                    .containsExactly("ACME-2", "ACME-1");
            assertThat(dailyUpdate.getItems()).extracting(DailyUpdateTicket::getPosition).containsExactly(0, 1);
            assertThat(dailyUpdate.getItems()).extracting(DailyUpdateTicket::getNote).containsExactly(null, "Waiting");
            assertThat(dailyUpdate.getItems().get(1).getBoardName()).isEqualTo("Fabrikam Board");
            assertThat(dailyUpdate.getItems().get(1).getBoardId()).isEqualTo(board.getId());
            assertThat(dailyUpdate.getItems().get(1).getTicketTitle()).isEqualTo("First");
            assertThat(response.items()).hasSize(2);
            assertThat(response.items()).allSatisfy(item -> assertThat(item.canOpen()).isTrue());
            assertThat(response.summaryText()).contains("   - ACME-2: Second", "   - ACME-1: 20%");
        }

        @Test
        void questionsWithSurroundingSpaces_areStoredAsWritten() {
            Ticket ticket = DailyUpdateMocks.ticket(board, "ACME-1", "First", 0, user);
            givenAccessible(ticket);
            givenContributorOn(board);
            givenSaveReturnsArgument();

            service.createDailyUpdate(user, null, create("focus", "  Who reviews? ",
                    DailyUpdateMocks.line(ticket, 20, null)));

            ArgumentCaptor<DailyUpdate> saved = ArgumentCaptor.forClass(DailyUpdate.class);
            verify(dailyUpdateRepository).save(saved.capture());
            assertThat(saved.getValue().getQuestions()).isEqualTo("  Who reviews? ");
        }

        @Test
        void organizationHeader_isStoredAndTheUpdateIsPostedToItsChannel() {
            Ticket ticket = DailyUpdateMocks.ticket(board, "ACME-1", "First", 0, user);
            givenAccessible(ticket);
            givenContributorOn(board);
            givenSaveReturnsArgument();
            UUID organizationId = UUID.randomUUID();
            UUID channelId = UUID.randomUUID();
            when(chatChannelQueryService.findDailyUpdateChannelId(organizationId)).thenReturn(Optional.of(channelId));

            service.createDailyUpdate(user, organizationId, create(null, null, DailyUpdateMocks.line(ticket, 0, null)));

            ArgumentCaptor<DailyUpdate> saved = ArgumentCaptor.forClass(DailyUpdate.class);
            verify(dailyUpdateRepository).save(saved.capture());
            assertThat(saved.getValue().getOrganizationId()).isEqualTo(organizationId);
            ArgumentCaptor<ChatMessageCreateRequest> entry = ArgumentCaptor.forClass(ChatMessageCreateRequest.class);
            verify(chatMessageService).postMessage(eq(user), eq(organizationId), entry.capture(), eq(List.of()));
            UUID dailyUpdateId = saved.getValue().getId();
            assertThat(entry.getValue()).isEqualTo(new ChatMessageCreateRequest(null, channelId, null, null,
                    dailyUpdateId, null, dailyUpdateId.toString()));
            verify(organizationMemberQueryService, never()).findPrimaryActiveOrganizationId(any());
            verify(organizationAccessService).verifyOrganizationAccess(organizationId, user.getId(),
                    OrganizationMemberRole.MEMBER, App.KAZAN);
        }

        @Test
        void disabledOrganizationHeader_throwsForbiddenAndSavesNothing() {
            Ticket ticket = DailyUpdateMocks.ticket(board, "ACME-1", "First", 0, user);
            givenAccessible(ticket);
            givenContributorOn(board);
            UUID organizationId = UUID.randomUUID();
            doThrow(new ForbiddenException(ExceptionDomainOrganizationError.SEC_ORGANIZATION_DISABLED))
                    .when(organizationAccessService)
                    .verifyOrganizationAccess(organizationId, user.getId(), OrganizationMemberRole.MEMBER,
                            App.KAZAN);

            assertThatThrownBy(() -> service.createDailyUpdate(user, organizationId,
                    create(null, null, DailyUpdateMocks.line(ticket, 0, null))))
                    .isInstanceOf(ForbiddenException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainOrganizationError.SEC_ORGANIZATION_DISABLED.getCode());

            verify(dailyUpdateRepository, never()).save(any(DailyUpdate.class));
            verifyNoInteractions(chatMessageService, ticketService);
        }

        @Test
        void guestOfTheOrganization_throwsForbiddenAndSavesNothing() {
            Ticket ticket = DailyUpdateMocks.ticket(board, "ACME-1", "First", 0, user);
            givenAccessible(ticket);
            givenContributorOn(board);
            UUID organizationId = UUID.randomUUID();
            doThrow(new ForbiddenException(ExceptionDomainOrganizationError.SEC_INSUFFICIENT_PERMISSIONS))
                    .when(organizationAccessService)
                    .verifyOrganizationAccess(organizationId, user.getId(), OrganizationMemberRole.MEMBER,
                            App.KAZAN);

            assertThatThrownBy(() -> service.createDailyUpdate(user, organizationId,
                    create(null, null, DailyUpdateMocks.line(ticket, 0, null))))
                    .isInstanceOf(ForbiddenException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainOrganizationError.SEC_INSUFFICIENT_PERMISSIONS.getCode());

            verify(dailyUpdateRepository, never()).save(any(DailyUpdate.class));
            verifyNoInteractions(chatMessageService, chatChannelQueryService, ticketService);
        }

        @Test
        void organizationWithoutDailyUpdatesChannel_savesTheUpdateWithoutAnEntry() {
            Ticket ticket = DailyUpdateMocks.ticket(board, "ACME-1", "First", 0, user);
            givenAccessible(ticket);
            givenContributorOn(board);
            givenSaveReturnsArgument();
            UUID organizationId = UUID.randomUUID();
            when(chatChannelQueryService.findDailyUpdateChannelId(organizationId)).thenReturn(Optional.empty());

            service.createDailyUpdate(user, organizationId, create(null, null, DailyUpdateMocks.line(ticket, 0, null)));

            verify(dailyUpdateRepository).save(any(DailyUpdate.class));
            verifyNoInteractions(chatMessageService);
        }

        @Test
        void noHeader_usesTheAuthorsPrimaryActiveOrganization() {
            Ticket ticket = DailyUpdateMocks.ticket(board, "ACME-1", "First", 0, user);
            givenAccessible(ticket);
            givenContributorOn(board);
            givenSaveReturnsArgument();
            UUID primaryOrganizationId = UUID.randomUUID();
            when(organizationMemberQueryService.findPrimaryActiveOrganizationId(user.getId()))
                    .thenReturn(Optional.of(primaryOrganizationId));
            UUID channelId = UUID.randomUUID();
            when(chatChannelQueryService.findDailyUpdateChannelId(primaryOrganizationId))
                    .thenReturn(Optional.of(channelId));

            service.createDailyUpdate(user, null, create(null, null, DailyUpdateMocks.line(ticket, 0, null)));

            ArgumentCaptor<DailyUpdate> saved = ArgumentCaptor.forClass(DailyUpdate.class);
            verify(dailyUpdateRepository).save(saved.capture());
            assertThat(saved.getValue().getOrganizationId()).isEqualTo(primaryOrganizationId);
            verify(chatMessageService).postMessage(eq(user), eq(primaryOrganizationId),
                    any(ChatMessageCreateRequest.class), eq(List.of()));
            verify(organizationAccessService).verifyOrganizationAccess(primaryOrganizationId, user.getId(),
                    OrganizationMemberRole.MEMBER, App.KAZAN);
        }

        @Test
        void noHeaderAndNoActiveOrganization_throwsNotFoundAndSavesNothing() {
            Ticket ticket = DailyUpdateMocks.ticket(board, "ACME-1", "First", 0, user);
            givenAccessible(ticket);
            when(organizationMemberQueryService.findPrimaryActiveOrganizationId(user.getId()))
                    .thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.createDailyUpdate(user, null,
                    create(null, null, DailyUpdateMocks.line(ticket, 0, null))))
                    .isInstanceOf(NotFoundException.class);

            verify(dailyUpdateRepository, never()).save(any(DailyUpdate.class));
            verifyNoInteractions(chatMessageService, chatChannelQueryService, organizationAccessService);
        }

        @Test
        void zeroTickets_throwsValidationExceptionAndSavesNothing() {
            DailyUpdateCreateRequest request = new DailyUpdateCreateRequest(List.of(), null, null);

            assertThatThrownBy(() -> service.createDailyUpdate(user, null, request)).isInstanceOf(ValidationException.class);

            verify(dailyUpdateRepository, never()).save(any());
            verifyNoInteractions(ticketQueryService, ticketService);
        }

        @Test
        void thirtyOneTickets_throwsValidationExceptionAndSavesNothing() {
            List<DailyUpdateTicketRequest> lines = new ArrayList<>();
            for (int index = 0; index < 31; index++) {
                lines.add(new DailyUpdateTicketRequest(UUID.randomUUID(), 10, null));
            }

            assertThatThrownBy(() -> service.createDailyUpdate(user, null, new DailyUpdateCreateRequest(lines, null, null)))
                    .isInstanceOf(ValidationException.class);

            verify(dailyUpdateRepository, never()).save(any());
        }

        @Test
        void duplicateTicket_throwsValidationExceptionAndSavesNothing() {
            Ticket ticket = DailyUpdateMocks.ticket(board, "ACME-1", "T", 0, user);

            assertThatThrownBy(() -> service.createDailyUpdate(user, null, create(null, null,
                    DailyUpdateMocks.line(ticket, 10, null), DailyUpdateMocks.line(ticket, 20, null))))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                            assertThat(exception.getErrorCode())
                                    .isEqualTo(ExceptionDomainKazanError.VAL_DAILY_UPDATE_DUPLICATE_TICKET.getCode()));

            verify(dailyUpdateRepository, never()).save(any());
        }

        @Test
        void noteOf501Characters_throwsValidationExceptionAndSavesNothing() {
            Ticket ticket = DailyUpdateMocks.ticket(board, "ACME-1", "T", 0, user);

            assertThatThrownBy(() -> service.createDailyUpdate(user, null, create(null, null,
                    DailyUpdateMocks.line(ticket, 10, "n".repeat(501)))))
                    .isInstanceOf(ValidationException.class);

            verify(dailyUpdateRepository, never()).save(any());
        }

        @Test
        void noteOf500Characters_isStored() {
            Ticket ticket = DailyUpdateMocks.ticket(board, "ACME-1", "T", 0);
            givenAccessible(ticket);
            givenContributorOn(board);
            givenSaveReturnsArgument();

            DailyUpdateResponse response = service.createDailyUpdate(user, null, create(null, null,
                    DailyUpdateMocks.line(ticket, 10, "n".repeat(500))));

            assertThat(response.items().getFirst().note()).hasSize(500);
        }

        @Test
        void inaccessibleTicket_throwsNotFoundSavesNothingAndWritesNoProgress() {
            Ticket reachable = DailyUpdateMocks.ticket(board, "ACME-1", "T", 0, user);
            Ticket foreign = DailyUpdateMocks.ticket(DailyUpdateMocks.board("Other"), "OTH-1", "X", 0);
            givenAccessible(reachable);

            assertThatThrownBy(() -> service.createDailyUpdate(user, null, create(null, null,
                    DailyUpdateMocks.line(reachable, 40, null), DailyUpdateMocks.line(foreign, 40, null))))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode())
                                    .isEqualTo(ExceptionDomainKazanError.NOT_TICKET_FOUND.getCode()));

            verify(dailyUpdateRepository, never()).save(any());
            verifyNoInteractions(ticketService);
            verifyNoInteractions(chatMessageService);
        }

        @Test
        void assigneeWithContributorRoleAndChangedValue_syncsProgressAndMarksLine() {
            Ticket ticket = DailyUpdateMocks.ticket(board, "ACME-1", "T", 10, user);
            givenAccessible(ticket);
            givenContributorOn(board);
            givenSaveReturnsArgument();

            DailyUpdateResponse response = service.createDailyUpdate(user, null, create(null, null,
                    DailyUpdateMocks.line(ticket, 60, null)));

            verify(ticketService).syncTicketPercentage(user, organizationId, ticket.getId(), 60);
            assertThat(response.items().getFirst().progressSynced()).isTrue();
        }

        @Test
        void viewerOnBoard_doesNotSyncProgress() {
            Ticket ticket = DailyUpdateMocks.ticket(board, "ACME-1", "T", 10, user);
            givenAccessible(ticket);
            givenContributorOn();
            givenSaveReturnsArgument();

            DailyUpdateResponse response = service.createDailyUpdate(user, null, create(null, null,
                    DailyUpdateMocks.line(ticket, 60, null)));

            verify(ticketService, never()).syncTicketPercentage(any(), eq(organizationId), any(), anyInt());
            assertThat(response.items().getFirst().progressSynced()).isFalse();
            verify(dailyUpdateRepository).save(any(DailyUpdate.class));
        }

        @Test
        void nonAssigneeContributor_syncsProgressAndMarksLine() {
            Ticket ticket = DailyUpdateMocks.ticket(board, "ACME-1", "T", 10, DailyUpdateMocks.user());
            givenAccessible(ticket);
            givenContributorOn(board);
            givenSaveReturnsArgument();

            DailyUpdateResponse response = service.createDailyUpdate(user, null, create(null, null,
                    DailyUpdateMocks.line(ticket, 60, null)));

            verify(ticketService).syncTicketPercentage(user, organizationId, ticket.getId(), 60);
            assertThat(response.items().getFirst().progressSynced()).isTrue();
        }

        @Test
        void unassignedTicketOnContributorBoard_syncsProgress() {
            Ticket ticket = DailyUpdateMocks.ticket(board, "ACME-1", "T", 10);
            givenAccessible(ticket);
            givenContributorOn(board);
            givenSaveReturnsArgument();

            DailyUpdateResponse response = service.createDailyUpdate(user, null, create(null, null,
                    DailyUpdateMocks.line(ticket, 60, null)));

            verify(ticketService).syncTicketPercentage(user, organizationId, ticket.getId(), 60);
            assertThat(response.items().getFirst().progressSynced()).isTrue();
        }

        @Test
        void nonAssigneeOnViewerBoard_doesNotSyncProgress() {
            Ticket ticket = DailyUpdateMocks.ticket(board, "ACME-1", "T", 10, DailyUpdateMocks.user());
            givenAccessible(ticket);
            givenContributorOn();
            givenSaveReturnsArgument();

            DailyUpdateResponse response = service.createDailyUpdate(user, null, create(null, null,
                    DailyUpdateMocks.line(ticket, 60, null)));

            verify(ticketService, never()).syncTicketPercentage(any(), eq(organizationId), any(), anyInt());
            assertThat(response.items().getFirst().progressSynced()).isFalse();
        }

        @Test
        void unchangedValue_doesNotSyncProgress() {
            Ticket ticket = DailyUpdateMocks.ticket(board, "ACME-1", "T", 60, user);
            givenAccessible(ticket);
            givenContributorOn(board);
            givenSaveReturnsArgument();

            DailyUpdateResponse response = service.createDailyUpdate(user, null, create(null, null,
                    DailyUpdateMocks.line(ticket, 60, null)));

            verify(ticketService, never()).syncTicketPercentage(any(), eq(organizationId), any(), anyInt());
            assertThat(response.items().getFirst().progressSynced()).isFalse();
        }

        @Test
        void rejectedWriteBack_propagatesSoTheTransactionRollsBack() {
            Ticket ticket = DailyUpdateMocks.ticket(board, "ACME-1", "T", 10, user);
            givenAccessible(ticket);
            givenContributorOn(board);
            givenSaveReturnsArgument();
            doThrow(new ForbiddenException()).when(ticketService).syncTicketPercentage(user, organizationId, ticket.getId(), 60);

            assertThatThrownBy(() -> service.createDailyUpdate(user, null, create(null, null,
                    DailyUpdateMocks.line(ticket, 60, null))))
                    .isInstanceOf(ForbiddenException.class);
        }
    }

    @Nested
    class EditDailyUpdate {

        private Ticket ticketA;
        private Ticket ticketB;
        private DailyUpdateTicket itemA;
        private DailyUpdateTicket itemB;
        private DailyUpdate stored;

        @BeforeEach
        void setUpStoredUpdate() {
            ticketA = DailyUpdateMocks.ticket(board, "ACME-1", "A now", 10, user);
            ticketB = DailyUpdateMocks.ticket(board, "ACME-2", "B now", 20, user);
            itemA = DailyUpdateMocks.item(ticketA, 10, "a", 0);
            itemB = DailyUpdateMocks.item(ticketB, 20, null, 1);
            stored = storedUpdate(user, "old focus", "old questions", itemA, itemB);
        }

        @Test
        void authorChangesPercentageNoteAndOrder_updatesLinesInPlaceAndSetsEditedAt() {
            givenVisible(stored);
            givenAccessible(ticketA, ticketB);
            givenContributorOn(board);
            givenSaveReturnsArgument();

            DailyUpdateResponse response = service.editDailyUpdate(user, stored.getId(), edit(" new focus ", " ", 
                    DailyUpdateMocks.line(ticketB, 20, "nb"),
                    DailyUpdateMocks.line(ticketA, 10, "a2")));

            assertThat(stored.getItems()).containsExactly(itemB, itemA);
            assertThat(itemB.getPosition()).isZero();
            assertThat(itemA.getPosition()).isEqualTo(1);
            assertThat(itemB.getNote()).isEqualTo("nb");
            assertThat(itemA.getNote()).isEqualTo("a2");
            assertThat(itemA.getTicketTitle()).as("snapshot kept, not refreshed").isEqualTo("A now");
            assertThat(stored.getFocus()).isEqualTo("new focus");
            assertThat(stored.getQuestions()).isNull();
            assertThat(stored.getEditedAt()).isNotNull();
            assertThat(response.editedAt()).isNotNull();
            verify(dailyUpdateRepository).save(stored);
            verify(chatMessageService).touchDailyUpdateMessage(stored);
        }

        @Test
        void keptLineWithNewPercentage_changesItInPlace() {
            givenVisible(stored);
            givenAccessible(ticketA, ticketB);
            givenContributorOn(board);
            givenSaveReturnsArgument();

            service.editDailyUpdate(user, stored.getId(), edit(null, null,
                    DailyUpdateMocks.line(ticketA, 75, "a"), DailyUpdateMocks.line(ticketB, 20, null)));

            assertThat(stored.getItems()).containsExactly(itemA, itemB);
            assertThat(itemA.getPercentage()).isEqualTo(75);
        }

        @Test
        void addedTicket_getsSnapshotAndPosition() {
            Ticket ticketC = DailyUpdateMocks.ticket(board, "ACME-3", "C", 0);
            givenVisible(stored);
            givenAccessible(ticketA, ticketB, ticketC);
            givenContributorOn(board);
            givenSaveReturnsArgument();

            service.editDailyUpdate(user, stored.getId(), edit(null, null,
                    DailyUpdateMocks.line(ticketA, 10, "a"),
                    DailyUpdateMocks.line(ticketB, 20, null),
                    DailyUpdateMocks.line(ticketC, 5, "new")));

            assertThat(stored.getItems()).hasSize(3);
            DailyUpdateTicket added = stored.getItems().get(2);
            assertThat(added.getTicketId()).isEqualTo(ticketC.getId());
            assertThat(added.getTicketKey()).isEqualTo("ACME-3");
            assertThat(added.getBoardName()).isEqualTo("Fabrikam Board");
            assertThat(added.getPosition()).isEqualTo(2);
            assertThat(added.getDailyUpdate()).isSameAs(stored);
        }

        @Test
        void addedTicketOnNonMemberBoard_throwsNotFoundAndSavesNothing() {
            Ticket foreign = DailyUpdateMocks.ticket(DailyUpdateMocks.board("Other"), "OTH-1", "X", 0);
            givenVisible(stored);
            givenAccessible(ticketA, ticketB);

            assertThatThrownBy(() -> service.editDailyUpdate(user, stored.getId(), edit(null, null,
                    DailyUpdateMocks.line(ticketA, 10, "a"), DailyUpdateMocks.line(foreign, 5, null))))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode())
                                    .isEqualTo(ExceptionDomainKazanError.NOT_TICKET_FOUND.getCode()));

            verify(dailyUpdateRepository, never()).save(any());
            assertThat(stored.getItems()).containsExactly(itemA, itemB);
            assertThat(stored.getEditedAt()).isNull();
        }

        @Test
        void omittedLine_isRemoved() {
            givenVisible(stored);
            givenAccessible(ticketA, ticketB);
            givenContributorOn(board);
            givenSaveReturnsArgument();

            service.editDailyUpdate(user, stored.getId(), edit(null, null, DailyUpdateMocks.line(ticketB, 20, null)));

            assertThat(stored.getItems()).containsExactly(itemB);
            assertThat(itemB.getPosition()).isZero();
        }

        @Test
        void keptLineOnBoardTheAuthorLeft_survivesWithSnapshotAndWritesNothing() {
            // Ticket A is no longer reachable: the author left its board.
            givenVisible(stored);
            givenAccessible(ticketB);
            givenContributorOn(board);
            givenSaveReturnsArgument();

            DailyUpdateResponse response = service.editDailyUpdate(user, stored.getId(), edit(null, null,
                    DailyUpdateMocks.line(ticketA, 90, "still mine"), DailyUpdateMocks.line(ticketB, 20, null)));

            assertThat(stored.getItems()).containsExactly(itemA, itemB);
            assertThat(itemA.getPercentage()).isEqualTo(90);
            assertThat(itemA.getTicketKey()).isEqualTo("ACME-1");
            verify(ticketService, never()).syncTicketPercentage(any(), eq(organizationId), any(), anyInt());
            assertThat(response.items().getFirst().canOpen()).isFalse();
            assertThat(response.items().get(1).canOpen()).isTrue();
        }

        @Test
        void lineWithoutTicketKept_staysUnchangedAtItsIndex() {
            DailyUpdateTicket gone = DailyUpdateMocks.ticketlessItem("DEL-1", "Deleted ticket", 70, 1);
            stored = storedUpdate(user, null, null, itemA, gone, itemB);
            givenVisible(stored);
            givenAccessible(ticketA, ticketB);
            givenContributorOn(board);
            givenSaveReturnsArgument();

            service.editDailyUpdate(user, stored.getId(), edit(null, null,
                    DailyUpdateMocks.line(ticketB, 20, null), DailyUpdateMocks.line(ticketA, 10, "a")));

            assertThat(stored.getItems()).containsExactly(itemB, gone, itemA);
            assertThat(gone.getPercentage()).isEqualTo(70);
            assertThat(gone.getTicketKey()).isEqualTo("DEL-1");
            assertThat(stored.getItems()).extracting(DailyUpdateTicket::getPosition).containsExactly(0, 1, 2);
        }

        @Test
        void writeBack_onlyForAddedAndChangedLinesUnderTheCreateRule() {
            Ticket ticketC = DailyUpdateMocks.ticket(board, "ACME-3", "C", 0, user);
            Ticket ticketD = DailyUpdateMocks.ticket(board, "ACME-4", "D", 0, DailyUpdateMocks.user());
            Board viewerBoard = DailyUpdateMocks.board("Viewer board");
            Ticket ticketE = DailyUpdateMocks.ticket(viewerBoard, "VWR-1", "E", 0, user);
            givenVisible(stored);
            givenAccessible(ticketA, ticketB, ticketC, ticketD, ticketE);
            givenContributorOn(board);
            givenSaveReturnsArgument();

            DailyUpdateResponse response = service.editDailyUpdate(user, stored.getId(), edit(null, null,
                    DailyUpdateMocks.line(ticketA, 10, "a"),
                    DailyUpdateMocks.line(ticketB, 60, null),
                    DailyUpdateMocks.line(ticketC, 40, null),
                    DailyUpdateMocks.line(ticketD, 40, null),
                    DailyUpdateMocks.line(ticketE, 40, null)));

            verify(ticketService).syncTicketPercentage(user, organizationId, ticketB.getId(), 60);
            verify(ticketService).syncTicketPercentage(user, organizationId, ticketC.getId(), 40);
            verify(ticketService).syncTicketPercentage(user, organizationId, ticketD.getId(), 40);
            verify(ticketService, never()).syncTicketPercentage(eq(user), eq(organizationId), eq(ticketA.getId()), anyInt());
            verify(ticketService, never()).syncTicketPercentage(eq(user), eq(organizationId), eq(ticketE.getId()), anyInt());
            assertThat(response.items()).extracting(item -> item.progressSynced())
                    .containsExactly(false, true, true, true, false);
        }

        @Test
        void changedLineWhoseTicketAlreadyHoldsTheValue_doesNotSync() {
            ticketB.setPercentage(60);
            givenVisible(stored);
            givenAccessible(ticketA, ticketB);
            givenContributorOn(board);
            givenSaveReturnsArgument();

            service.editDailyUpdate(user, stored.getId(), edit(null, null,
                    DailyUpdateMocks.line(ticketA, 10, "a"), DailyUpdateMocks.line(ticketB, 60, null)));

            verify(ticketService, never()).syncTicketPercentage(any(), eq(organizationId), any(), anyInt());
        }

        @Test
        void previouslySyncedLineEditedWithoutSync_staysMarkedSynced() {
            itemA.setProgressSynced(true);
            givenVisible(stored);
            givenAccessible(ticketA, ticketB);
            givenContributorOn(board);
            givenSaveReturnsArgument();

            DailyUpdateResponse response = service.editDailyUpdate(user, stored.getId(), edit(null, null,
                    DailyUpdateMocks.line(ticketA, 10, "other note"), DailyUpdateMocks.line(ticketB, 20, null)));

            assertThat(itemA.isProgressSynced()).isTrue();
            assertThat(response.items().getFirst().progressSynced()).isTrue();
        }

        @Test
        void nonAuthor_throwsForbiddenAndChangesNothing() {
            User other = DailyUpdateMocks.user();
            when(organizationMemberQueryService.getColleagueUserIds(other.getId()))
                    .thenReturn(Set.of(other.getId(), user.getId()));
            when(dailyUpdateRepository.findOne(any(Specification.class))).thenReturn(Optional.of(stored));

            assertThatThrownBy(() -> service.editDailyUpdate(other, stored.getId(), edit(null, null,
                    DailyUpdateMocks.line(ticketA, 99, "x"))))
                    .isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException exception) ->
                            assertThat(exception.getErrorCode())
                                    .isEqualTo(ExceptionDomainKazanError.SEC_CANNOT_MODIFY_OTHERS_UPDATE.getCode()));

            verify(dailyUpdateRepository, never()).save(any());
            assertThat(itemA.getPercentage()).isEqualTo(10);
            verifyNoInteractions(ticketService);
            verifyNoInteractions(chatMessageService);
        }

        @Test
        void invisibleUpdate_throwsNotFound() {
            when(organizationMemberQueryService.getColleagueUserIds(user.getId())).thenReturn(Set.of(user.getId()));
            when(dailyUpdateRepository.findOne(any(Specification.class))).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.editDailyUpdate(user, UUID.randomUUID(), edit(null, null,
                    DailyUpdateMocks.line(ticketA, 10, null))))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode())
                                    .isEqualTo(ExceptionDomainKazanError.NOT_DAILY_UPDATE_FOUND.getCode()));

            verify(dailyUpdateRepository, never()).save(any());
        }

        @Test
        void editRequestBreakingLimits_throwsValidationException() {
            givenVisible(stored);

            assertThatThrownBy(() -> service.editDailyUpdate(user, stored.getId(), edit(null, null,
                    DailyUpdateMocks.line(ticketA, 10, "n".repeat(501)))))
                    .isInstanceOf(ValidationException.class);

            verify(dailyUpdateRepository, never()).save(any());
        }
    }

    @Nested
    class DeleteDailyUpdate {

        @Test
        void author_deletesUpdateWithoutTouchingItsLines() {
            Ticket ticket = DailyUpdateMocks.ticket(board, "ACME-1", "T", 10, user);
            DailyUpdateTicket item = DailyUpdateMocks.item(ticket, 10, null, 0);
            DailyUpdate stored = storedUpdate(user, null, null, item);
            givenVisible(stored);

            service.deleteDailyUpdate(user, stored.getId());

            verify(dailyUpdateRepository).deleteByIdWithoutRelations(stored.getId());
            verify(dailyUpdateRepository, never()).delete(any(DailyUpdate.class));
            assertThat(stored.getItems()).containsExactly(item);
            verifyNoInteractions(ticketService);
            verify(chatMessageService).removeDailyUpdateMessage(stored);
        }

        @Test
        void nonAuthor_throwsForbidden() {
            DailyUpdate stored = storedUpdate(DailyUpdateMocks.user(), null, null);
            givenVisible(stored);

            assertThatThrownBy(() -> service.deleteDailyUpdate(user, stored.getId()))
                    .isInstanceOf(ForbiddenException.class);

            verify(dailyUpdateRepository, never()).deleteByIdWithoutRelations(any());
            verifyNoInteractions(chatMessageService);
        }

        @Test
        void invisibleUpdate_throwsNotFound() {
            when(organizationMemberQueryService.getColleagueUserIds(user.getId())).thenReturn(Set.of(user.getId()));
            when(dailyUpdateRepository.findOne(any(Specification.class))).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.deleteDailyUpdate(user, UUID.randomUUID()))
                    .isInstanceOf(NotFoundException.class);

            verify(dailyUpdateRepository, never()).deleteByIdWithoutRelations(any());
        }
    }

    @Nested
    @DisplayName("Posting an agent's notice under its message of the day in the Updates channel")
    class PostAgentNotice {

        private static final String TICKET_KEY = "KZN-7";
        private static final String NOTICE = "Plan v2 is waiting for approval";
        private static final String LABEL = "Reviewer";
        private static final String TODAY = "2026-12-08";
        private static final AgentWorkPhase PHASE = AgentWorkPhase.PLAN_WAITING;

        private final UUID updatesChannelId = UUID.randomUUID();
        private final UUID reviewerId = UUID.randomUUID();
        private final UUID dayMessageId = UUID.randomUUID();

        /**
         * A ticket of the agent's work with the given key. The agent is no member of its board, so the ticket
         * gets no line on a card and the notice goes under the agent's plain message of the day.
         */
        private Ticket aTicket(String key) {
            return DailyUpdateMocks.ticket(board, key, "Agent work", 0);
        }

        /** The chat's own parser, which reads the tokens of a stored message. */
        private final MentionParser chatParser = new MentionParser(new LoggingService());

        /** The organization has an Updates channel. */
        private void givenUpdatesChannel() {
            when(chatChannelQueryService.findDailyUpdateChannelId(organizationId))
                    .thenReturn(Optional.of(updatesChannelId));
        }

        /**
         * The chat stores every send of the plain message of the day as the same message, as a repeated send with
         * the same nonce does.
         */
        private void givenDayMessageStored() {
            ChatMessageResponse storedDayMessage = mock(ChatMessageResponse.class);
            when(storedDayMessage.id()).thenReturn(dayMessageId);
            when(chatMessageService.postMessage(eq(user), eq(organizationId), any(ChatMessageCreateRequest.class),
                    eq(List.of()))).thenReturn(storedDayMessage);
        }

        /** The chat stores every reply under the message of the day. */
        private void givenReplyStored() {
            ChatMessageResponse storedReply = mock(ChatMessageResponse.class);
            when(storedReply.id()).thenReturn(UUID.randomUUID());
            when(chatThreadService.replyInThread(eq(user), eq(organizationId), eq(dayMessageId), any(), any()))
                    .thenReturn(storedReply);
        }

        /**
         * The reviewer can read the Updates channel, has an active account and may open Kazan, so the chat accepts a
         * mention of them.
         */
        private void givenTheReviewerCanReadTheChannelWithKazan() {
            when(chatChannelQueryService.canRead(organizationId, reviewerId, updatesChannelId)).thenReturn(true);
            when(organizationMemberQueryService.listActiveMemberSummaries(eq(organizationId), any(Instant.class)))
                    .thenReturn(List.of(DailyUpdateMocks.anActiveMember(reviewerId)));
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, List.of(reviewerId)))
                    .thenReturn(Set.of(reviewerId));
        }

        /**
         * The plain message of the day says whose updates of which day it is and carries a nonce of the agent and
         * the business day. The reply leads with the label and a mention of each recipient, so nothing in the text can
         * hide the mentions, and below them holds the ticket's key and the text, under a nonce of its own.
         */
        @Test
        @DisplayName("The plain message names the day under the agent's nonce of the day; the reply leads with the label and the reviewer's mention, then the key and the text")
        void readableRecipient_dayMessageAndReplyHaveTheirShape() {
            // Arrange
            // The channel exists, and the reviewer can read it and may open Kazan.
            givenUpdatesChannel();
            givenTheReviewerCanReadTheChannelWithKazan();
            // The chat stores the message of the day and the reply.
            givenDayMessageStored();
            givenReplyStored();

            // Act: the agent posts the notice.
            service.postAgentNotice(user, organizationId, aTicket(TICKET_KEY), PHASE, NOTICE, LABEL, List.of(reviewerId));

            // Assert
            // The plain message names the day in the Updates channel under the agent's nonce of the day.
            ArgumentCaptor<ChatMessageCreateRequest> sentDayMessage =
                    ArgumentCaptor.forClass(ChatMessageCreateRequest.class);
            verify(chatMessageService).postMessage(eq(user), eq(organizationId), sentDayMessage.capture(),
                    eq(List.of()));
            ChatMessageCreateRequest dayMessage = sentDayMessage.getValue();
            assertThat(dayMessage.content()).isEqualTo("Updates of " + TODAY);
            assertThat(dayMessage.channelId()).isEqualTo(updatesChannelId);
            assertThat(dayMessage.threadId()).isNull();
            assertThat(dayMessage.clientNonce()).isEqualTo(user.getId() + ":" + TODAY);
            // The reply goes under the message of the day: the label and the mention first, then the key and the text.
            ArgumentCaptor<String> content = ArgumentCaptor.forClass(String.class);
            ArgumentCaptor<String> nonce = ArgumentCaptor.forClass(String.class);
            verify(chatThreadService).replyInThread(eq(user), eq(organizationId), eq(dayMessageId), content.capture(),
                    nonce.capture());
            assertThat(content.getValue())
                    .isEqualTo(LABEL + ": <@" + reviewerId + ">\n" + TICKET_KEY + ": " + NOTICE);
            assertThat(nonce.getValue()).isNotEqualTo(dayMessage.clientNonce());
            assertThat(UUID.fromString(nonce.getValue())).isNotNull();
        }

        /**
         * The text can carry what the agent's session reported, so every token start in it is written as a
         * look-alike: a member's token, the everyone token and a ticket token keep their shape for the reader but
         * are no tokens. The reply then mentions only the recipients and refers to no ticket, which the chat would
         * refuse the whole reply for when the agent cannot open it.
         */
        @Test
        @DisplayName("User and ticket tokens in the text start with a look-alike, so only the recipients are mentioned")
        void tokensInTheText_startWithALookAlike() {
            // Arrange
            // The channel exists, and the reviewer can read it and may open Kazan.
            givenUpdatesChannel();
            givenTheReviewerCanReadTheChannelWithKazan();
            // The chat stores the message of the day and the reply.
            givenDayMessageStored();
            givenReplyStored();
            // A text that mentions another member and everyone, and refers to a ticket.
            UUID otherMemberId = UUID.randomUUID();
            UUID ticketId = UUID.randomUUID();
            String textWithTokens = "Session: https://claude.ai/<@" + otherMemberId + "> <@everyone> <#" + ticketId
                    + ">";

            // Act: the agent posts the notice.
            service.postAgentNotice(user, organizationId, aTicket(TICKET_KEY), PHASE, textWithTokens, LABEL, List.of(reviewerId));

            // Assert: each token of the text starts with the look-alike, and the reviewer is the only mention.
            ArgumentCaptor<String> content = ArgumentCaptor.forClass(String.class);
            verify(chatThreadService).replyInThread(eq(user), eq(organizationId), eq(dayMessageId), content.capture(),
                    any());
            assertThat(content.getValue()).isEqualTo(LABEL + ": <@" + reviewerId + ">\n" + TICKET_KEY
                    + ": Session: https://claude.ai/‹@" + otherMemberId + "> ‹@everyone> ‹#" + ticketId + ">");
        }

        /**
         * A session link can wrap a token in a second pair of brackets, such as "<<@everyone>>". With every token
         * start written as a look-alike, neither pair forms a token, so the chat reads only the recipients' mentions
         * in the reply.
         */
        @Test
        @DisplayName("Everyone and here in doubled brackets mention nobody, so only the recipients are mentioned")
        void everyoneAndHereInDoubledBrackets_mentionOnlyTheRecipients() {
            // Arrange
            // The channel exists, and the reviewer can read it and may open Kazan.
            givenUpdatesChannel();
            givenTheReviewerCanReadTheChannelWithKazan();
            // The chat stores the message of the day and the reply.
            givenDayMessageStored();
            givenReplyStored();
            // A session link that wraps the everyone and here tokens in a second pair of brackets.
            String textWithDoubledBrackets = "Session: https://s/<<@everyone>> https://s/<<@here>>";

            // Act: the agent posts the notice.
            service.postAgentNotice(user, organizationId, aTicket(TICKET_KEY), PHASE, textWithDoubledBrackets, LABEL,
                    List.of(reviewerId));

            // Assert: the chat reads the reviewer's mention and nothing else in the reply.
            ArgumentCaptor<String> content = ArgumentCaptor.forClass(String.class);
            verify(chatThreadService).replyInThread(eq(user), eq(organizationId), eq(dayMessageId), content.capture(),
                    any());
            assertThat(chatParser.parse(content.getValue()))
                    .isEqualTo(new ParsedMentions(List.of(reviewerId), false, false, List.of()));
        }

        /**
         * Tokens inside an inline code span are no tokens, but a cut that drops the span's closing backtick ends the
         * code, and the chat would read them. With every token start written as a look-alike, the cut text holds no
         * token, so the chat reads only the recipients' mentions in the reply.
         */
        @Test
        @DisplayName("A cut that drops a code span's closing backtick leaves no token, so only the recipients are mentioned")
        void cutThatOpensACodeSpan_mentionsOnlyTheRecipients() {
            // Arrange
            // The channel exists, and the reviewer can read it and may open Kazan.
            givenUpdatesChannel();
            givenTheReviewerCanReadTheChannelWithKazan();
            // The chat stores the message of the day and the reply.
            givenDayMessageStored();
            givenReplyStored();
            // A code span with a member's, the everyone and a ticket token that closes only after the chat's limit.
            String textWithALongCodeSpan = "`<@" + UUID.randomUUID() + "> <@everyone> <#" + UUID.randomUUID() + "> "
                    + "x".repeat(2000) + "`";

            // Act: the agent posts the notice.
            service.postAgentNotice(user, organizationId, aTicket(TICKET_KEY), PHASE, textWithALongCodeSpan, LABEL,
                    List.of(reviewerId));

            // Assert
            ArgumentCaptor<String> content = ArgumentCaptor.forClass(String.class);
            verify(chatThreadService).replyInThread(eq(user), eq(organizationId), eq(dayMessageId), content.capture(),
                    any());
            // The text was cut before the closing backtick, so the code span is open.
            assertThat(content.getValue()).endsWith("x…");
            // The chat reads the reviewer's mention and nothing else in the reply.
            assertThat(chatParser.parse(content.getValue()))
                    .isEqualTo(new ParsedMentions(List.of(reviewerId), false, false, List.of()));
        }

        /**
         * A ticket's key starts with its board's prefix, which may hold any characters, so every token start in the
         * key is written as a look-alike too. The chat then reads only the recipients' mentions in the reply.
         */
        @Test
        @DisplayName("A ticket key holding the here token mentions nobody, so only the recipients are mentioned")
        void ticketKeyHoldingTheHereToken_mentionsOnlyTheRecipients() {
            // Arrange
            // The channel exists, and the reviewer can read it and may open Kazan.
            givenUpdatesChannel();
            givenTheReviewerCanReadTheChannelWithKazan();
            // The chat stores the message of the day and the reply.
            givenDayMessageStored();
            givenReplyStored();
            // A ticket on a board whose prefix is the here token.
            String keyWithTheHereToken = "<@here>-7";

            // Act: the agent posts the notice.
            service.postAgentNotice(user, organizationId, aTicket(keyWithTheHereToken), PHASE, NOTICE, LABEL, List.of(reviewerId));

            // Assert
            ArgumentCaptor<String> content = ArgumentCaptor.forClass(String.class);
            verify(chatThreadService).replyInThread(eq(user), eq(organizationId), eq(dayMessageId), content.capture(),
                    any());
            // The key keeps its shape for the reader.
            assertThat(content.getValue()).contains("\n‹@here>-7: " + NOTICE);
            // The chat reads the reviewer's mention and nothing else in the reply.
            assertThat(chatParser.parse(content.getValue()))
                    .isEqualTo(new ParsedMentions(List.of(reviewerId), false, false, List.of()));
        }

        /**
         * A text longer than the chat accepts in one message is cut and ends with an ellipsis, so the reply is
         * exactly as long as the chat allows and still holds the mention and the key.
         */
        @Test
        @DisplayName("A text too long for one chat message is cut with an ellipsis, and the mention and the key stay")
        void textTooLong_isCutToFitOneMessage() {
            // Arrange
            // The channel exists, and the reviewer can read it and may open Kazan.
            givenUpdatesChannel();
            givenTheReviewerCanReadTheChannelWithKazan();
            // The chat stores the message of the day and the reply.
            givenDayMessageStored();
            givenReplyStored();
            // A text as long as a whole chat message.
            String longText = "x".repeat(2000);

            // Act: the agent posts the notice.
            service.postAgentNotice(user, organizationId, aTicket(TICKET_KEY), PHASE, longText, LABEL, List.of(reviewerId));

            // Assert: the reply fills the chat's 2000 characters: the mention, the key, the cut text and the ellipsis.
            ArgumentCaptor<String> content = ArgumentCaptor.forClass(String.class);
            verify(chatThreadService).replyInThread(eq(user), eq(organizationId), eq(dayMessageId), content.capture(),
                    any());
            String replyBeforeTheText = LABEL + ": <@" + reviewerId + ">\n" + TICKET_KEY + ": ";
            assertThat(content.getValue()).isEqualTo(
                    replyBeforeTheText + "x".repeat(2000 - replyBeforeTheText.length() - 1) + "…");
        }

        /** Without an Updates channel there is nowhere to post, so nothing is posted and nobody is checked. */
        @Test
        @DisplayName("Without an Updates channel nothing is posted")
        void noUpdatesChannel_postsNothing() {
            // Arrange: the organization has no Updates channel.
            when(chatChannelQueryService.findDailyUpdateChannelId(organizationId)).thenReturn(Optional.empty());

            // Act: the agent posts the notice.
            service.postAgentNotice(user, organizationId, aTicket(TICKET_KEY), PHASE, NOTICE, LABEL, List.of(reviewerId));

            // Assert: no reader is checked and nothing is posted.
            verify(chatChannelQueryService, never()).canRead(any(), any(), any());
            verifyNoInteractions(chatMessageService, chatThreadService);
        }

        /** A recipient who cannot read the Updates channel is left out of the mentions, and the others stay. */
        @Test
        @DisplayName("A recipient who cannot read the Updates channel is not mentioned")
        void unreadableRecipient_isLeftOut() {
            // Arrange
            // The channel exists, and the reviewer can read it and may open Kazan.
            UUID outsiderId = UUID.randomUUID();
            givenUpdatesChannel();
            givenTheReviewerCanReadTheChannelWithKazan();
            // The other recipient cannot read the channel.
            when(chatChannelQueryService.canRead(organizationId, outsiderId, updatesChannelId)).thenReturn(false);
            // The chat stores the message of the day and the reply.
            givenDayMessageStored();
            givenReplyStored();

            // Act: the agent posts the notice for both.
            service.postAgentNotice(user, organizationId, aTicket(TICKET_KEY), PHASE, NOTICE, LABEL, List.of(reviewerId, outsiderId));

            // Assert: only the reviewer is mentioned.
            ArgumentCaptor<String> content = ArgumentCaptor.forClass(String.class);
            verify(chatThreadService).replyInThread(eq(user), eq(organizationId), eq(dayMessageId), content.capture(),
                    any());
            assertThat(content.getValue()).startsWith(LABEL + ": <@" + reviewerId + ">\n");
            assertThat(content.getValue()).doesNotContain(outsiderId.toString());
        }

        /**
         * A reader of the Updates channel who may not open Kazan is left out of the mentions, because the chat
         * refuses a mention of such a person and would refuse the notice for everyone; the others stay.
         */
        @Test
        @DisplayName("A reader of the Updates channel who may not open Kazan is not mentioned")
        void readerWithoutKazan_isLeftOut() {
            // Arrange
            // The channel exists, and both the reviewer and an admin can read it.
            UUID adminWithoutKazanId = UUID.randomUUID();
            givenUpdatesChannel();
            when(chatChannelQueryService.canRead(organizationId, reviewerId, updatesChannelId)).thenReturn(true);
            when(chatChannelQueryService.canRead(organizationId, adminWithoutKazanId, updatesChannelId))
                    .thenReturn(true);
            // Both have an active account.
            when(organizationMemberQueryService.listActiveMemberSummaries(eq(organizationId), any(Instant.class)))
                    .thenReturn(List.of(DailyUpdateMocks.anActiveMember(reviewerId),
                            DailyUpdateMocks.anActiveMember(adminWithoutKazanId)));
            // Only the reviewer may open Kazan.
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN,
                    List.of(reviewerId, adminWithoutKazanId))).thenReturn(Set.of(reviewerId));
            // The chat stores the message of the day and the reply.
            givenDayMessageStored();
            givenReplyStored();

            // Act: the agent posts the notice for both.
            service.postAgentNotice(user, organizationId, aTicket(TICKET_KEY), PHASE, NOTICE, LABEL,
                    List.of(reviewerId, adminWithoutKazanId));

            // Assert: only the reviewer is mentioned.
            ArgumentCaptor<String> content = ArgumentCaptor.forClass(String.class);
            verify(chatThreadService).replyInThread(eq(user), eq(organizationId), eq(dayMessageId), content.capture(),
                    any());
            assertThat(content.getValue()).startsWith(LABEL + ": <@" + reviewerId + ">\n");
            assertThat(content.getValue()).doesNotContain(adminWithoutKazanId.toString());
        }

        /**
         * When no recipient can read the Updates channel, the notice tells nobody, so nothing is posted and nobody's
         * Kazan access is read.
         */
        @Test
        @DisplayName("When no recipient can read the Updates channel nothing is posted")
        void noRecipientCanRead_postsNothing() {
            // Arrange: the channel exists, and the reviewer cannot read it.
            givenUpdatesChannel();
            when(chatChannelQueryService.canRead(organizationId, reviewerId, updatesChannelId)).thenReturn(false);

            // Act: the agent posts the notice.
            service.postAgentNotice(user, organizationId, aTicket(TICKET_KEY), PHASE, NOTICE, LABEL, List.of(reviewerId));

            // Assert: no Kazan access is read and nothing is posted.
            verifyNoInteractions(appAccessQueryService, chatMessageService, chatThreadService);
        }

        /**
         * Two notices of the same agent on the same day send the plain message of the day under the same nonce, so
         * the chat returns the stored message the second time, and both replies go under that one message.
         */
        @Test
        @DisplayName("Two notices on the same day reuse the message of the day")
        void sameDay_reusesTheDayMessage() {
            // Arrange
            // The channel exists, and the reviewer can read it and may open Kazan.
            givenUpdatesChannel();
            givenTheReviewerCanReadTheChannelWithKazan();
            // The chat answers both sends of the message of the day with the same message, and stores each reply.
            givenDayMessageStored();
            givenReplyStored();

            // Act: two notices on the same day.
            service.postAgentNotice(user, organizationId, aTicket(TICKET_KEY), PHASE, NOTICE, LABEL, List.of(reviewerId));
            service.postAgentNotice(user, organizationId, aTicket("KZN-8"), PHASE, NOTICE, LABEL, List.of(reviewerId));

            // Assert: both sends of the message of the day carry the same nonce, and both replies go under it.
            ArgumentCaptor<ChatMessageCreateRequest> sentDayMessages =
                    ArgumentCaptor.forClass(ChatMessageCreateRequest.class);
            verify(chatMessageService, times(2)).postMessage(eq(user), eq(organizationId), sentDayMessages.capture(),
                    eq(List.of()));
            List<ChatMessageCreateRequest> dayMessages = sentDayMessages.getAllValues();
            assertThat(dayMessages.get(1).clientNonce()).isEqualTo(dayMessages.get(0).clientNonce());
            verify(chatThreadService, times(2)).replyInThread(eq(user), eq(organizationId),
                    eq(dayMessageId), any(), any());
        }

        /**
         * When the agent has a card of today, the notice replies under the card's entry in the Updates channel, so
         * the day's notices and the card read as one entry, and no plain message of the day is posted.
         */
        @Test
        @DisplayName("With a card of today the notice replies under the card's entry and posts no plain message of the day")
        void cardOfToday_noticeGoesUnderTheCardsEntry() {
            // Arrange
            // The channel exists, and the reviewer can read it and may open Kazan.
            givenUpdatesChannel();
            givenTheReviewerCanReadTheChannelWithKazan();
            // The agent has a card of today with its entry in the channel.
            DailyUpdate card = storedUpdate(user, "The tickets I work on today; each line says where my work stands.",
                    null);
            // The repository finds it as the agent's first update since 00:00 in Istanbul of the fixed business day.
            when(dailyUpdateRepository
                    .findFirstByAuthor_IdAndOrganizationIdAndCreatedAtGreaterThanEqualOrderByCreatedAtAsc(user.getId(),
                            organizationId, Instant.parse("2026-12-07T21:00:00Z"))).thenReturn(Optional.of(card));
            UUID cardEntryId = UUID.randomUUID();
            when(chatMessageQueryService.findDailyUpdateEntryId(card.getId())).thenReturn(Optional.of(cardEntryId));
            // The chat stores the reply under the card's entry.
            ChatMessageResponse storedReply = mock(ChatMessageResponse.class);
            when(storedReply.id()).thenReturn(UUID.randomUUID());
            when(chatThreadService.replyInThread(eq(user), eq(organizationId), eq(cardEntryId), any(), any()))
                    .thenReturn(storedReply);

            // Act: the agent posts the notice.
            service.postAgentNotice(user, organizationId, aTicket(TICKET_KEY), PHASE, NOTICE, LABEL,
                    List.of(reviewerId));

            // Assert
            // The reply under the card's entry leads with the label and the mention, then the key and the text.
            ArgumentCaptor<String> content = ArgumentCaptor.forClass(String.class);
            verify(chatThreadService).replyInThread(eq(user), eq(organizationId), eq(cardEntryId), content.capture(),
                    any());
            assertThat(content.getValue())
                    .isEqualTo(LABEL + ": <@" + reviewerId + ">\n" + TICKET_KEY + ": " + NOTICE);
            // No plain message of the day is posted.
            verify(chatMessageService, never()).postMessage(any(), any(), any(), anyList());
        }
    }

    @Nested
    @DisplayName("Recording where an agent's work on a ticket stands on the agent's card of today")
    class RecordAgentTicketPhase {

        private static final String CARD_FOCUS = "The tickets I work on today; each line says where my work stands.";

        private Ticket workedTicket;

        @BeforeEach
        void setUpTheWorkedTicket() {
            workedTicket = DailyUpdateMocks.ticket(board, "KZN-7", "Agent work", 0, user);
        }

        /** A card of today that already names the given number of other tickets, each at 50 percent. */
        private DailyUpdate aCardNaming(int ticketCount) {
            List<DailyUpdateTicket> items = new ArrayList<>();
            // One line per other ticket, in card order.
            for (int position = 0; position < ticketCount; position++) {
                Ticket otherTicket = DailyUpdateMocks.ticket(board, "KZN-" + (100 + position), "Other", 50, user);
                items.add(DailyUpdateMocks.item(otherTicket, 50, "Building the approved plan.", position));
            }
            return storedUpdate(user, CARD_FOCUS, null, items.toArray(new DailyUpdateTicket[0]));
        }

        /**
         * The agent's first phase of the business day posts its card, under the agent's card lock, with the
         * ticket's line at the phase's percentage and note, and writes that percentage to the ticket as a person's
         * update would.
         */
        @Test
        @DisplayName("The first phase of the day posts the card with the ticket's line and writes the percentage to the ticket")
        void firstPhaseOfTheDay_postsTheCardAndWritesThePercentage() {
            // Arrange
            // The agent is a contributor on the ticket's board and has no card today.
            givenAccessible(workedTicket);
            givenContributorOn(board);
            givenSaveReturnsArgument();

            // Act: the agent's plan waits for a decision.
            service.recordAgentTicketPhase(user, organizationId, workedTicket.getId(), AgentWorkPhase.PLAN_WAITING);

            // Assert
            // The agent's card lock is taken, and today's card is looked for from the start of the business day.
            verify(dailyUpdateRepository).lockAgentCard("daily-update-agent-card:" + user.getId());
            verify(dailyUpdateRepository)
                    .findFirstByAuthor_IdAndOrganizationIdAndCreatedAtGreaterThanEqualOrderByCreatedAtAsc(
                            user.getId(), organizationId, Instant.parse("2026-12-07T21:00:00Z"));
            // The card is posted with the card's focus and one line for the ticket at the phase.
            ArgumentCaptor<DailyUpdate> savedCard = ArgumentCaptor.forClass(DailyUpdate.class);
            verify(dailyUpdateRepository).save(savedCard.capture());
            assertThat(savedCard.getValue().getFocus()).isEqualTo(CARD_FOCUS);
            assertThat(savedCard.getValue().getQuestions()).isNull();
            assertThat(savedCard.getValue().getOrganizationId()).isEqualTo(organizationId);
            assertThat(savedCard.getValue().getItems()).singleElement().satisfies((DailyUpdateTicket line) -> {
                assertThat(line.getTicketId()).isEqualTo(workedTicket.getId());
                assertThat(line.getPercentage()).isEqualTo(25);
                assertThat(line.getNote()).isEqualTo("The plan waits for a decision.");
            });
            // The ticket shows the phase's percentage.
            verify(ticketService).syncTicketPercentage(user, organizationId, workedTicket.getId(), 25);
        }

        /**
         * A later phase edits the card of today: the ticket's line shows the new phase and its percentage goes to
         * the ticket, while every other line keeps its place, percentage and note.
         */
        @Test
        @DisplayName("A later phase edits the ticket's line and keeps the other lines")
        void laterPhase_editsTheTicketsLineAndKeepsTheOthers() {
            // Arrange
            // The card of today shows another ticket in review and the worked ticket's plan waiting.
            Ticket otherTicket = DailyUpdateMocks.ticket(board, "KZN-1", "Other", 90, user);
            DailyUpdateTicket otherLine = DailyUpdateMocks.item(otherTicket, 90,
                    "The pull request waits for a review.", 0);
            DailyUpdateTicket workedLine = DailyUpdateMocks.item(workedTicket, 25, "The plan waits for a decision.", 1);
            DailyUpdate card = storedUpdate(user, CARD_FOCUS, null, otherLine, workedLine);
            // The repository finds it as the agent's first update since 00:00 in Istanbul of the fixed business day.
            when(dailyUpdateRepository
                    .findFirstByAuthor_IdAndOrganizationIdAndCreatedAtGreaterThanEqualOrderByCreatedAtAsc(user.getId(),
                            organizationId, Instant.parse("2026-12-07T21:00:00Z"))).thenReturn(Optional.of(card));
            givenVisible(card);
            // The agent is a contributor on both tickets' board.
            givenAccessible(workedTicket, otherTicket);
            givenContributorOn(board);
            givenSaveReturnsArgument();

            // Act: the agent builds the approved plan.
            service.recordAgentTicketPhase(user, organizationId, workedTicket.getId(), AgentWorkPhase.BUILDING);

            // Assert
            // The other line stays first and unchanged; the worked line shows building.
            assertThat(card.getItems()).containsExactly(otherLine, workedLine);
            assertThat(otherLine.getPercentage()).isEqualTo(90);
            assertThat(otherLine.getNote()).isEqualTo("The pull request waits for a review.");
            assertThat(workedLine.getPercentage()).isEqualTo(50);
            assertThat(workedLine.getNote()).isEqualTo("Building the approved plan.");
            assertThat(card.getEditedAt()).isNotNull();
            // Only the worked ticket's percentage is written, and the card's entry is marked edited.
            verify(ticketService).syncTicketPercentage(user, organizationId, workedTicket.getId(), 50);
            verify(ticketService, never()).syncTicketPercentage(any(), any(), eq(otherTicket.getId()), anyInt());
            verify(chatMessageService).touchDailyUpdateMessage(card);
        }

        /**
         * A ticket on a board the agent is not a member of cannot be named on an update, so it gets no line: no card
         * is posted and no percentage is written.
         */
        @Test
        @DisplayName("A ticket the agent may not name gets no line")
        void ticketTheAgentMayNotName_writesNoLine() {
            // Arrange: the ticket is on a board the agent is not a member of, so no ticket is accessible.

            // Act: the agent's plan waits for a decision.
            service.recordAgentTicketPhase(user, organizationId, workedTicket.getId(), AgentWorkPhase.PLAN_WAITING);

            // Assert: nothing is saved, written to the ticket or posted.
            verify(dailyUpdateRepository, never()).save(any(DailyUpdate.class));
            verifyNoInteractions(ticketService, chatMessageService);
        }

        /**
         * A ticket a person took over from the agent keeps the progress that person set, so a phase the agent's
         * earlier work still reports, such as a closed pull request, writes no line and no percentage.
         */
        @Test
        @DisplayName("A ticket the agent is no longer assigned to gets no line, so its progress stays")
        void ticketTakenOverByAPerson_writesNoLine() {
            // Arrange
            // A person took the ticket over at 60 percent, so only that person is assigned to it now.
            Ticket takenOverTicket = DailyUpdateMocks.ticket(board, "KZN-9", "Taken over", 60,
                    DailyUpdateMocks.user());
            // The agent may still name the ticket, as a member of its board.
            givenAccessible(takenOverTicket);

            // Act: the agent's closed pull request sends the ticket back to the start.
            service.recordAgentTicketPhase(user, organizationId, takenOverTicket.getId(), AgentWorkPhase.BACK_TO_TODO);

            // Assert: nothing is saved, written to the ticket or posted.
            verify(dailyUpdateRepository, never()).save(any(DailyUpdate.class));
            verifyNoInteractions(ticketService, chatMessageService);
        }

        /** A line that already shows the phase is not written again, so the card is not marked edited. */
        @Test
        @DisplayName("A line that already shows the phase is not written again")
        void lineAlreadyShowsThePhase_writesNothing() {
            // Arrange: the card of today already shows the worked ticket's plan waiting.
            DailyUpdate card = storedUpdate(user, CARD_FOCUS, null,
                    DailyUpdateMocks.item(workedTicket, 25, "The plan waits for a decision.", 0));
            // The repository finds it as the agent's first update since 00:00 in Istanbul of the fixed business day.
            when(dailyUpdateRepository
                    .findFirstByAuthor_IdAndOrganizationIdAndCreatedAtGreaterThanEqualOrderByCreatedAtAsc(user.getId(),
                            organizationId, Instant.parse("2026-12-07T21:00:00Z"))).thenReturn(Optional.of(card));
            givenAccessible(workedTicket);

            // Act: the same phase is reported again.
            service.recordAgentTicketPhase(user, organizationId, workedTicket.getId(), AgentWorkPhase.PLAN_WAITING);

            // Assert: the card is not edited.
            verify(dailyUpdateRepository, never()).save(any(DailyUpdate.class));
            assertThat(card.getEditedAt()).isNull();
            verifyNoInteractions(ticketService, chatMessageService);
        }

        /**
         * A card that already names the most tickets an update may name gets no new line, because the edit would be
         * refused and take the agent's notice with it.
         */
        @Test
        @DisplayName("A full card gets no new line")
        void fullCard_getsNoNewLine() {
            // Arrange: the card of today names 30 other tickets.
            DailyUpdate card = aCardNaming(30);
            // The repository finds it as the agent's first update since 00:00 in Istanbul of the fixed business day.
            when(dailyUpdateRepository
                    .findFirstByAuthor_IdAndOrganizationIdAndCreatedAtGreaterThanEqualOrderByCreatedAtAsc(user.getId(),
                            organizationId, Instant.parse("2026-12-07T21:00:00Z"))).thenReturn(Optional.of(card));
            givenAccessible(workedTicket);

            // Act: the agent starts on one more ticket.
            service.recordAgentTicketPhase(user, organizationId, workedTicket.getId(), AgentWorkPhase.PLANNING);

            // Assert: the card is not edited.
            verify(dailyUpdateRepository, never()).save(any(DailyUpdate.class));
            assertThat(card.getItems()).hasSize(30);
        }
    }

    @Nested
    @DisplayName("Posting an agent's notice about a duty run in the Updates channel")
    class PostAgentDutyNotice {

        private static final String NOTICE = "The run failed: SESSION_FAILED.";
        private static final String LABEL = "Named person";

        private final UUID runId = UUID.randomUUID();
        private final UUID updatesChannelId = UUID.randomUUID();
        private final UUID namedPersonId = UUID.randomUUID();
        private final UUID dayMessageId = UUID.randomUUID();

        /** The organization has an Updates channel. */
        private void givenUpdatesChannel() {
            when(chatChannelQueryService.findDailyUpdateChannelId(organizationId))
                    .thenReturn(Optional.of(updatesChannelId));
        }

        /** The named person can read the Updates channel, has an active account and may open Kazan. */
        private void givenTheNamedPersonCanReadTheChannelWithKazan() {
            when(chatChannelQueryService.canRead(organizationId, namedPersonId, updatesChannelId)).thenReturn(true);
            when(organizationMemberQueryService.listActiveMemberSummaries(eq(organizationId), any(Instant.class)))
                    .thenReturn(List.of(DailyUpdateMocks.anActiveMember(namedPersonId)));
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, List.of(namedPersonId)))
                    .thenReturn(Set.of(namedPersonId));
        }

        /** The chat stores the plain message of the day and the reply under it. */
        private void givenDayMessageAndReplyStored() {
            ChatMessageResponse storedDayMessage = mock(ChatMessageResponse.class);
            when(storedDayMessage.id()).thenReturn(dayMessageId);
            when(chatMessageService.postMessage(eq(user), eq(organizationId), any(ChatMessageCreateRequest.class),
                    eq(List.of()))).thenReturn(storedDayMessage);
            ChatMessageResponse storedReply = mock(ChatMessageResponse.class);
            when(storedReply.id()).thenReturn(UUID.randomUUID());
            when(chatThreadService.replyInThread(eq(user), eq(organizationId), eq(dayMessageId), any(), any()))
                    .thenReturn(storedReply);
        }

        /**
         * The reply leads with the label and the named person's mention, then says that it is about a duty run. Its
         * nonce names the run, so the chat answers a repeated notice with the first reply.
         */
        @Test
        @DisplayName("The reply leads with the label and the mention, then Duty run and the text, under the run's nonce")
        void readableNamedPerson_replyHasItsShapeUnderTheRunsNonce() {
            // Arrange
            // The channel exists, and the named person can read it and may open Kazan.
            givenUpdatesChannel();
            givenTheNamedPersonCanReadTheChannelWithKazan();
            // The chat stores the message of the day and the reply.
            givenDayMessageAndReplyStored();

            // Act: the agent posts the notice.
            service.postAgentDutyNotice(user, organizationId, runId, NOTICE, LABEL, namedPersonId);

            // Assert: the reply under the message of the day has its two lines and the nonce of the run.
            ArgumentCaptor<String> content = ArgumentCaptor.forClass(String.class);
            ArgumentCaptor<String> nonce = ArgumentCaptor.forClass(String.class);
            verify(chatThreadService).replyInThread(eq(user), eq(organizationId), eq(dayMessageId), content.capture(),
                    nonce.capture());
            assertThat(content.getValue())
                    .isEqualTo(LABEL + ": <@" + namedPersonId + ">\nDuty run: " + NOTICE);
            assertThat(nonce.getValue()).isEqualTo(runId + ":duty-run");
        }

        /** A duty run has no ticket, so the agent's card gets no line and no ticket is read or changed. */
        @Test
        @DisplayName("The notice writes no card line")
        void postedNotice_writesNoCardLine() {
            // Arrange
            // The channel exists, and the named person can read it and may open Kazan.
            givenUpdatesChannel();
            givenTheNamedPersonCanReadTheChannelWithKazan();
            // The chat stores the message of the day and the reply.
            givenDayMessageAndReplyStored();

            // Act: the agent posts the notice.
            service.postAgentDutyNotice(user, organizationId, runId, NOTICE, LABEL, namedPersonId);

            // Assert
            // The repository only takes the agent's lock and looks for the card of today, so no card is written.
            verify(dailyUpdateRepository).lockAgentCard("daily-update-agent-card:" + user.getId());
            verify(dailyUpdateRepository)
                    .findFirstByAuthor_IdAndOrganizationIdAndCreatedAtGreaterThanEqualOrderByCreatedAtAsc(user.getId(),
                            organizationId, Instant.parse("2026-12-07T21:00:00Z"));
            verifyNoMoreInteractions(dailyUpdateRepository);
            // No ticket is read or changed.
            verifyNoInteractions(ticketQueryService, ticketService);
        }

        /** Without an Updates channel the notice is refused before anything is posted. */
        @Test
        @DisplayName("Without an Updates channel the notice is refused and nothing is posted")
        void noUpdatesChannel_isRefusedAndPostsNothing() {
            // Arrange: the organization has no Updates channel.
            when(chatChannelQueryService.findDailyUpdateChannelId(organizationId)).thenReturn(Optional.empty());

            // Act and Assert: the notice is refused.
            assertThatThrownBy(() -> service.postAgentDutyNotice(user, organizationId, runId, NOTICE, LABEL,
                    namedPersonId)).isInstanceOf(ConflictException.class);
            // Neither a message of the day nor a reply is posted.
            verifyNoInteractions(chatMessageService, chatThreadService);
        }

        /** A named person who cannot read the channel would not be told, so nothing is posted. */
        @Test
        @DisplayName("When the named person cannot read the channel the notice is refused and nothing is posted")
        void namedPersonCannotRead_isRefusedAndPostsNothing() {
            // Arrange: the channel exists, and the named person cannot read it.
            givenUpdatesChannel();
            when(chatChannelQueryService.canRead(organizationId, namedPersonId, updatesChannelId)).thenReturn(false);

            // Act and Assert: the notice is refused.
            assertThatThrownBy(() -> service.postAgentDutyNotice(user, organizationId, runId, NOTICE, LABEL,
                    namedPersonId)).isInstanceOf(ConflictException.class);
            // Neither a message of the day nor a reply is posted.
            verifyNoInteractions(chatMessageService, chatThreadService);
        }

        /** The text may carry tokens, which must reach nobody beyond the named person. */
        @Test
        @DisplayName("Tokens in the text mention nobody, so only the named person is mentioned")
        void tokensInTheText_mentionOnlyTheNamedPerson() {
            // Arrange
            // The channel exists, and the named person can read it and may open Kazan.
            givenUpdatesChannel();
            givenTheNamedPersonCanReadTheChannelWithKazan();
            // The chat stores the message of the day and the reply.
            givenDayMessageAndReplyStored();
            // A text that mentions another member, everyone and here, and refers to a ticket.
            String textWithTokens = "<@" + UUID.randomUUID() + "> <@everyone> <<@here>> <#" + UUID.randomUUID() + ">";

            // Act: the agent posts the notice.
            service.postAgentDutyNotice(user, organizationId, runId, textWithTokens, LABEL, namedPersonId);

            // Assert: the chat's parser reads the named person's mention and nothing else.
            ArgumentCaptor<String> content = ArgumentCaptor.forClass(String.class);
            verify(chatThreadService).replyInThread(eq(user), eq(organizationId), eq(dayMessageId), content.capture(),
                    any());
            assertThat(new MentionParser(new LoggingService()).parse(content.getValue()))
                    .isEqualTo(new ParsedMentions(List.of(namedPersonId), false, false, List.of()));
        }
    }

    @Nested
    @DisplayName("Posting an agent's morning reminder of its tickets that wait for people")
    class PostAgentReminder {

        private static final String HEADER = "Still waiting for people this morning:";

        private final UUID updatesChannelId = UUID.randomUUID();
        private final UUID dayMessageId = UUID.randomUUID();
        private final UUID deciderId = UUID.randomUUID();
        private final UUID ownerId = UUID.randomUUID();

        /** The chat's own parser, which reads the tokens of a stored message. */
        private final MentionParser chatParser = new MentionParser(new LoggingService());

        /** The chat stores the plain message of the day and every reply under it. */
        private void givenDayMessageAndReplyStored() {
            ChatMessageResponse storedDayMessage = mock(ChatMessageResponse.class);
            when(storedDayMessage.id()).thenReturn(dayMessageId);
            when(chatMessageService.postMessage(eq(user), eq(organizationId), any(ChatMessageCreateRequest.class),
                    eq(List.of()))).thenReturn(storedDayMessage);
            ChatMessageResponse storedReply = mock(ChatMessageResponse.class);
            when(storedReply.id()).thenReturn(UUID.randomUUID());
            when(chatThreadService.replyInThread(eq(user), eq(organizationId), eq(dayMessageId), any(), any()))
                    .thenReturn(storedReply);
        }

        /** The given people, in this order, can read the Updates channel, have an active account and may open Kazan. */
        private void givenReadersWithKazan(List<UUID> readers) {
            List<OrganizationMemberSummaryProjection> activeMembers = new ArrayList<>();
            // Each reader can read the channel and has an active account.
            for (UUID readerId : readers) {
                when(chatChannelQueryService.canRead(organizationId, readerId, updatesChannelId)).thenReturn(true);
                activeMembers.add(DailyUpdateMocks.anActiveMember(readerId));
            }
            when(organizationMemberQueryService.listActiveMemberSummaries(eq(organizationId), any(Instant.class)))
                    .thenReturn(activeMembers);
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, readers))
                    .thenReturn(Set.copyOf(readers));
        }

        /** A ticket whose plan waits for the given people, with the given label and text. */
        private AgentWaitingItem aWaitingTicket(String key, String label, String text, UUID... recipients) {
            return new AgentWaitingItem(UUID.randomUUID(), key, AgentWorkPhase.PLAN_WAITING, text, label,
                    Set.of(recipients));
        }

        /**
         * Two waiting tickets give one reply: the header, then one block per ticket written as a notice is, with
         * its label and mention first and the key and text below, under the agent's reminder nonce of the day.
         * Each ticket's phase is recorded on the card first.
         */
        @Test
        @DisplayName("Two waiting tickets give one reply with a block each, under the reminder nonce of the day")
        void twoWaitingTickets_giveOneReplyWithABlockEach() {
            // Arrange
            // The channel exists, the decider and the owner can read it, and the chat stores the message of the day
            // and reply.
            when(chatChannelQueryService.findDailyUpdateChannelId(organizationId))
                    .thenReturn(Optional.of(updatesChannelId));
            givenReadersWithKazan(List.of(deciderId, ownerId));
            givenDayMessageAndReplyStored();
            // One plan waits for the decider, one build for the owner.
            AgentWaitingItem waitingPlan = aWaitingTicket("KZN-7", "Decider", "Decide the plan", deciderId);
            AgentWaitingItem waitingBuild = aWaitingTicket("KZN-8", "Owner", "Approve the build", ownerId);

            // Act: the agent posts its reminder.
            service.postAgentReminder(user, organizationId, List.of(waitingPlan, waitingBuild));

            // Assert
            // Each ticket's phase was recorded on the card, under the agent's card lock.
            verify(ticketQueryService).getAccessibleTickets(user.getId(), organizationId,
                    List.of(waitingPlan.ticketId()));
            verify(ticketQueryService).getAccessibleTickets(user.getId(), organizationId,
                    List.of(waitingBuild.ticketId()));
            verify(dailyUpdateRepository, times(3)).lockAgentCard("daily-update-agent-card:" + user.getId());
            // One reply with the header and a block per ticket, under the nonce of the agent and the day.
            ArgumentCaptor<String> content = ArgumentCaptor.forClass(String.class);
            ArgumentCaptor<String> nonce = ArgumentCaptor.forClass(String.class);
            verify(chatThreadService).replyInThread(eq(user), eq(organizationId), eq(dayMessageId), content.capture(),
                    nonce.capture());
            assertThat(content.getValue()).isEqualTo(HEADER
                    + "\n\nDecider: <@" + deciderId + ">\nKZN-7: Decide the plan"
                    + "\n\nOwner: <@" + ownerId + ">\nKZN-8: Approve the build");
            assertThat(nonce.getValue()).isEqualTo(user.getId() + ":2026-12-08:reminder");
        }

        /** A ticket none of whose people can read the Updates channel gets no block, and the others stay. */
        @Test
        @DisplayName("A ticket whose people cannot read the Updates channel gets no block")
        void ticketWhosePeopleCannotRead_getsNoBlock() {
            // Arrange
            // The channel exists, only the decider can read it, and the chat stores the message of the day and reply.
            UUID outsiderId = UUID.randomUUID();
            when(chatChannelQueryService.findDailyUpdateChannelId(organizationId))
                    .thenReturn(Optional.of(updatesChannelId));
            givenReadersWithKazan(List.of(deciderId));
            when(chatChannelQueryService.canRead(organizationId, outsiderId, updatesChannelId)).thenReturn(false);
            givenDayMessageAndReplyStored();

            // Act: the agent reminds the decider and the outsider of a ticket each.
            service.postAgentReminder(user, organizationId, List.of(
                    aWaitingTicket("KZN-7", "Decider", "Decide the plan", deciderId),
                    aWaitingTicket("KZN-8", "Owner", "Approve the build", outsiderId)));

            // Assert: only the decider's block is written, with no last line.
            ArgumentCaptor<String> content = ArgumentCaptor.forClass(String.class);
            verify(chatThreadService).replyInThread(eq(user), eq(organizationId), eq(dayMessageId), content.capture(),
                    any());
            assertThat(content.getValue()).isEqualTo(HEADER
                    + "\n\nDecider: <@" + deciderId + ">\nKZN-7: Decide the plan");
        }

        /**
         * Blocks that do not all fit in one chat message: the first is written whole, a later one with its text
         * cut, and the last line counts the blocks left out, all within the chat's 2000 characters.
         */
        @Test
        @DisplayName("Blocks beyond one chat message are counted in the last line")
        void blocksBeyondOneMessage_areCountedInTheLastLine() {
            // Arrange
            // The channel exists, the decider can read it, and the chat stores the message of the day and reply.
            when(chatChannelQueryService.findDailyUpdateChannelId(organizationId))
                    .thenReturn(Optional.of(updatesChannelId));
            givenReadersWithKazan(List.of(deciderId));
            givenDayMessageAndReplyStored();
            // Three plans wait for the decider, each with a long text.
            String longText = "x".repeat(1200);

            // Act: the agent reminds the decider of all three.
            service.postAgentReminder(user, organizationId, List.of(
                    aWaitingTicket("KZN-1", "Decider", longText, deciderId),
                    aWaitingTicket("KZN-2", "Decider", longText, deciderId),
                    aWaitingTicket("KZN-3", "Decider", longText, deciderId)));

            // Assert: two blocks, the second cut, then the last line, within the chat's limit.
            ArgumentCaptor<String> content = ArgumentCaptor.forClass(String.class);
            verify(chatThreadService).replyInThread(eq(user), eq(organizationId), eq(dayMessageId), content.capture(),
                    any());
            String reply = content.getValue();
            assertThat(reply).hasSizeLessThanOrEqualTo(2000);
            assertThat(reply).contains("\nKZN-1: " + longText + "\n\n");
            assertThat(reply).contains("\nKZN-2: x");
            assertThat(reply).contains("x…\n\nAnd 1 more.");
            assertThat(reply).doesNotContain("KZN-3");
            assertThat(reply).endsWith("\n\nAnd 1 more.");
        }

        /**
         * The chat refuses a message that mentions more than 20 people, so after 20 mentioned people the later
         * blocks are counted in the last line instead.
         */
        @Test
        @DisplayName("Blocks that would mention more than 20 people are counted in the last line")
        void moreThanTwentyPeople_areCountedInTheLastLine() {
            // Arrange
            // 21 tickets, each waiting for a person of its own who can read the channel.
            List<UUID> people = new ArrayList<>();
            List<AgentWaitingItem> waitingTickets = new ArrayList<>();
            // One person and one waiting ticket per number.
            for (int number = 1; number <= 21; number++) {
                UUID personId = UUID.randomUUID();
                people.add(personId);
                waitingTickets.add(aWaitingTicket("KZN-" + number, "Decider", "Decide.", personId));
            }
            when(chatChannelQueryService.findDailyUpdateChannelId(organizationId))
                    .thenReturn(Optional.of(updatesChannelId));
            givenReadersWithKazan(people);
            givenDayMessageAndReplyStored();

            // Act: the agent reminds all 21 people.
            service.postAgentReminder(user, organizationId, waitingTickets);

            // Assert: the reply mentions the first 20 people and counts the 21st ticket in the last line.
            ArgumentCaptor<String> content = ArgumentCaptor.forClass(String.class);
            verify(chatThreadService).replyInThread(eq(user), eq(organizationId), eq(dayMessageId), content.capture(),
                    any());
            String reply = content.getValue();
            assertThat(chatParser.parse(reply).userIds()).containsExactlyElementsOf(people.subList(0, 20));
            assertThat(reply).doesNotContain("KZN-21:");
            assertThat(reply).endsWith("\n\nAnd 1 more.");
        }

        /**
         * The chat refuses a message that mentions a person whose account is not active, and the reminder puts every
         * waiting ticket in one message, so an owner whose account is disabled is left out and the others still get
         * their blocks.
         */
        @Test
        @DisplayName("An owner whose account is not active is not mentioned, and the others still are")
        void ownerWithoutAnActiveAccount_isLeftOutAndTheOthersAreMentioned() {
            // Arrange
            // The channel exists, and the decider and the owner can read it.
            when(chatChannelQueryService.findDailyUpdateChannelId(organizationId))
                    .thenReturn(Optional.of(updatesChannelId));
            when(chatChannelQueryService.canRead(organizationId, deciderId, updatesChannelId)).thenReturn(true);
            when(chatChannelQueryService.canRead(organizationId, ownerId, updatesChannelId)).thenReturn(true);
            // Only the decider's account is active; the owner's is disabled.
            when(organizationMemberQueryService.listActiveMemberSummaries(eq(organizationId), any(Instant.class)))
                    .thenReturn(List.of(DailyUpdateMocks.anActiveMember(deciderId)));
            // The decider may open Kazan, and the chat stores the message of the day and reply.
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN, List.of(deciderId)))
                    .thenReturn(Set.of(deciderId));
            givenDayMessageAndReplyStored();

            // Act: the agent reminds the decider of a plan and the owner of a build.
            service.postAgentReminder(user, organizationId, List.of(
                    aWaitingTicket("KZN-7", "Decider", "Decide the plan", deciderId),
                    aWaitingTicket("KZN-8", "Owner", "Approve the build", ownerId)));

            // Assert: only the decider's block is written, and the owner is not mentioned.
            ArgumentCaptor<String> content = ArgumentCaptor.forClass(String.class);
            verify(chatThreadService).replyInThread(eq(user), eq(organizationId), eq(dayMessageId), content.capture(),
                    any());
            assertThat(content.getValue()).isEqualTo(HEADER
                    + "\n\nDecider: <@" + deciderId + ">\nKZN-7: Decide the plan");
            assertThat(content.getValue()).doesNotContain(ownerId.toString());
        }

        /** When nobody the reminder names can read the Updates channel, it tells nobody, so nothing is posted. */
        @Test
        @DisplayName("When nobody can read the Updates channel nothing is posted")
        void nobodyCanRead_postsNothing() {
            // Arrange: the channel exists, and the decider cannot read it.
            when(chatChannelQueryService.findDailyUpdateChannelId(organizationId))
                    .thenReturn(Optional.of(updatesChannelId));
            when(chatChannelQueryService.canRead(organizationId, deciderId, updatesChannelId)).thenReturn(false);

            // Act: the agent reminds the decider.
            service.postAgentReminder(user, organizationId,
                    List.of(aWaitingTicket("KZN-7", "Decider", "Decide the plan", deciderId)));

            // Assert: no Kazan access is read and nothing is posted.
            verifyNoInteractions(appAccessQueryService, chatMessageService, chatThreadService);
        }

        /**
         * When the agent has a card of today, the reminder replies under the card's entry and posts no plain message of
         * the day.
         */
        @Test
        @DisplayName("With a card of today the reminder replies under the card's entry and posts no plain message of the day")
        void cardOfToday_reminderGoesUnderTheCardsEntry() {
            // Arrange
            // The channel exists, and the decider can read it.
            when(chatChannelQueryService.findDailyUpdateChannelId(organizationId))
                    .thenReturn(Optional.of(updatesChannelId));
            givenReadersWithKazan(List.of(deciderId));
            // The agent has a card of today with its entry in the channel, and the chat stores the reply under it.
            DailyUpdate card = storedUpdate(user, "The tickets I work on today; each line says where my work stands.",
                    null);
            // The repository finds it as the agent's first update since 00:00 in Istanbul of the fixed business day.
            when(dailyUpdateRepository
                    .findFirstByAuthor_IdAndOrganizationIdAndCreatedAtGreaterThanEqualOrderByCreatedAtAsc(user.getId(),
                            organizationId, Instant.parse("2026-12-07T21:00:00Z"))).thenReturn(Optional.of(card));
            UUID cardEntryId = UUID.randomUUID();
            when(chatMessageQueryService.findDailyUpdateEntryId(card.getId())).thenReturn(Optional.of(cardEntryId));
            ChatMessageResponse storedReply = mock(ChatMessageResponse.class);
            when(storedReply.id()).thenReturn(UUID.randomUUID());
            when(chatThreadService.replyInThread(eq(user), eq(organizationId), eq(cardEntryId), any(), any()))
                    .thenReturn(storedReply);

            // Act: the agent reminds the decider.
            service.postAgentReminder(user, organizationId,
                    List.of(aWaitingTicket("KZN-7", "Decider", "Decide the plan", deciderId)));

            // Assert: the reply goes under the card's entry, and no plain message of the day is posted.
            verify(chatThreadService).replyInThread(eq(user), eq(organizationId), eq(cardEntryId), any(),
                    eq(user.getId() + ":2026-12-08:reminder"));
            verify(chatMessageService, never()).postMessage(any(), any(), any(), anyList());
        }
    }

    @Nested
    @DisplayName("Keeping a person's mention of an agent in its thread as input for the agent's next plan")
    class TakeInputForAgent {

        private static final String KEY = "KZN-7";
        private static final String REQUEST = "use the existing BillingHelper";

        private final UUID updatesChannelId = UUID.randomUUID();
        private final UUID firstMessageId = UUID.randomUUID();
        private final UUID messageId = UUID.randomUUID();
        private final UUID answerId = UUID.randomUUID();

        private User agent;
        private Ticket ticket;
        private ChatThread thread;

        @BeforeEach
        void setUpTheThread() {
            agent = User.builder().email("agent@example.com").kind(UserKind.AGENT).status(UserStatus.ACTIVE).build();
            agent.setId(UUID.randomUUID());
            ticket = DailyUpdateMocks.ticket(board, KEY, "Agent work", 0);
            thread = ChatThread.builder().channelId(updatesChannelId).rootMessageId(firstMessageId).build();
            lenient().when(chatChannelQueryService.findDailyUpdateChannelId(organizationId))
                    .thenReturn(Optional.of(updatesChannelId));
            lenient().when(chatChannelQueryService.getMessageEntityById(firstMessageId))
                    .thenReturn(aMessage(firstMessageId, agent, "Updates of 2026-12-08", null));
            lenient().when(userQueryService.findAgent(organizationId, agent.getId())).thenReturn(Optional.of(agent));
            ChatMessageResponse storedAnswer = mock(ChatMessageResponse.class);
            lenient().when(storedAnswer.id()).thenReturn(answerId);
            lenient().when(chatThreadService.replyInThread(eq(agent), eq(organizationId), eq(firstMessageId), any(), any()))
                    .thenReturn(storedAnswer);
        }

        /** A message of the Updates channel by the given author, in the agent's thread when a thread is given. */
        private ChatMessage aMessage(UUID id, User author, String content, ChatThread inThread) {
            ChatMessage message = ChatMessage.builder().organizationId(organizationId).channelId(updatesChannelId)
                    .author(author).content(content).thread(inThread).build();
            message.setId(id);
            return message;
        }

        /** The person's reply in the agent's thread, as the chat stored it. */
        private ChatMessage givenTheReply(User author, String content) {
            ChatMessage reply = aMessage(messageId, author, content, thread);
            when(chatChannelQueryService.getMessageEntityById(messageId)).thenReturn(reply);
            return reply;
        }

        /** The typed keys that the given user can open, as the ticket query finds them. */
        private void givenOpenableBy(User reader, List<String> keys, Ticket... tickets) {
            when(ticketQueryService.getAccessibleTicketsByKeys(reader.getId(), organizationId, keys))
                    .thenReturn(List.of(tickets));
        }

        private String mention(User mentioned) {
            return "<@" + mentioned.getId() + ">";
        }

        /** The answer the agent posted under its thread, with the reply's nonce. */
        private String postedAnswer() {
            ArgumentCaptor<String> content = ArgumentCaptor.forClass(String.class);
            verify(chatThreadService).replyInThread(eq(agent), eq(organizationId), eq(firstMessageId), content.capture(),
                    eq(messageId + ":input-answer"));
            return content.getValue();
        }

        /** One ticket of the agent that the person can open keeps the reply and the answer names only its key. */
        @Test
        @DisplayName("One ticket both can open keeps the reply, and the answer mentions the person and names only the key")
        void oneTicketBothCanOpen_keepsTheReply() {
            // Arrange: the reply mentions the agent and names its ticket, which both can open.
            givenTheReply(user, mention(agent) + " " + KEY + " " + REQUEST);
            givenOpenableBy(user, List.of(KEY), ticket);
            givenOpenableBy(agent, List.of(KEY), ticket);
            when(agentTicketReader.isAgentAssigned(organizationId, ticket.getId(), agent.getId())).thenReturn(true);

            // Act: the reply reaches the service as plain text.
            service.takeInputForAgent(organizationId, messageId, "@Agent " + KEY + " " + REQUEST);

            // Assert: the plain text is kept for the ticket, and the answer never repeats it.
            verify(agentChatInputWriter).keep(user, organizationId, ticket.getId(), messageId,
                    "@Agent " + KEY + " " + REQUEST);
            assertThat(postedAnswer()).isEqualTo(mention(user) + " Kept for " + KEY
                    + ". My next plan of this ticket reads it; an approved plan and its build stay as they are.")
                    .doesNotContain(REQUEST);
        }

        /** A ticket the person cannot open keeps nothing and gets the answer for no ticket, so nothing leaks. */
        @Test
        @DisplayName("A ticket of the agent the person cannot open keeps nothing and answers as for no ticket")
        void ticketThePersonCannotOpen_answersAsForNoTicket() {
            // Arrange: only the agent can open the named ticket.
            givenTheReply(user, mention(agent) + " " + KEY + " " + REQUEST);
            givenOpenableBy(user, List.of(KEY));
            givenOpenableBy(agent, List.of(KEY), ticket);

            // Act: the reply reaches the service.
            service.takeInputForAgent(organizationId, messageId, REQUEST);

            // Assert: nothing is kept, and the answer is the one for no ticket, so it names no ticket.
            verifyNoInteractions(agentChatInputWriter);
            assertThat(postedAnswer()).isEqualTo(mention(user)
                    + " I kept nothing: name one of my tickets by its key, one that you can open.");
        }

        /** A ticket both can open but the agent is not assigned to is no input for the agent. */
        @Test
        @DisplayName("A ticket not assigned to the agent keeps nothing and answers as for no ticket")
        void ticketNotAssignedToTheAgent_keepsNothing() {
            // Arrange: both can open the ticket, but the agent does not work on it.
            givenTheReply(user, mention(agent) + " " + KEY + " " + REQUEST);
            givenOpenableBy(user, List.of(KEY), ticket);
            givenOpenableBy(agent, List.of(KEY), ticket);
            when(agentTicketReader.isAgentAssigned(organizationId, ticket.getId(), agent.getId())).thenReturn(false);

            // Act: the reply reaches the service.
            service.takeInputForAgent(organizationId, messageId, REQUEST);

            // Assert: nothing is kept, and the agent asks for one of its own tickets.
            verifyNoInteractions(agentChatInputWriter);
            assertThat(postedAnswer()).contains("I kept nothing: name one of my tickets");
        }

        /** Two tickets of the agent keep nothing, and the agent asks for one key without listing them. */
        @Test
        @DisplayName("Two tickets keep nothing, and the answer asks for one key")
        void twoTickets_keepNothing() {
            // Arrange: the reply names two tickets of the agent that both can open.
            Ticket other = DailyUpdateMocks.ticket(board, "KZN-8", "Other work", 0);
            givenTheReply(user, mention(agent) + " " + KEY + " and KZN-8 " + REQUEST);
            givenOpenableBy(user, List.of(KEY, "KZN-8"), ticket, other);
            givenOpenableBy(agent, List.of(KEY, "KZN-8"), ticket, other);
            when(agentTicketReader.isAgentAssigned(eq(organizationId), any(), eq(agent.getId()))).thenReturn(true);

            // Act: the reply reaches the service.
            service.takeInputForAgent(organizationId, messageId, REQUEST);

            // Assert: nothing is kept, and the agent asks for one key without listing the tickets.
            verifyNoInteractions(agentChatInputWriter);
            assertThat(postedAnswer()).isEqualTo(mention(user)
                    + " I kept nothing: this names more than one of my tickets. Reply again with one key.");
        }

        /** A chip names the ticket in either token form, so the reply is kept as for a typed key. */
        @ParameterizedTest
        @ValueSource(strings = {"<#%s>", "<#ticket:%s>"})
        @DisplayName("A ticket chip in either form keeps the reply for the ticket both can open")
        void ticketChipInEitherForm_keepsTheReply(String tokenForm) {
            // Arrange: the reply names the agent's ticket by chip, and both can open it.
            givenTheReply(user, mention(agent) + " " + String.format(tokenForm, ticket.getId()) + " " + REQUEST);
            when(ticketQueryService.getAccessibleTickets(user.getId(), organizationId, List.of(ticket.getId())))
                    .thenReturn(List.of(ticket));
            when(ticketQueryService.getAccessibleTickets(agent.getId(), organizationId, List.of(ticket.getId())))
                    .thenReturn(List.of(ticket));
            // The agent works on the ticket.
            when(agentTicketReader.isAgentAssigned(organizationId, ticket.getId(), agent.getId())).thenReturn(true);

            // Act: the reply reaches the service.
            service.takeInputForAgent(organizationId, messageId, REQUEST);

            // Assert: the reply is kept for the ticket, and the answer names its key.
            verify(agentChatInputWriter).keep(user, organizationId, ticket.getId(), messageId, REQUEST);
            assertThat(postedAnswer()).startsWith(mention(user) + " Kept for " + KEY + ".");
        }

        /** A chip gives no more access than a key: a ticket the person cannot open stays unnamed. */
        @ParameterizedTest
        @ValueSource(strings = {"<#%s>", "<#ticket:%s>"})
        @DisplayName("A chip to a ticket the person cannot open keeps nothing and answers as for no ticket")
        void chipToATicketThePersonCannotOpen_keepsNothing(String tokenForm) {
            // Arrange: only the agent can open the ticket the chip names.
            givenTheReply(user, mention(agent) + " " + String.format(tokenForm, ticket.getId()) + " " + REQUEST);
            when(ticketQueryService.getAccessibleTickets(user.getId(), organizationId, List.of(ticket.getId())))
                    .thenReturn(List.of());
            when(ticketQueryService.getAccessibleTickets(agent.getId(), organizationId, List.of(ticket.getId())))
                    .thenReturn(List.of(ticket));
            // The agent works on the ticket, so only the refused access keeps the reply out. Lenient, because the
            // assignment of a ticket that was already refused is not looked up.
            lenient().when(agentTicketReader.isAgentAssigned(organizationId, ticket.getId(), agent.getId()))
                    .thenReturn(true);

            // Act: the reply reaches the service.
            service.takeInputForAgent(organizationId, messageId, REQUEST);

            // Assert: nothing is kept, and the answer is the one for no ticket, so it names no ticket.
            verifyNoInteractions(agentChatInputWriter);
            assertThat(postedAnswer()).isEqualTo(mention(user)
                    + " I kept nothing: name one of my tickets by its key, one that you can open.");
        }

        /** Input is only for a ticket the agent can open, also when a chip names it. */
        @Test
        @DisplayName("A chip to a ticket the agent cannot open keeps nothing and answers as for no ticket")
        void chipToATicketTheAgentCannotOpen_keepsNothing() {
            // Arrange: only the person can open the ticket the chip names.
            givenTheReply(user, mention(agent) + " <#ticket:" + ticket.getId() + "> " + REQUEST);
            when(ticketQueryService.getAccessibleTickets(user.getId(), organizationId, List.of(ticket.getId())))
                    .thenReturn(List.of(ticket));
            when(ticketQueryService.getAccessibleTickets(agent.getId(), organizationId, List.of(ticket.getId())))
                    .thenReturn(List.of());
            // The agent works on the ticket, so only the refused access keeps the reply out. Lenient, because the
            // assignment of a ticket that was already refused is not looked up.
            lenient().when(agentTicketReader.isAgentAssigned(organizationId, ticket.getId(), agent.getId()))
                    .thenReturn(true);

            // Act: the reply reaches the service.
            service.takeInputForAgent(organizationId, messageId, REQUEST);

            // Assert: nothing is kept, and the answer is the one for no ticket, so it names no ticket.
            verifyNoInteractions(agentChatInputWriter);
            assertThat(postedAnswer()).isEqualTo(mention(user)
                    + " I kept nothing: name one of my tickets by its key, one that you can open.");
        }

        /** A ticket both can open but the agent does not work on is no input, also when a chip names it. */
        @Test
        @DisplayName("A chip to a ticket not assigned to the agent keeps nothing and answers as for no ticket")
        void chipToATicketNotAssignedToTheAgent_keepsNothing() {
            // Arrange: both can open the ticket the chip names.
            givenTheReply(user, mention(agent) + " <#ticket:" + ticket.getId() + "> " + REQUEST);
            when(ticketQueryService.getAccessibleTickets(user.getId(), organizationId, List.of(ticket.getId())))
                    .thenReturn(List.of(ticket));
            when(ticketQueryService.getAccessibleTickets(agent.getId(), organizationId, List.of(ticket.getId())))
                    .thenReturn(List.of(ticket));
            // The agent does not work on it.
            when(agentTicketReader.isAgentAssigned(organizationId, ticket.getId(), agent.getId())).thenReturn(false);

            // Act: the reply reaches the service.
            service.takeInputForAgent(organizationId, messageId, REQUEST);

            // Assert: nothing is kept, and the answer is the one for no ticket, so it names no ticket.
            verifyNoInteractions(agentChatInputWriter);
            assertThat(postedAnswer()).isEqualTo(mention(user)
                    + " I kept nothing: name one of my tickets by its key, one that you can open.");
        }

        /** A ticket the person cannot open counts as not named, so it neither blocks the reply nor shows up. */
        @Test
        @DisplayName("Next to a chip the person cannot open, the reply is kept for the ticket they can open")
        void permittedAndForbiddenChip_keepsTheReplyForThePermittedTicket() {
            // Arrange: the reply names two tickets of the agent by chip.
            Ticket forbidden = DailyUpdateMocks.ticket(board, "KZN-8", "Hidden work", 0);
            givenTheReply(user, mention(agent) + " <#ticket:" + ticket.getId() + "> <#ticket:" + forbidden.getId()
                    + "> " + REQUEST);
            // The person can open only the first ticket, the agent can open both.
            when(ticketQueryService.getAccessibleTickets(user.getId(), organizationId, List.of(ticket.getId(), forbidden.getId())))
                    .thenReturn(List.of(ticket));
            when(ticketQueryService.getAccessibleTickets(agent.getId(), organizationId, List.of(ticket.getId(), forbidden.getId())))
                    .thenReturn(List.of(ticket, forbidden));
            // The agent works on both. Lenient, because the assignment of the forbidden ticket is not looked up.
            lenient().when(agentTicketReader.isAgentAssigned(eq(organizationId), any(), eq(agent.getId())))
                    .thenReturn(true);

            // Act: the reply reaches the service.
            service.takeInputForAgent(organizationId, messageId, REQUEST);

            // Assert: the reply is kept for the permitted ticket, and the answer names only that one.
            verify(agentChatInputWriter).keep(user, organizationId, ticket.getId(), messageId, REQUEST);
            assertThat(postedAnswer()).startsWith(mention(user) + " Kept for " + KEY + ".")
                    .doesNotContain("KZN-8", "Hidden work", forbidden.getId().toString());
        }

        /** A reply that names no ticket reads the ticket from the agent's notice it quotes. */
        @Test
        @DisplayName("A reply naming no ticket takes the ticket of the agent's quoted notice")
        void noTicketInTheReply_takesTheQuotedNoticesTicket() {
            // Arrange: the reply quotes the agent's notice about the ticket.
            UUID noticeId = UUID.randomUUID();
            givenTheReply(user, mention(agent) + " " + REQUEST).setReplyToMessageId(noticeId);
            when(chatChannelQueryService.getMessageEntityById(noticeId))
                    .thenReturn(aMessage(noticeId, agent, "Reviewer: <@x>\n" + KEY + ": Plan v2 waits", thread));
            givenOpenableBy(user, List.of(KEY), ticket);
            givenOpenableBy(agent, List.of(KEY), ticket);
            when(agentTicketReader.isAgentAssigned(organizationId, ticket.getId(), agent.getId())).thenReturn(true);

            // Act: the reply reaches the service.
            service.takeInputForAgent(organizationId, messageId, REQUEST);

            // Assert: the reply is kept for the ticket of the quoted notice.
            verify(agentChatInputWriter).keep(user, organizationId, ticket.getId(), messageId, REQUEST);
        }

        /** A chip in the reply names the ticket itself, so the quoted notice does not choose another one. */
        @ParameterizedTest
        @ValueSource(strings = {"<#%s>", "<#ticket:%s>"})
        @DisplayName("A reply naming a ticket by chip does not take the ticket of the agent's quoted notice")
        void chipInTheReply_winsOverTheQuotedNotice(String tokenForm) {
            // Arrange: the reply names a ticket by chip and quotes the agent's notice about another ticket.
            UUID noticeId = UUID.randomUUID();
            givenTheReply(user, mention(agent) + " " + String.format(tokenForm, ticket.getId()) + " " + REQUEST)
                    .setReplyToMessageId(noticeId);
            // Lenient, because the notice of a reply that names its own ticket is not read.
            lenient().when(chatChannelQueryService.getMessageEntityById(noticeId))
                    .thenReturn(aMessage(noticeId, agent, "KZN-8: Plan v2 waits", thread));
            when(ticketQueryService.getAccessibleTickets(user.getId(), organizationId, List.of(ticket.getId())))
                    .thenReturn(List.of(ticket));
            when(ticketQueryService.getAccessibleTickets(agent.getId(), organizationId, List.of(ticket.getId())))
                    .thenReturn(List.of(ticket));
            // The agent works on the ticket.
            when(agentTicketReader.isAgentAssigned(organizationId, ticket.getId(), agent.getId())).thenReturn(true);

            // Act: the reply reaches the service.
            service.takeInputForAgent(organizationId, messageId, REQUEST);

            // Assert: the reply is kept for the ticket of its chip.
            verify(agentChatInputWriter).keep(user, organizationId, ticket.getId(), messageId, REQUEST);
        }

        /** The agent's own answer mentions the person, but an agent never gives input, so nothing loops. */
        @Test
        @DisplayName("A reply by an agent is skipped")
        void replyByAnAgent_isSkipped() {
            // Arrange: the agent wrote the reply.
            givenTheReply(agent, mention(user) + " Kept for " + KEY + ".");

            // Act: the agent's answer reaches the service.
            service.takeInputForAgent(organizationId, messageId, REQUEST);

            // Assert: nothing is kept, no ticket is looked up and nothing is answered.
            verifyNoInteractions(agentChatInputWriter, chatThreadService, ticketQueryService);
        }

        /** A person's reply that does not mention the thread's agent talks to the others in the thread. */
        @Test
        @DisplayName("A reply that does not mention the agent is skipped")
        void replyWithoutTheAgentsMention_isSkipped() {
            // Arrange: the reply mentions another person only.
            givenTheReply(user, "<@" + UUID.randomUUID() + "> " + KEY + " " + REQUEST);

            // Act: the reply reaches the service.
            service.takeInputForAgent(organizationId, messageId, REQUEST);

            // Assert: nothing is kept, no ticket is looked up and nothing is answered.
            verifyNoInteractions(agentChatInputWriter, chatThreadService, ticketQueryService);
        }

        /** A thread under a person's message is no agent's thread, even when the reply mentions an agent. */
        @Test
        @DisplayName("A reply in a thread under a person's message is skipped")
        void threadUnderAPersonsMessage_isSkipped() {
            // Arrange: a person wrote the thread's first message.
            when(chatChannelQueryService.getMessageEntityById(firstMessageId))
                    .thenReturn(aMessage(firstMessageId, user, "Morning all", null));
            givenTheReply(user, mention(agent) + " " + KEY + " " + REQUEST);

            // Act: the reply reaches the service.
            service.takeInputForAgent(organizationId, messageId, REQUEST);

            // Assert: nothing is kept, no ticket is looked up and nothing is answered.
            verifyNoInteractions(agentChatInputWriter, chatThreadService, ticketQueryService);
        }
    }

    @Nested
    @DisplayName("Forgetting an agent's input when its chat message changes")
    class ForgetInputForAgent {

        /** An edited or deleted reply reaches the writer, which removes the input the reply gave. */
        @Test
        @DisplayName("The changed message is handed to the writer, which removes its input")
        void changedMessage_isForgotten() {
            // Arrange: a reply in an agent's thread was edited or deleted.
            UUID messageId = UUID.randomUUID();

            // Act: the change reaches the service.
            service.forgetInputForAgent(messageId);

            // Assert: the writer is asked to remove the input the reply gave.
            verify(agentChatInputWriter).forget(messageId);
        }
    }
}
