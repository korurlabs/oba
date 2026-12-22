package com.korur.oba.apps.kazan.ticket.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.board.service.BoardMemberQueryService;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Pins who may find, resolve and read a ticket through a mention, and what a ticket target looks like.
 *
 * Bigger picture:
 * A ticket title can reveal confidential work, so a ticket must reach only users on its board, and a
 * search text, ticket key or title must never reach a log.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Tickets as mention targets")
class TicketMentionProviderUnitTest {

    // The organization whose tickets every test reads.
    private final UUID orgId = UUID.randomUUID();

    // The user who searches or reads in most tests.
    private final UUID userId = UUID.randomUUID();

    // The board the mentioned ticket lives on.
    private final UUID boardId = UUID.randomUUID();

    @Mock
    private TicketQueryService ticketQueryService;

    @Mock
    private BoardMemberQueryService boardMemberQueryService;

    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

    @Mock
    private AppAccessQueryService appAccessQueryService;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private TicketMentionProvider provider;

    @Nested
    @DisplayName("type")
    class Type {

        @Test
        @DisplayName("The provider finds tickets")
        void always_returnsTicket() {
            // Arrange: nothing to prepare.

            // Act: the provider is asked which kind of target it finds.
            MentionEntityType type = provider.type();

            // Assert: it answers tickets.
            assertThat(type).isEqualTo(MentionEntityType.TICKET);
        }
    }

    @Nested
    @DisplayName("search tickets as mention targets")
    class Search {

