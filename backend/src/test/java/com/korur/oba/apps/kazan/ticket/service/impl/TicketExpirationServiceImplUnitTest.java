package com.korur.oba.apps.kazan.ticket.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.ticket.constant.TicketExpirationConstant;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketAssignee;
import com.korur.oba.apps.kazan.ticket.entity.TicketReviewer;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketExpiration;
import com.korur.oba.apps.kazan.ticket.enums.TicketExpirationType;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.helper.TicketExpirationReminderPlanner;
import com.korur.oba.apps.kazan.ticket.mapper.TicketExpirationReminderMapper;
import com.korur.oba.apps.kazan.ticket.properties.KazanWebProperties;
import com.korur.oba.apps.kazan.ticket.repository.TicketExpirationReminderRepository;
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;
import com.korur.oba.connect.notification.dto.EmailRequest;
import com.korur.oba.connect.outbox.dto.OutboxCreateDTO;
import com.korur.oba.connect.outbox.service.OutboxEventService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Pins the reminder run of one expiration ticket: who is emailed, the admin fallback, one email per step and
 * expiry, and the tickets that are never reminded.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Reminding the people of an expiration ticket")
class TicketExpirationServiceImplUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-20T07:00:00Z");

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();

    @Mock
    private TicketRepository ticketRepository;

    @Mock
    private TicketExpirationReminderRepository ticketExpirationReminderRepository;

    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

    @Mock
    private UserQueryService userQueryService;

    @Mock
    private OutboxEventService outboxEventService;

    @Mock
    private AppAccessQueryService appAccessQueryService;

    @Mock
    private LoggingService loggingService;

    private TicketExpirationServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new TicketExpirationServiceImpl(ticketRepository, ticketExpirationReminderRepository,
                new TicketExpirationReminderPlanner(),
                new TicketExpirationReminderMapper(new KazanWebProperties(TicketExpirationConstant.WEB_URL_DEFAULT)),
                organizationMemberQueryService, userQueryService, outboxEventService, appAccessQueryService,
                loggingService);
    }

    private Ticket expirationTicketExpiringIn(Duration remaining) {
        Board board = Board.builder().name("Board").slug("board").prefix("KZN").organizationId(organizationId).build();
        Ticket ticket = Ticket.builder()
                .key("KZN-88")
                .title("Renew the wildcard certificate")
                .type(TicketType.EXPIRATION)
                .status(TicketStatus.TODO)
                .board(board)
                .expiration(TicketExpiration.builder()
                        .type(TicketExpirationType.CERTIFICATE)
                        .expiresAt(NOW.plus(remaining))
                        .firstReminderDays(90)
                        .build())
                .build();
        ticket.setId(ticketId);
        when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
        return ticket;
    }

    private static User person(UserKind kind, String email) {
        return User.builder().id(UUID.randomUUID()).kind(kind).status(UserStatus.ACTIVE).email(email).build();
    }

    private static void assign(Ticket ticket, User user) {
        ticket.getAssignees().add(TicketAssignee.builder().ticket(ticket).user(user).build());
    }

    private static void addReviewer(Ticket ticket, User user) {
        ticket.getReviewers().add(TicketReviewer.builder().ticket(ticket).user(user).build());
    }

    private void grantKazanAccessTo(User... people) {
        Set<UUID> peopleWithAccess = new HashSet<>();
        for (User person : people) {
            peopleWithAccess.add(person.getId());
        }
        when(appAccessQueryService.findUserIdsWithAppAccess(eq(organizationId), eq(App.KAZAN), any()))
                .thenReturn(peopleWithAccess);
    }

    private void recordEveryReminderAsNew() {
        when(ticketExpirationReminderRepository.insertIfAbsent(any(), any(), any(), any(), anyInt())).thenReturn(1);
    }

    @Nested
    @DisplayName("Reminding the people of an expiration ticket of a step due now")
    class RemindTicket {

        @Test
        @DisplayName("Each human assignee and reviewer is emailed once at the due step, agents are skipped")
        void humansOnTicket_eachEmailedOnceAtTheDueStep() {
            // Arrange: 20 days ahead with a 90-day first reminder is the 30-day step
            Ticket ticket = expirationTicketExpiringIn(Duration.ofDays(20));
            User assignee = person(UserKind.HUMAN, "assignee@example.com");
            User reviewer = person(UserKind.HUMAN, "reviewer@example.com");
            assign(ticket, assignee);
            assign(ticket, person(UserKind.AGENT, null));
            addReviewer(ticket, reviewer);
            addReviewer(ticket, assignee);
            grantKazanAccessTo(assignee, reviewer);
            recordEveryReminderAsNew();

            // Act
            int emailsQueued = service.remindTicket(ticketId, NOW);

            // Assert: two people, two records at step 30, two emails to their addresses
            assertThat(emailsQueued).isEqualTo(2);
            Instant expiresAt = ticket.getExpiration().getExpiresAt();
            verify(ticketExpirationReminderRepository).insertIfAbsent(organizationId, ticketId, assignee.getId(),
                    expiresAt, 30);
            verify(ticketExpirationReminderRepository).insertIfAbsent(organizationId, ticketId, reviewer.getId(),
                    expiresAt, 30);
            ArgumentCaptor<OutboxCreateDTO> emails = ArgumentCaptor.forClass(OutboxCreateDTO.class);
            verify(outboxEventService, times(2)).create(emails.capture());
            EmailRequest first = (EmailRequest) emails.getAllValues().get(0).payload();
            EmailRequest second = (EmailRequest) emails.getAllValues().get(1).payload();
            assertThat(first.recipients()).containsExactly("assignee@example.com");
            assertThat(second.recipients()).containsExactly("reviewer@example.com");
            verifyNoInteractions(organizationMemberQueryService);
        }

        @Test
        @DisplayName("A ticket with only an agent on it emails the organization's OWNERs and ADMINs")
        void noHumanOnTicket_emailsOwnersAndAdmins() {
            // Arrange
            Ticket ticket = expirationTicketExpiringIn(Duration.ofDays(5));
            assign(ticket, person(UserKind.AGENT, null));
            User owner = person(UserKind.HUMAN, "owner@example.com");
            when(organizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId,
                    Set.of(OrganizationMemberRole.OWNER, OrganizationMemberRole.ADMIN)))
                    .thenReturn(Set.of(owner.getId()));
            when(userQueryService.getUserEntitiesByIds(List.of(owner.getId()))).thenReturn(List.of(owner));
            recordEveryReminderAsNew();

            // Act
            int emailsQueued = service.remindTicket(ticketId, NOW);

            // Assert: the owner is recorded at the 7-day step and emailed
            assertThat(emailsQueued).isEqualTo(1);
            verify(ticketExpirationReminderRepository).insertIfAbsent(organizationId, ticketId, owner.getId(),
                    ticket.getExpiration().getExpiresAt(), 7);
            verify(outboxEventService).create(any(OutboxCreateDTO.class));
        }

        @Test
        @DisplayName("An assignee or reviewer who lost Kazan access is not emailed; the others still are")
        void personWithoutKazanAccess_isNotEmailed() {
            // Arrange: the reviewer left Kazan, the assignee still works in it
            Ticket ticket = expirationTicketExpiringIn(Duration.ofDays(20));
            User assignee = person(UserKind.HUMAN, "assignee@example.com");
            User formerReviewer = person(UserKind.HUMAN, "former@example.com");
            assign(ticket, assignee);
            addReviewer(ticket, formerReviewer);
            grantKazanAccessTo(assignee);
            recordEveryReminderAsNew();

            // Act
            int emailsQueued = service.remindTicket(ticketId, NOW);

            // Assert: only the assignee is recorded and emailed, and the admins are not asked
            assertThat(emailsQueued).isEqualTo(1);
            verify(ticketExpirationReminderRepository).insertIfAbsent(organizationId, ticketId, assignee.getId(),
                    ticket.getExpiration().getExpiresAt(), 30);
            verify(ticketExpirationReminderRepository, never()).insertIfAbsent(any(), any(),
                    eq(formerReviewer.getId()), any(), anyInt());
            verifyNoInteractions(organizationMemberQueryService);
        }

        @Test
        @DisplayName("When nobody on the ticket can open Kazan, the organization's OWNERs and ADMINs are emailed")
        void nobodyOnTicketWithKazanAccess_emailsOwnersAndAdmins() {
            // Arrange: the only assignee lost Kazan access
            Ticket ticket = expirationTicketExpiringIn(Duration.ofDays(5));
            User formerAssignee = person(UserKind.HUMAN, "former@example.com");
            assign(ticket, formerAssignee);
            grantKazanAccessTo();
            User owner = person(UserKind.HUMAN, "owner@example.com");
            when(organizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId,
                    Set.of(OrganizationMemberRole.OWNER, OrganizationMemberRole.ADMIN)))
                    .thenReturn(Set.of(owner.getId()));
            when(userQueryService.getUserEntitiesByIds(List.of(owner.getId()))).thenReturn(List.of(owner));
            recordEveryReminderAsNew();

            // Act
            int emailsQueued = service.remindTicket(ticketId, NOW);

            // Assert: the owner is recorded at the 7-day step instead of the former assignee
            assertThat(emailsQueued).isEqualTo(1);
            verify(ticketExpirationReminderRepository).insertIfAbsent(organizationId, ticketId, owner.getId(),
                    ticket.getExpiration().getExpiresAt(), 7);
            verify(ticketExpirationReminderRepository, never()).insertIfAbsent(any(), any(),
                    eq(formerAssignee.getId()), any(), anyInt());
        }

        @Test
        @DisplayName("When the only assignee's account is disabled, the organization's OWNERs and ADMINs are emailed")
        void soleAssigneeDisabled_emailsOwnersAndAdmins() {
            // Arrange: the only assignee still holds Kazan access but the account is disabled
            Ticket ticket = expirationTicketExpiringIn(Duration.ofDays(5));
            User disabledAssignee = person(UserKind.HUMAN, "disabled@example.com");
            disabledAssignee.setStatus(UserStatus.DISABLED);
            assign(ticket, disabledAssignee);
            grantKazanAccessTo(disabledAssignee);
            User owner = person(UserKind.HUMAN, "owner@example.com");
            when(organizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId,
                    Set.of(OrganizationMemberRole.OWNER, OrganizationMemberRole.ADMIN)))
                    .thenReturn(Set.of(owner.getId()));
            when(userQueryService.getUserEntitiesByIds(List.of(owner.getId()))).thenReturn(List.of(owner));
            recordEveryReminderAsNew();

            // Act
            int emailsQueued = service.remindTicket(ticketId, NOW);

            // Assert: the owner is recorded at the 7-day step instead of the disabled assignee
            assertThat(emailsQueued).isEqualTo(1);
            verify(ticketExpirationReminderRepository).insertIfAbsent(organizationId, ticketId, owner.getId(),
                    ticket.getExpiration().getExpiresAt(), 7);
            verify(ticketExpirationReminderRepository, never()).insertIfAbsent(any(), any(),
                    eq(disabledAssignee.getId()), any(), anyInt());
        }

        @Test
        @DisplayName("A step already recorded for a person sends that person nothing")
        void stepRecordedBefore_sendsNothing() {
            // Arrange
            Ticket ticket = expirationTicketExpiringIn(Duration.ofDays(20));
            User assignee = person(UserKind.HUMAN, "assignee@example.com");
            assign(ticket, assignee);
            grantKazanAccessTo(assignee);
            when(ticketExpirationReminderRepository.insertIfAbsent(any(), any(), any(), any(), anyInt()))
                    .thenReturn(0);

            // Act
            int emailsQueued = service.remindTicket(ticketId, NOW);

            // Assert: no email is queued again
            assertThat(emailsQueued).isZero();
            verify(outboxEventService, never()).create(any());
        }

        @Test
        @DisplayName("A moved expiry is recorded against the new date, so its steps are sent again")
        void changedExpiry_isRecordedAgainstTheNewDate() {
            // Arrange: the expiry was 20 days ahead and is moved to 25 days ahead, still the 30-day step
            Ticket ticket = expirationTicketExpiringIn(Duration.ofDays(20));
            User assignee = person(UserKind.HUMAN, "assignee@example.com");
            assign(ticket, assignee);
            grantKazanAccessTo(assignee);
            Instant oldExpiry = ticket.getExpiration().getExpiresAt();
            Instant newExpiry = NOW.plus(Duration.ofDays(25));
            when(ticketExpirationReminderRepository.insertIfAbsent(organizationId, ticketId, assignee.getId(),
                    oldExpiry, 30)).thenReturn(1, 0);
            when(ticketExpirationReminderRepository.insertIfAbsent(organizationId, ticketId, assignee.getId(),
                    newExpiry, 30)).thenReturn(1);

            // Act: a run on the old expiry, a repeat run, and a run after the move
            int firstRun = service.remindTicket(ticketId, NOW);
            int repeatRun = service.remindTicket(ticketId, NOW);
            ticket.getExpiration().setExpiresAt(newExpiry);
            int runAfterMove = service.remindTicket(ticketId, NOW);

            // Assert
            assertThat(firstRun).isEqualTo(1);
            assertThat(repeatRun).isZero();
            assertThat(runAfterMove).isEqualTo(1);
            verify(outboxEventService, times(2)).create(any(OutboxCreateDTO.class));
        }

        @Test
        @DisplayName("A DONE ticket is never reminded")
        void doneTicket_isSkipped() {
            // Arrange
            Ticket ticket = expirationTicketExpiringIn(Duration.ofDays(5));
            ticket.setStatus(TicketStatus.DONE);

            // Act
            int emailsQueued = service.remindTicket(ticketId, NOW);

            // Assert: nothing is recorded or emailed
            assertThat(emailsQueued).isZero();
            verifyNoInteractions(ticketExpirationReminderRepository, outboxEventService);
        }

        @Test
        @DisplayName("A deleted ticket is not found and never reminded")
        void deletedTicket_isSkipped() {
            // Arrange: the soft-deleted ticket reads as absent
            when(ticketRepository.findById(ticketId)).thenReturn(Optional.empty());

            // Act
            int emailsQueued = service.remindTicket(ticketId, NOW);

            // Assert
            assertThat(emailsQueued).isZero();
            verifyNoInteractions(ticketExpirationReminderRepository, outboxEventService);
        }

        @Test
        @DisplayName("A ticket that is no longer an expiration is never reminded")
        void retypedTicket_isSkipped() {
            // Arrange
            Ticket ticket = expirationTicketExpiringIn(Duration.ofDays(5));
            ticket.setType(TicketType.BUG);

            // Act
            int emailsQueued = service.remindTicket(ticketId, NOW);

            // Assert
            assertThat(emailsQueued).isZero();
            verifyNoInteractions(ticketExpirationReminderRepository, outboxEventService);
        }

        @Test
        @DisplayName("An expiration ticket without expiration details is never reminded")
        void expirationWithoutDetails_isSkipped() {
            // Arrange
            // A ticket typed EXPIRATION that lost its expiration details.
            Ticket ticket = expirationTicketExpiringIn(Duration.ofDays(5));
            ticket.setExpiration(null);

            // Act: the daily run reminds the ticket.
            int emailsQueued = service.remindTicket(ticketId, NOW);

            // Assert: nothing is recorded or emailed.
            assertThat(emailsQueued).isZero();
            verifyNoInteractions(ticketExpirationReminderRepository, outboxEventService);
        }

        @Test
        @DisplayName("An assignee deleted since is skipped; the people who remain are still emailed")
        void deletedAssignee_isSkipped() {
            // Arrange
            // The ticket is assigned to a user deleted since (read as null) and to one who still works in Kazan.
            Ticket ticket = expirationTicketExpiringIn(Duration.ofDays(20));
            User assignee = person(UserKind.HUMAN, "assignee@example.com");
            assign(ticket, null);
            assign(ticket, assignee);
            grantKazanAccessTo(assignee);
            recordEveryReminderAsNew();

            // Act: the daily run reminds the ticket.
            int emailsQueued = service.remindTicket(ticketId, NOW);

            // Assert: only the remaining assignee is emailed.
            assertThat(emailsQueued).isEqualTo(1);
            verify(ticketExpirationReminderRepository).insertIfAbsent(organizationId, ticketId, assignee.getId(),
                    ticket.getExpiration().getExpiresAt(), 30);
        }

        @Test
        @DisplayName("An expiry further ahead than the first reminder sends nothing yet")
        void expiryBeyondFirstReminder_sendsNothing() {
            // Arrange
            Ticket ticket = expirationTicketExpiringIn(Duration.ofDays(120));
            assign(ticket, person(UserKind.HUMAN, "assignee@example.com"));

            // Act
            int emailsQueued = service.remindTicket(ticketId, NOW);

            // Assert
            assertThat(emailsQueued).isZero();
            verifyNoInteractions(ticketExpirationReminderRepository, outboxEventService);
        }
    }
}
