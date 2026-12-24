package com.korur.oba.apps.kazan.ticket.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketAssignee;
import com.korur.oba.apps.kazan.ticket.entity.TicketReviewer;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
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
 * Purpose:
 * Pins who is reminded of an expiration ticket: the human assignees and reviewers who can act, else the
 * organization's owners and admins.
 *
 * Bigger picture:
 * A reminder sent to someone who cannot open the ticket is lost, and an expiry nobody hears of is missed, so the
 * reminder run and the read of reminders still to come must name the same people who can act.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Deciding who is reminded of an expiration ticket")
class TicketExpirationRecipientHelperUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    @Mock
    private AppAccessQueryService appAccessQueryService;

    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

    @Mock
    private UserQueryService userQueryService;

    @Mock
    private LoggingService loggingService;

    private TicketExpirationRecipientHelper helper;

    @BeforeEach
    void setUp() {
        helper = new TicketExpirationRecipientHelper(appAccessQueryService, organizationMemberQueryService,
                userQueryService, loggingService);
    }

    private Ticket buildExpirationTicket() {
        Board board = Board.builder().id(UUID.randomUUID()).name("Board").slug("board").prefix("KZN")
                .organizationId(organizationId).build();
        Ticket ticket = Ticket.builder()
                .key("KZN-88")
                .title("Renew the wildcard certificate")
                .type(TicketType.EXPIRATION)
                .status(TicketStatus.TODO)
                .board(board)
                .build();
        ticket.setId(UUID.randomUUID());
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

    private User organizationOwner() {
        User owner = person(UserKind.HUMAN, "owner@example.com");
        when(organizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId,
                Set.of(OrganizationMemberRole.OWNER, OrganizationMemberRole.ADMIN)))
                .thenReturn(Set.of(owner.getId()));
        when(userQueryService.getUserEntitiesByIds(List.of(owner.getId()))).thenReturn(List.of(owner));
        return owner;
    }

    @Nested
    @DisplayName("Finding the people to remind of an expiration ticket")
    class FindRecipients {

        @Test
        @DisplayName("Each human assignee and reviewer is reminded once, assignees first, agents are skipped")
        void humansOnTicket_eachRemindedOnce() {
            // Arrange: the assignee also reviews, and an agent is assigned
            Ticket ticket = buildExpirationTicket();
            User assignee = person(UserKind.HUMAN, "assignee@example.com");
            User reviewer = person(UserKind.HUMAN, "reviewer@example.com");
            assign(ticket, assignee);
            assign(ticket, person(UserKind.AGENT, null));
            addReviewer(ticket, reviewer);
            addReviewer(ticket, assignee);
            grantKazanAccessTo(assignee, reviewer);

            // Act
            List<User> recipients = helper.findRecipients(ticket);

            // Assert: the two people, each once, and the admins are not asked
            assertThat(recipients).containsExactly(assignee, reviewer);
            verifyNoInteractions(organizationMemberQueryService);
        }

        @Test
        @DisplayName("A ticket with only an agent on it reminds the organization's OWNERs and ADMINs")
        void noHumanOnTicket_remindsOwnersAndAdmins() {
            // Arrange
            Ticket ticket = buildExpirationTicket();
            assign(ticket, person(UserKind.AGENT, null));
            User owner = organizationOwner();

            // Act
            List<User> recipients = helper.findRecipients(ticket);

            // Assert
            assertThat(recipients).containsExactly(owner);
        }

        @Test
        @DisplayName("An assignee or reviewer who lost Kazan access is not reminded; the others still are")
        void personWithoutKazanAccess_isNotReminded() {
            // Arrange: the reviewer left Kazan, the assignee still works in it
            Ticket ticket = buildExpirationTicket();
            User assignee = person(UserKind.HUMAN, "assignee@example.com");
            User formerReviewer = person(UserKind.HUMAN, "former@example.com");
            assign(ticket, assignee);
            addReviewer(ticket, formerReviewer);
            grantKazanAccessTo(assignee);

            // Act
            List<User> recipients = helper.findRecipients(ticket);

            // Assert: only the assignee, and the admins are not asked
            assertThat(recipients).containsExactly(assignee);
            verifyNoInteractions(organizationMemberQueryService);
        }

        @Test
        @DisplayName("When nobody on the ticket can open Kazan, the organization's OWNERs and ADMINs are reminded")
        void nobodyOnTicketWithKazanAccess_remindsOwnersAndAdmins() {
            // Arrange: the only assignee lost Kazan access
            Ticket ticket = buildExpirationTicket();
            assign(ticket, person(UserKind.HUMAN, "former@example.com"));
            grantKazanAccessTo();
            User owner = organizationOwner();

            // Act
            List<User> recipients = helper.findRecipients(ticket);

            // Assert: the owner instead of the former assignee
            assertThat(recipients).containsExactly(owner);
        }

        @Test
        @DisplayName("When the only assignee's account is disabled, the organization's OWNERs and ADMINs are reminded")
        void soleAssigneeDisabled_remindsOwnersAndAdmins() {
            // Arrange: the only assignee still holds Kazan access but the account is disabled
            Ticket ticket = buildExpirationTicket();
            User disabledAssignee = person(UserKind.HUMAN, "disabled@example.com");
            disabledAssignee.setStatus(UserStatus.DISABLED);
            assign(ticket, disabledAssignee);
            grantKazanAccessTo(disabledAssignee);
            User owner = organizationOwner();

            // Act
            List<User> recipients = helper.findRecipients(ticket);

            // Assert: the owner instead of the disabled assignee
            assertThat(recipients).containsExactly(owner);
        }

        @Test
        @DisplayName("An assignee deleted since is skipped; the people who remain are still reminded")
        void deletedAssignee_isSkipped() {
            // Arrange: one assignee was deleted since (read as null), the other still works in Kazan
            Ticket ticket = buildExpirationTicket();
            User assignee = person(UserKind.HUMAN, "assignee@example.com");
            assign(ticket, null);
            assign(ticket, assignee);
            grantKazanAccessTo(assignee);

            // Act
            List<User> recipients = helper.findRecipients(ticket);

            // Assert: only the remaining assignee
            assertThat(recipients).containsExactly(assignee);
        }
    }
}