        @Test
        @DisplayName("A member with Kazan access gets each ticket labelled with key and title and linked to its page")
        void member_getsKeyTitleLabelAndTicketPathInServiceOrder() {
            // Arrange
            // The user is an active member with Kazan access, and two tickets are found on the user's boards.
            givenMentioner(OrganizationMemberRole.MEMBER);
            Ticket first = aTicket("B-1", "Fix login");
            Ticket second = aTicket("B-2", "Add export");
            when(ticketQueryService.searchAccessibleTickets(userId, orgId, "fix", 10))
                    .thenReturn(List.of(first, second));

            // Act: the picker searches for "fix" with room for ten targets.
            List<MentionTargetSummary> targets = provider.search(aUser(), orgId, "fix", 10);

            // Assert: both targets carry type, id, "key title" label and the ticket page, in service order.
            assertThat(targets).containsExactly(
                    new MentionTargetSummary(MentionEntityType.TICKET, first.getId(), "B-1 Fix login",
                            "/ticket/B-1"),
                    new MentionTargetSummary(MentionEntityType.TICKET, second.getId(), "B-2 Add export",
                            "/ticket/B-2"));
            verify(ticketQueryService).searchAccessibleTickets(userId, orgId, "fix", 10);
            verify(ticketQueryService, never()).findEntityInOrganization(org.mockito.ArgumentMatchers.any(),
                    org.mockito.ArgumentMatchers.<Collection<UUID>>any());
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({
                "A/B-1, /ticket/A%2FB-1",
                "../A-1, /ticket/..%2FA-1",
                "MY BOARD-1, /ticket/MY%20BOARD-1"
        })
        @DisplayName("A found ticket whose key holds a slash, dots or a space is linked to its own page only")
        void unusualKey_isLinkedToItsOwnPage(String ticketKey, String ticketPath) {
            // Arrange: a member with Kazan access finds one ticket with an unusual key.
            givenMentioner(OrganizationMemberRole.MEMBER);
            Ticket unusualTicket = aTicket(ticketKey, "Fix login");
            when(ticketQueryService.searchAccessibleTickets(userId, orgId, "fix", 10))
                    .thenReturn(List.of(unusualTicket));

            // Act: the picker searches for "fix".
            List<MentionTargetSummary> targets = provider.search(aUser(), orgId, "fix", 10);

            // Assert: the label shows the key as written, and the link holds it as one encoded part.
            assertThat(targets).containsExactly(new MentionTargetSummary(MentionEntityType.TICKET,
                    unusualTicket.getId(), ticketKey + " Fix login", ticketPath));
        }

        @Test
        @DisplayName("A user without a membership gets nothing and no ticket is read")
        void noMembership_getsNothingWithoutTicketQuery() {
            // Arrange: the organization has no membership of the user.
            when(organizationMemberQueryService.findMember(orgId, userId)).thenReturn(Optional.empty());

            // Act: the picker searches with room for ten targets.
            List<MentionTargetSummary> targets = provider.search(aUser(), orgId, "fix", 10);

            // Assert: nothing comes back, and neither tickets nor Kazan access were read.
            assertThat(targets).isEmpty();
            verifyNoInteractions(ticketQueryService, appAccessQueryService);
        }

        @Test
        @DisplayName("A guest gets nothing and no ticket is read")
        void guest_getsNothingWithoutTicketQuery() {
            // Arrange: the user is a guest of the organization.
            when(organizationMemberQueryService.findMember(orgId, userId))
                    .thenReturn(Optional.of(aMembership(OrganizationMemberRole.GUEST)));

            // Act: the picker searches with room for ten targets.
            List<MentionTargetSummary> targets = provider.search(aUser(), orgId, "fix", 10);

            // Assert: nothing comes back, and neither tickets nor Kazan access were read.
            assertThat(targets).isEmpty();
            verifyNoInteractions(ticketQueryService, appAccessQueryService);
        }

        @Test
        @DisplayName("A member without Kazan access gets nothing and no ticket is read")
        void memberWithoutKazanAccess_getsNothingWithoutTicketQuery() {
            // Arrange: the user is a member who may not open Kazan.
            OrganizationMember membership = aMembership(OrganizationMemberRole.MEMBER);
            when(organizationMemberQueryService.findMember(orgId, userId)).thenReturn(Optional.of(membership));
            when(appAccessQueryService.hasAppAccess(membership, App.KAZAN)).thenReturn(false);

            // Act: the picker searches with room for ten targets.
            List<MentionTargetSummary> targets = provider.search(aUser(), orgId, "fix", 10);

            // Assert: nothing comes back and no ticket was read.
            assertThat(targets).isEmpty();
            verifyNoInteractions(ticketQueryService);
        }

        @Test
        @DisplayName("An amount below one reads nothing at all")
        void amountZero_readsNothing() {
            // Arrange: nothing to prepare.

            // Act: the picker asks for no targets.
            List<MentionTargetSummary> targets = provider.search(aUser(), orgId, "fix", 0);

            // Assert: nothing comes back, and no member, access or ticket was read.
            assertThat(targets).isEmpty();
            verifyNoInteractions(organizationMemberQueryService, appAccessQueryService, ticketQueryService);
        }

        @Test
        @DisplayName("The search text, ticket key and title never reach a log argument")
        void search_logsNoTextKeyOrTitle() {
            // Arrange: a member with Kazan access finds one ticket with a distinctive key and title.
            givenMentioner(OrganizationMemberRole.MEMBER);
            when(ticketQueryService.searchAccessibleTickets(userId, orgId, "zorb", 5))
                    .thenReturn(List.of(aTicket("QUILL-9", "Quarterly secret plan")));

            // Act: the picker searches for "zorb" with room for five targets.
            provider.search(aUser(), orgId, "zorb", 5);

            // Assert: the logger was called, and no value it received holds the text, key or title.
            List<String> loggedValues = collectLoggedValues();
            assertThat(loggedValues).isNotEmpty();
            for (String loggedValue : loggedValues) {
                assertThat(loggedValue).doesNotContain("zorb", "quill-9", "quarterly", "secret plan");
            }
        }
    }

    @Nested
    @DisplayName("resolve mentioned tickets")
    class ResolveReadable {

