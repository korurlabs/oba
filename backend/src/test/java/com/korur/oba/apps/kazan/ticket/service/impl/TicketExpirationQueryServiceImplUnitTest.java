package com.korur.oba.apps.kazan.ticket.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.board.enums.BoardMemberRole;
import com.korur.oba.apps.kazan.board.service.BoardAccessService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.ticket.constant.TicketExpirationConstant;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketExpirationRemindersResponse;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketExpirationReminder;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketExpiration;
import com.korur.oba.apps.kazan.ticket.enums.TicketExpirationType;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.helper.TicketExpirationRecipientHelper;
import com.korur.oba.apps.kazan.ticket.helper.TicketExpirationReminderPlanner;
import com.korur.oba.apps.kazan.ticket.mapper.TicketExpirationReminderMapper;
import com.korur.oba.apps.kazan.ticket.properties.KazanWebProperties;
import com.korur.oba.apps.kazan.ticket.repository.TicketExpirationReminderRepository;
import com.korur.oba.apps.kazan.ticket.validator.TicketExpirationValidator;
import com.korur.oba.apps.kazan.ticket.validator.TicketValidator;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Pins the read of an expiration ticket's sent and planned reminders: who may read them, which tickets have them,
 * and which steps and people are still ahead.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reading the reminders of an expiration ticket")
class TicketExpirationQueryServiceImplUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-20T07:00:00Z");

    private final UUID organizationId = UUID.randomUUID();
    private final UUID boardId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final User caller = person("guest@example.com");

    @Mock
    private TicketExpirationReminderRepository ticketExpirationReminderRepository;

    @Mock
    private UserQueryService userQueryService;

    @Mock
    private TicketExpirationRecipientHelper ticketExpirationRecipientHelper;

    @Mock
    private BoardAccessService boardAccessService;

    @Mock
    private TicketValidator ticketValidator;

    @Mock
    private TicketExpirationValidator ticketExpirationValidator;

    @Mock
    private LoggingService loggingService;

    private TicketExpirationQueryServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new TicketExpirationQueryServiceImpl(ticketExpirationReminderRepository,
                new TicketExpirationReminderMapper(new KazanWebProperties(TicketExpirationConstant.WEB_URL_DEFAULT),
                        userQueryService, ticketExpirationRecipientHelper, new TicketExpirationReminderPlanner(),
                        Clock.fixed(NOW, ZoneOffset.UTC)),
                boardAccessService, ticketValidator, ticketExpirationValidator, loggingService);
    }

    private static User person(String email) {
        return User.builder().id(UUID.randomUUID()).kind(UserKind.HUMAN).status(UserStatus.ACTIVE).email(email)
                .build();
    }

    private Ticket storedTicket(TicketType type, TicketStatus status) {
        Board board = Board.builder().id(boardId).organizationId(organizationId).build();
        TicketExpiration expiration = null;
        if (type == TicketType.EXPIRATION) {
            expiration = TicketExpiration.builder()
                    .type(TicketExpirationType.CERTIFICATE)
                    .expiresAt(NOW.plus(Duration.ofDays(20)))
                    .firstReminderDays(90)
                    .build();
        }
        Ticket ticket = Ticket.builder().type(type).status(status).board(board).expiration(expiration).build();
        ticket.setId(ticketId);
        when(ticketValidator.ensureTicketExists(boardId, ticketId)).thenReturn(ticket);
        return ticket;
    }

    @Nested
    @DisplayName("Reading who was reminded of an expiry and who is reminded next")
    class GetReminders {

        @Test
        @DisplayName("A board viewer reads the sent reminders and the steps still ahead with their current recipients")
        void expirationTicket_returnsSentAndPlanned() {
            // Arrange: 20 days ahead is the 30-day step; the assignee got it, the reviewer joined later
            Ticket ticket = storedTicket(TicketType.EXPIRATION, TicketStatus.TODO);
            User assignee = person("assignee@example.com");
            User reviewer = person("reviewer@example.com");
            when(ticketExpirationRecipientHelper.findRecipients(ticket)).thenReturn(List.of(assignee, reviewer));
            TicketExpirationReminder sent = TicketExpirationReminder.builder().organizationId(organizationId)
                    .recipientId(assignee.getId()).expiresAt(ticket.getExpiration().getExpiresAt()).leadDays(30)
                    .createdAt(NOW).build();
            when(ticketExpirationReminderRepository.findByTicketIdOrderByCreatedAtDescIdDesc(ticketId))
                    .thenReturn(List.of(sent));
            when(userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId, List.of(assignee.getId())))
                    .thenReturn(List.of(assignee));

            // Act: a board viewer reads the reminders.
            TicketExpirationRemindersResponse response = service.getReminders(caller, organizationId, boardId,
                    ticketId);

            // Assert: the sent reminder shows, and each step ahead lists only the people it has not reached.
            verify(boardAccessService).verifyBoardAccess(organizationId, boardId, caller.getId(),
                    BoardMemberRole.VIEWER);
            assertThat(response.sent()).hasSize(1);
            assertThat(response.sent().get(0).recipientId()).isEqualTo(assignee.getId());
            assertThat(response.planned()).hasSize(4);
            assertThat(response.planned().get(0).leadDays()).isEqualTo(30);
            assertThat(response.planned().get(0).recipients()).hasSize(1);
            assertThat(response.planned().get(0).recipients().get(0).userId()).isEqualTo(reviewer.getId());
            assertThat(response.planned().get(1).recipients()).hasSize(2);
        }

        @Test
        @DisplayName("A DONE expiration ticket still shows what was sent but has nothing planned")
        void doneTicket_hasNothingPlanned() {
            // Arrange: a DONE expiration ticket with nothing sent.
            Ticket ticket = storedTicket(TicketType.EXPIRATION, TicketStatus.DONE);
            when(ticketExpirationRecipientHelper.findRecipients(ticket))
                    .thenReturn(List.of(person("assignee@example.com")));
            when(ticketExpirationReminderRepository.findByTicketIdOrderByCreatedAtDescIdDesc(ticketId))
                    .thenReturn(List.of());

            // Act: a board viewer reads the reminders.
            TicketExpirationRemindersResponse response = service.getReminders(caller, organizationId, boardId,
                    ticketId);

            // Assert: nothing sent shows and nothing is planned.
            assertThat(response.sent()).isEmpty();
            assertThat(response.planned()).isEmpty();
        }

        @Test
        @DisplayName("Another ticket type is refused with KAZ_VAL_119 and no reminder is read")
        void otherType_throwsNotExpiration() {
            // Arrange: the validator refuses the bug ticket
            Ticket ticket = storedTicket(TicketType.BUG, TicketStatus.TODO);
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_TICKET_NOT_EXPIRATION))
                    .when(ticketExpirationValidator).ensureExpirationTicket(ticket);

            // Act and Assert: reading the reminders is refused and no reminder is read.
            assertThatThrownBy(() -> service.getReminders(caller, organizationId, boardId, ticketId))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_NOT_EXPIRATION.getCode()));
            verifyNoInteractions(ticketExpirationReminderRepository, ticketExpirationRecipientHelper);
        }

        @Test
        @DisplayName("A board the caller does not reach answers not found before the ticket is read")
        void boardOutOfReach_throwsNotFound() {
            // Arrange: the caller does not reach the board.
            when(boardAccessService.verifyBoardAccess(organizationId, boardId, caller.getId(),
                    BoardMemberRole.VIEWER)).thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_BOARD_FOUND));

            // Act and Assert: reading the reminders answers not found and the ticket is never read.
            assertThatThrownBy(() -> service.getReminders(caller, organizationId, boardId, ticketId))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(ticketValidator, ticketExpirationReminderRepository,
                    ticketExpirationRecipientHelper);
        }
    }
}