        @Test
        @DisplayName("Readable ids resolve to their targets keyed by ticket id")
        void readableIds_resolveToTargetsById() {
            // Arrange
            // The user is a member with Kazan access and may read both asked tickets.
            givenMentioner(OrganizationMemberRole.MEMBER);
            Ticket first = aTicket("B-1", "Fix login");
            Ticket second = aTicket("B-2", "Add export");
            when(ticketQueryService.getAccessibleTickets(userId, orgId, List.of(first.getId(), second.getId())))
                    .thenReturn(List.of(first, second));

            // Act: both tickets are resolved.
            Map<UUID, MentionTargetSummary> targets = provider.resolveReadable(aUser(), orgId,
                    List.of(first.getId(), second.getId()));

            // Assert: each id maps to its target.
            assertThat(targets).containsOnlyKeys(first.getId(), second.getId());
            assertThat(targets.get(first.getId())).isEqualTo(new MentionTargetSummary(MentionEntityType.TICKET,
                    first.getId(), "B-1 Fix login", "/ticket/B-1"));
            assertThat(targets.get(second.getId())).isEqualTo(new MentionTargetSummary(MentionEntityType.TICKET,
                    second.getId(), "B-2 Add export", "/ticket/B-2"));
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({
                "A/B-1, /ticket/A%2FB-1",
                "../A-1, /ticket/..%2FA-1",
                "MY BOARD-1, /ticket/MY%20BOARD-1"
        })
        @DisplayName("A mentioned ticket whose key holds a slash, dots or a space is linked to its own page only")
        void unusualKey_isLinkedToItsOwnPage(String ticketKey, String ticketPath) {
            // Arrange: a member with Kazan access may read one ticket with an unusual key.
            givenMentioner(OrganizationMemberRole.MEMBER);
            Ticket unusualTicket = aTicket(ticketKey, "Fix login");
            when(ticketQueryService.getAccessibleTickets(userId, orgId, List.of(unusualTicket.getId())))
                    .thenReturn(List.of(unusualTicket));

            // Act: the ticket is resolved.
            Map<UUID, MentionTargetSummary> targets = provider.resolveReadable(aUser(), orgId,
                    List.of(unusualTicket.getId()));

            // Assert: the label shows the key as written, and the link holds it as one encoded part.
            assertThat(targets).containsOnlyKeys(unusualTicket.getId());
            assertThat(targets.get(unusualTicket.getId())).isEqualTo(new MentionTargetSummary(
                    MentionEntityType.TICKET, unusualTicket.getId(), ticketKey + " Fix login", ticketPath));
        }

        @Test
        @DisplayName("An id the service does not return is absent and nothing is thrown")
        void unreadableId_isAbsent() {
            // Arrange: the user may read the first ticket only; the second is on another board or unknown.
            givenMentioner(OrganizationMemberRole.MEMBER);
            Ticket readable = aTicket("B-1", "Fix login");
            UUID hiddenId = UUID.randomUUID();
            when(ticketQueryService.getAccessibleTickets(userId, orgId, List.of(readable.getId(), hiddenId)))
                    .thenReturn(List.of(readable));

            // Act: both ids are resolved.
            Map<UUID, MentionTargetSummary> targets = provider.resolveReadable(aUser(), orgId,
                    List.of(readable.getId(), hiddenId));

            // Assert: only the readable ticket resolves.
            assertThat(targets).containsOnlyKeys(readable.getId());
        }

        @Test
        @DisplayName("A ticket the service returns although it was not asked for is left out")
        void unrequestedTicket_isLeftOut() {
            // Arrange: the service answers with a ticket whose id was not requested.
            givenMentioner(OrganizationMemberRole.MEMBER);
            UUID askedId = UUID.randomUUID();
            Ticket stray = aTicket("B-7", "Stray");
            when(ticketQueryService.getAccessibleTickets(userId, orgId, List.of(askedId)))
                    .thenReturn(List.of(stray));

            // Act: one id is resolved.
            Map<UUID, MentionTargetSummary> targets = provider.resolveReadable(aUser(), orgId, List.of(askedId));

            // Assert: nothing resolves.
            assertThat(targets).isEmpty();
        }

        @Test
        @DisplayName("A user without a membership resolves nothing and no ticket is read")
        void noMembership_resolvesNothing() {
            // Arrange: the organization has no membership of the user.
            when(organizationMemberQueryService.findMember(orgId, userId)).thenReturn(Optional.empty());

            // Act: a ticket is resolved.
            Map<UUID, MentionTargetSummary> targets = provider.resolveReadable(aUser(), orgId,
                    List.of(UUID.randomUUID()));

            // Assert: nothing resolves and no ticket was read.
            assertThat(targets).isEmpty();
            verifyNoInteractions(ticketQueryService, appAccessQueryService);
        }

        @Test
        @DisplayName("A guest resolves nothing and no ticket is read")
        void guest_resolvesNothing() {
            // Arrange: the user is a guest of the organization.
            when(organizationMemberQueryService.findMember(orgId, userId))
                    .thenReturn(Optional.of(aMembership(OrganizationMemberRole.GUEST)));

            // Act: a ticket is resolved.
            Map<UUID, MentionTargetSummary> targets = provider.resolveReadable(aUser(), orgId,
                    List.of(UUID.randomUUID()));

            // Assert: nothing resolves and no ticket was read.
            assertThat(targets).isEmpty();
            verifyNoInteractions(ticketQueryService, appAccessQueryService);
        }

        @Test
        @DisplayName("A member without Kazan access resolves nothing and no ticket is read")
        void memberWithoutKazanAccess_resolvesNothing() {
            // Arrange: the user is a member who may not open Kazan.
            OrganizationMember membership = aMembership(OrganizationMemberRole.MEMBER);
            when(organizationMemberQueryService.findMember(orgId, userId)).thenReturn(Optional.of(membership));
            when(appAccessQueryService.hasAppAccess(membership, App.KAZAN)).thenReturn(false);

            // Act: a ticket is resolved.
            Map<UUID, MentionTargetSummary> targets = provider.resolveReadable(aUser(), orgId,
                    List.of(UUID.randomUUID()));

            // Assert: nothing resolves and no ticket was read.
            assertThat(targets).isEmpty();
            verifyNoInteractions(ticketQueryService);
        }

        @Test
        @DisplayName("No ids read nothing at all")
        void emptyIds_readsNothing() {
            // Arrange: nothing to prepare.

            // Act: no ticket is resolved.
            Map<UUID, MentionTargetSummary> targets = provider.resolveReadable(aUser(), orgId, List.of());

            // Assert: nothing resolves, and no member, access or ticket was read.
            assertThat(targets).isEmpty();
            verifyNoInteractions(organizationMemberQueryService, appAccessQueryService, ticketQueryService);
        }

        @Test
        @DisplayName("Ticket keys and titles never reach a log argument")
        void resolve_logsNoKeyOrTitle() {
            // Arrange: a member with Kazan access resolves one ticket with a distinctive key and title.
            givenMentioner(OrganizationMemberRole.MEMBER);
            Ticket ticket = aTicket("QUILL-9", "Quarterly secret plan");
            when(ticketQueryService.getAccessibleTickets(userId, orgId, List.of(ticket.getId())))
                    .thenReturn(List.of(ticket));

            // Act: the ticket is resolved.
            provider.resolveReadable(aUser(), orgId, List.of(ticket.getId()));

            // Assert: the logger was called, and no value it received holds the key or the title.
            List<String> loggedValues = collectLoggedValues();
            assertThat(loggedValues).isNotEmpty();
            for (String loggedValue : loggedValues) {
                assertThat(loggedValue).doesNotContain("quill-9", "quarterly", "secret plan");
            }
        }
    }

    @Nested
    @DisplayName("filter the users who may read a ticket mention")
    class FilterReaders {

        @Test
        @DisplayName("Board members with Kazan access are kept, in the given order")
        void boardMembersWithKazanAccess_areKeptInGivenOrder() {
            // Arrange
            // Three users are given; the board holds all three, and all three may open Kazan.
            UUID first = UUID.randomUUID();
            UUID second = UUID.randomUUID();
            UUID third = UUID.randomUUID();
            Ticket ticket = givenTicketExists();
            when(boardMemberQueryService.getMemberUserIds(List.of(boardId)))
                    .thenReturn(List.of(third, first, second));
            when(appAccessQueryService.findUserIdsWithAppAccess(orgId, App.KAZAN, orderedSet(first, second, third)))
                    .thenReturn(Set.of(first, second, third));

            // Act: the mention of the ticket is checked for the three users.
            Set<UUID> readers = provider.filterReaders(orgId, ticket.getId(), List.of(first, second, third));

            // Assert: all three read it, in the given order.
            assertThat(readers).containsExactly(first, second, third);
        }

        @Test
        @DisplayName("A board member who is a guest and has Kazan access is kept")
        void boardMemberGuestWithKazanAccess_isKept() {
            // Arrange
            // The guest is on the board and may open Kazan; the provider has no role rule for readers.
            UUID guest = UUID.randomUUID();
            Ticket ticket = givenTicketExists();
            when(boardMemberQueryService.getMemberUserIds(List.of(boardId))).thenReturn(List.of(guest));
            when(appAccessQueryService.findUserIdsWithAppAccess(orgId, App.KAZAN, orderedSet(guest)))
                    .thenReturn(Set.of(guest));

            // Act: the mention is checked for the guest.
            Set<UUID> readers = provider.filterReaders(orgId, ticket.getId(), List.of(guest));

            // Assert: the guest reads the mention.
            assertThat(readers).containsExactly(guest);
        }

        @Test
        @DisplayName("A board member with a suspended or deleted account is dropped, which only getMemberUserIds checks")
        void inactiveBoardMember_isDroppedByGetMemberUserIdsAccountStatusCheck() {
            // Arrange
            // The inactive user is not returned by getMemberUserIds, the only check of the account status.
            UUID inactive = UUID.randomUUID();
            UUID active = UUID.randomUUID();
            Ticket ticket = givenTicketExists();
            when(boardMemberQueryService.getMemberUserIds(List.of(boardId))).thenReturn(List.of(active));
            when(appAccessQueryService.findUserIdsWithAppAccess(orgId, App.KAZAN, orderedSet(active)))
                    .thenReturn(Set.of(active));

            // Act: the mention is checked for both users.
            Set<UUID> readers = provider.filterReaders(orgId, ticket.getId(), List.of(inactive, active));

            // Assert: only the active member reads it, and the inactive one never reached the access check.
            assertThat(readers).containsExactly(active);
            verify(appAccessQueryService).findUserIdsWithAppAccess(orgId, App.KAZAN, orderedSet(active));
        }

        @Test
        @DisplayName("A board member without Kazan access is dropped")
        void boardMemberWithoutKazanAccess_isDropped() {
            // Arrange: both are on the board, but only one may open Kazan.
            UUID withAccess = UUID.randomUUID();
            UUID withoutAccess = UUID.randomUUID();
            Ticket ticket = givenTicketExists();
            when(boardMemberQueryService.getMemberUserIds(List.of(boardId)))
                    .thenReturn(List.of(withAccess, withoutAccess));
            when(appAccessQueryService.findUserIdsWithAppAccess(orgId, App.KAZAN,
                    orderedSet(withoutAccess, withAccess))).thenReturn(Set.of(withAccess));

            // Act: the mention is checked for both users.
            Set<UUID> readers = provider.filterReaders(orgId, ticket.getId(), List.of(withoutAccess, withAccess));

            // Assert: only the user with access reads it.
            assertThat(readers).containsExactly(withAccess);
        }

        @Test
        @DisplayName("A user who is not on the board is dropped even with Kazan access")
        void nonBoardMember_isDropped() {
            // Arrange: the owner has Kazan access but is not a member of the ticket's board.
            UUID owner = UUID.randomUUID();
            UUID boardMember = UUID.randomUUID();
            Ticket ticket = givenTicketExists();
            when(boardMemberQueryService.getMemberUserIds(List.of(boardId))).thenReturn(List.of(boardMember));
            when(appAccessQueryService.findUserIdsWithAppAccess(orgId, App.KAZAN, orderedSet(boardMember)))
                    .thenReturn(Set.of(boardMember));

            // Act: the mention is checked for the owner and the board member.
            Set<UUID> readers = provider.filterReaders(orgId, ticket.getId(), List.of(owner, boardMember));

            // Assert: only the board member reads it.
            assertThat(readers).containsExactly(boardMember);
        }

        @Test
        @DisplayName("A ticket whose board has no members gives no readers and no access query")
        void boardWithoutMembers_givesNoReadersAndNoAccessQuery() {
            // Arrange: the ticket exists but its board, for example a deleted one, has no members.
            UUID candidate = UUID.randomUUID();
            Ticket ticket = givenTicketExists();
            when(boardMemberQueryService.getMemberUserIds(List.of(boardId))).thenReturn(List.of());

            // Act: the mention is checked for one user.
            Set<UUID> readers = provider.filterReaders(orgId, ticket.getId(), List.of(candidate));

            // Assert: nobody reads it, and Kazan access was never read.
            assertThat(readers).isEmpty();
            verify(appAccessQueryService, never()).findUserIdsWithAppAccess(org.mockito.ArgumentMatchers.any(),
                    org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.<Collection<UUID>>any());
        }

        @Test
        @DisplayName("A ticket the organization does not hold gives no readers and no board or access query")
        void absentTicket_givesNoReadersAndNoFurtherQuery() {
            // Arrange: the organization has no live ticket with this id.
            UUID ticketId = UUID.randomUUID();
            when(ticketQueryService.findEntityInOrganization(orgId, List.of(ticketId))).thenReturn(List.of());

            // Act: the mention is checked for one user.
            Set<UUID> readers = provider.filterReaders(orgId, ticketId, List.of(UUID.randomUUID()));

            // Assert: nobody reads it, and neither board members nor access were read.
            assertThat(readers).isEmpty();
            verifyNoInteractions(boardMemberQueryService, appAccessQueryService);
        }

        @Test
        @DisplayName("No candidates read nothing at all")
        void emptyCandidates_readsNothing() {
            // Arrange: nothing to prepare.

            // Act: the mention is checked for nobody.
            Set<UUID> readers = provider.filterReaders(orgId, UUID.randomUUID(), List.of());

            // Assert: nobody reads it, and no service was called.
            assertThat(readers).isEmpty();
            verifyNoInteractions(ticketQueryService, boardMemberQueryService, organizationMemberQueryService,
                    appAccessQueryService);
        }

        @Test
        @DisplayName("The organization members are never read, so no role rule applies to readers")
        void filterReaders_neverReadsOrganizationMembers() {
            // Arrange: a board member with Kazan access.
            UUID reader = UUID.randomUUID();
            Ticket ticket = givenTicketExists();
            when(boardMemberQueryService.getMemberUserIds(List.of(boardId))).thenReturn(List.of(reader));
            when(appAccessQueryService.findUserIdsWithAppAccess(orgId, App.KAZAN, orderedSet(reader)))
                    .thenReturn(Set.of(reader));

            // Act: the mention is checked for the user.
            provider.filterReaders(orgId, ticket.getId(), List.of(reader));

            // Assert: the organization member service was never called.
            verifyNoInteractions(organizationMemberQueryService);
        }

        @Test
        @DisplayName("The ticket id is the only ticket value that may reach a log argument")
        void filterReaders_logsNoKeyOrTitle() {
            // Arrange: a ticket with a distinctive key and title, and one board member with access.
            UUID reader = UUID.randomUUID();
            Ticket ticket = Ticket.builder().id(UUID.randomUUID()).key("QUILL-9").title("Quarterly secret plan")
                    .board(Board.builder().id(boardId).build()).build();
            when(ticketQueryService.findEntityInOrganization(orgId, List.of(ticket.getId())))
                    .thenReturn(List.of(ticket));
            when(boardMemberQueryService.getMemberUserIds(List.of(boardId))).thenReturn(List.of(reader));
            when(appAccessQueryService.findUserIdsWithAppAccess(orgId, App.KAZAN, orderedSet(reader)))
                    .thenReturn(Set.of(reader));

            // Act: the mention is checked for the user.
            provider.filterReaders(orgId, ticket.getId(), List.of(reader));

            // Assert: the logger was called, and no value it received holds the key or the title.
            List<String> loggedValues = collectLoggedValues();
            assertThat(loggedValues).isNotEmpty();
            for (String loggedValue : loggedValues) {
                assertThat(loggedValue).doesNotContain("quill-9", "quarterly", "secret plan");
            }
        }
    }

    private User aUser() {
        return User.builder().id(userId).build();
    }

    private Ticket aTicket(String key, String title) {
        return Ticket.builder().id(UUID.randomUUID()).key(key).title(title)
                .board(Board.builder().id(boardId).build()).build();
    }

    private OrganizationMember aMembership(OrganizationMemberRole role) {
        return OrganizationMember.builder().role(role).build();
    }

    // Makes the user a member of the given role who has Kazan access.
    private void givenMentioner(OrganizationMemberRole role) {
        OrganizationMember membership = aMembership(role);
        when(organizationMemberQueryService.findMember(orgId, userId)).thenReturn(Optional.of(membership));
        when(appAccessQueryService.hasAppAccess(membership, App.KAZAN)).thenReturn(true);
    }

    // Makes the organization hold a ticket on the test board and returns it.
    private Ticket givenTicketExists() {
        Ticket ticket = aTicket("B-1", "Fix login");
        when(ticketQueryService.findEntityInOrganization(orgId, List.of(ticket.getId())))
                .thenReturn(List.of(ticket));
        return ticket;
    }

    // The access check receives the candidates as an ordered set; set equality ignores order, which
    // the result assertions cover.
    private Set<UUID> orderedSet(UUID... ids) {
        Set<UUID> set = new LinkedHashSet<>();
        for (UUID id : ids) {
            set.add(id);
        }
        return set;
    }

    private List<String> collectLoggedValues() {
        List<String> loggedValues = new ArrayList<>();
        for (Invocation invocation : mockingDetails(loggingService).getInvocations()) {
            for (Object argument : invocation.getArguments()) {
                loggedValues.add(String.valueOf(argument).toLowerCase());
            }
        }
        return loggedValues;
    }
}
