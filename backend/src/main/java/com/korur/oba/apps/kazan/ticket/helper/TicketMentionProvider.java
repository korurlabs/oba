package com.korur.oba.apps.kazan.ticket.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriUtils;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.board.service.BoardMemberQueryService;
import com.korur.oba.apps.kazan.ticket.constant.TicketConstant;
import com.korur.oba.apps.kazan.ticket.constant.helper.TicketMentionProviderLogConstant;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.provider.MentionProvider;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Finds the tickets of one organization as mention targets, labelled with the ticket key and title
 * and linked to the ticket page under Kazan.
 *
 * Bigger picture:
 * A ticket is readable only on the boards a user is a member of, so every ticket read goes through a
 * board-scoped query of {@link TicketQueryService} and is scoped to the organization. Mentioning a
 * ticket is a member's action: search and resolve answer only an active member, admin or owner of an
 * active organization with Kazan access, and anyone else costs no ticket query. This provider checks
 * that itself rather than trusting a caller. Reading a ticket mention follows Kazan's own minimum role,
 * so a board member of any role, guest included, may read one. A deleted, unknown, other-organization
 * or unreadable ticket is left out, never thrown for.
 *
 * Who bounds the input:
 * The caller bounds the length of the search text and the amount of search, and the number of ids
 * given to resolve, which become one IN list; this provider applies none of these limits itself.
 * The mentioner check covers the membership, its role, the organization and Kazan access, not the
 * acting user's account status: in a request authentication covers it, and an asynchronous caller
 * passes only an active acting user.
 *
 * Search text, ticket keys and titles are never logged.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class TicketMentionProvider implements MentionProvider {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(TicketMentionProvider.class);

    // The lowest organization role that may mention a ticket; reading a ticket mention has no role rule.
    private static final OrganizationMemberRole MINIMUM_MENTIONER_ROLE = OrganizationMemberRole.MEMBER;

    private final TicketQueryService ticketQueryService;

    private final BoardMemberQueryService boardMemberQueryService;

    private final OrganizationMemberQueryService organizationMemberQueryService;

    private final AppAccessQueryService appAccessQueryService;

    private final LoggingService loggingService;

    /** {@inheritDoc} */
    @Override
    public MentionEntityType type() {
        return MentionEntityType.TICKET;
    }

    /**
     * {@inheritDoc} Empty for a user who may not mention tickets. Only tickets on the user's boards are
     * searched, in key order. The caller bounds the search text and amount; the text is never logged.
     */
    @Override
    public List<MentionTargetSummary> search(User user, UUID orgId, String search, int amount) {
        // Record what was asked; the search text is left out because it may hold a name.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, TicketMentionProviderLogConstant.TARGETS_SEARCHING,
                amount);
        // Find out whether the user's membership, role and Kazan access allow mentioning tickets.
        boolean ticketMentioner = isTicketMentioner(orgId, user.getId(), amount);
        // Read the matching tickets on the user's boards, unless the user may not mention tickets.
        List<Ticket> foundTickets = findSearchedTickets(ticketMentioner, user.getId(), orgId, search, amount);
        // Describe every ticket as a mention target with its key, title and page.
        List<MentionTargetSummary> ticketTargets = buildTicketTargets(foundTickets);
        // Record how many targets the picker gets.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, TicketMentionProviderLogConstant.TARGETS_SEARCHED,
                ticketTargets.size());
        return ticketTargets;
    }

    /**
     * {@inheritDoc} Empty for a user who may not mention tickets; a ticket on a board the user is not a
     * member of is left out. The caller bounds the number of ids, which are read in one query.
     */
    @Override
    public Map<UUID, MentionTargetSummary> resolveReadable(User user, UUID orgId, Collection<UUID> ids) {
        // Record how many tickets were asked for.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, TicketMentionProviderLogConstant.TARGETS_RESOLVING,
                ids.size());
        // Find out whether the user's membership, role and Kazan access allow mentioning tickets.
        boolean ticketMentioner = isTicketMentioner(orgId, user.getId(), ids.size());
        // Read the asked tickets on the user's boards, unless the user may not mention tickets.
        List<Ticket> readableTickets = findReadableTickets(ticketMentioner, user.getId(), orgId, ids);
        // Describe every ticket as a mention target with its key, title and page.
        List<MentionTargetSummary> ticketTargets = buildTicketTargets(readableTickets);
        // Keep only the tickets that were asked for; any other id has no target.
        Map<UUID, MentionTargetSummary> requestedTargets = selectRequestedTargets(ticketTargets, ids);
        // Record how many of the asked tickets resolved.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, TicketMentionProviderLogConstant.TARGETS_RESOLVED,
                ids.size(), requestedTargets.size());
        return requestedTargets;
    }

    /**
     * {@inheritDoc} A reader is a member of the ticket's board of any role, guest included, who may
     * open Kazan. Each part of "active member" is enforced by one call:
     * {@link BoardMemberQueryService#getMemberUserIds} keeps only board members with an active
     * membership of the organization and an active user account, and it is the only check of the
     * account status; {@link AppAccessQueryService#findUserIdsWithAppAccess} then keeps those with an
     * active membership of an active organization and Kazan access, and checks no account status.
     * A ticket on a deleted board drops out because deleting a board soft-deletes its board members,
     * so {@link BoardMemberQueryService#getMemberUserIds} returns no one for it.
     */
    @Override
    public Set<UUID> filterReaders(UUID orgId, UUID entityId, Collection<UUID> userIds) {
        // Record which ticket's mention is checked and for how many users.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, TicketMentionProviderLogConstant.READERS_FILTERING,
                entityId, userIds.size());
        // Find the mentioned ticket if it still lives in the organization, unless no user is to be checked.
        List<Ticket> mentionedTickets = findMentionedTicket(orgId, entityId, userIds.size());
        // Keep the given users who are active members of the ticket's board, in the given order.
        Set<UUID> boardMemberCandidates = selectBoardMemberCandidates(mentionedTickets, userIds);
        // Keep the board members who may open Kazan, in the given order.
        Set<UUID> readers = selectTicketReaders(orgId, boardMemberCandidates);
        // Record how many of the given users may read the mention.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, TicketMentionProviderLogConstant.READERS_FILTERED,
                entityId, userIds.size(), readers.size());
        return readers;
    }

    /**
     * True for an active member with at least the member role and Kazan access in an active
     * organization. Nothing wanted costs no query.
     */
    private boolean isTicketMentioner(UUID orgId, UUID userId, int wantedCount) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, TicketMentionProviderLogConstant.MENTIONER_CHECKING,
                wantedCount);
        // A call that wants no ticket needs no membership read.
        if (wantedCount < 1) {
            loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                    TicketMentionProviderLogConstant.MENTIONER_NOT_CHECKED, wantedCount);
            return false;
        }
        OrganizationMember membership = organizationMemberQueryService.findMember(orgId, userId).orElse(null);
        boolean ticketMentioner = false;
        // Only a membership with at least the member role may mention tickets, and only with Kazan access;
        // the access check also requires the membership and the organization to be active.
        if (membership != null && membership.getRole().isAtLeast(MINIMUM_MENTIONER_ROLE)) {
            ticketMentioner = appAccessQueryService.hasAppAccess(membership, App.KAZAN);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, TicketMentionProviderLogConstant.MENTIONER_CHECKED,
                ticketMentioner);
        return ticketMentioner;
    }

    /** Reads the matching tickets on the user's boards in key order; a non-mentioner reads nothing. */
    private List<Ticket> findSearchedTickets(boolean ticketMentioner, UUID userId, UUID orgId, String search,
                                             int amount) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                TicketMentionProviderLogConstant.SEARCHED_TICKETS_FINDING, ticketMentioner, amount);
        List<Ticket> foundTickets = List.of();
        // Only a user who may mention tickets costs a ticket query.
        if (ticketMentioner) {
            foundTickets = ticketQueryService.searchAccessibleTickets(userId, orgId, search, amount);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, TicketMentionProviderLogConstant.SEARCHED_TICKETS_FOUND,
                foundTickets.size());
        return foundTickets;
    }

    /** Reads the asked tickets on the user's boards; a non-mentioner reads nothing. */
    private List<Ticket> findReadableTickets(boolean ticketMentioner, UUID userId, UUID orgId,
                                             Collection<UUID> ids) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                TicketMentionProviderLogConstant.READABLE_TICKETS_FINDING, ticketMentioner, ids.size());
        List<Ticket> readableTickets = List.of();
        // Only a user who may mention tickets costs a ticket query.
        if (ticketMentioner) {
            readableTickets = ticketQueryService.getAccessibleTickets(userId, orgId, new ArrayList<>(ids));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, TicketMentionProviderLogConstant.READABLE_TICKETS_FOUND,
                readableTickets.size());
        return readableTickets;
    }

    /**
     * Reads the mentioned ticket if it lives in the organization, from any of its boards; empty when it
     * is deleted, unknown or of another organization. Without users to check nothing is read.
     */
    private List<Ticket> findMentionedTicket(UUID orgId, UUID entityId, int candidateCount) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                TicketMentionProviderLogConstant.MENTIONED_TICKET_FINDING, entityId, candidateCount);
        List<Ticket> mentionedTickets = List.of();
        // Only a mention with users to check costs a query.
        if (candidateCount >= 1) {
            mentionedTickets = ticketQueryService.findEntityInOrganization(orgId, List.of(entityId));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, TicketMentionProviderLogConstant.MENTIONED_TICKET_FOUND,
                entityId, mentionedTickets.size());
        return mentionedTickets;
    }

    /**
     * Picks the given users who are members of the mentioned ticket's board, in the given order. A
     * board member counts only with an active membership and user account. No ticket costs no query.
     */
    private Set<UUID> selectBoardMemberCandidates(List<Ticket> mentionedTickets, Collection<UUID> userIds) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                TicketMentionProviderLogConstant.BOARD_MEMBER_CANDIDATES_SELECTING, mentionedTickets.size(),
                userIds.size());
        Set<UUID> boardMemberCandidates = new LinkedHashSet<>();
        // A mention of a ticket that is gone has no board to read members from.
        if (mentionedTickets.isEmpty()) {
            loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                    TicketMentionProviderLogConstant.BOARD_MEMBER_CANDIDATES_SELECTED, boardMemberCandidates.size());
            return boardMemberCandidates;
        }
        List<UUID> ticketBoards = new ArrayList<>();
        // Collect the board of the mentioned ticket.
        for (Ticket ticket : mentionedTickets) {
            ticketBoards.add(ticket.getBoard().getId());
        }
        Set<UUID> boardMembers = new HashSet<>(boardMemberQueryService.getMemberUserIds(ticketBoards));
        // Keep each given user who is a member of the ticket's board, in the given order.
        for (UUID userId : userIds) {
            if (boardMembers.contains(userId)) {
                boardMemberCandidates.add(userId);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                TicketMentionProviderLogConstant.BOARD_MEMBER_CANDIDATES_SELECTED, boardMemberCandidates.size());
        return boardMemberCandidates;
    }

    /**
     * Picks the board member candidates who may open Kazan in an active organization with an active
     * membership, of any role, in the given order. No candidate costs no query.
     */
    private Set<UUID> selectTicketReaders(UUID orgId, Set<UUID> boardMemberCandidates) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, TicketMentionProviderLogConstant.TICKET_READERS_SELECTING,
                boardMemberCandidates.size());
        Set<UUID> readers = new LinkedHashSet<>();
        // No board member to check means no reader and no access query.
        if (boardMemberCandidates.isEmpty()) {
            loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                    TicketMentionProviderLogConstant.TICKET_READERS_SELECTED, readers.size());
            return readers;
        }
        Set<UUID> kazanUsers = appAccessQueryService.findUserIdsWithAppAccess(orgId, App.KAZAN,
                boardMemberCandidates);
        // Keep each board member who may open Kazan, in the given order.
        for (UUID candidate : boardMemberCandidates) {
            if (kazanUsers.contains(candidate)) {
                readers.add(candidate);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, TicketMentionProviderLogConstant.TICKET_READERS_SELECTED,
                readers.size());
        return readers;
    }

    /** Describes each ticket as a mention target in the order read: key and title, and the ticket page. */
    private List<MentionTargetSummary> buildTicketTargets(List<Ticket> tickets) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, TicketMentionProviderLogConstant.TICKET_TARGETS_BUILDING,
                tickets.size());
        List<MentionTargetSummary> ticketTargets = new ArrayList<>();
        // Describe every ticket, keeping the order of the query.
        for (Ticket ticket : tickets) {
            String label = ticket.getKey() + TicketConstant.TICKET_LABEL_SEPARATOR + ticket.getTitle();
            // The key becomes one part of the link, so no character in it can lead to another page.
            String path = TicketConstant.TICKET_PATH_PREFIX
                    + UriUtils.encodePathSegment(ticket.getKey(), StandardCharsets.UTF_8);
            ticketTargets.add(new MentionTargetSummary(MentionEntityType.TICKET, ticket.getId(), label, path));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, TicketMentionProviderLogConstant.TICKET_TARGETS_BUILT,
                ticketTargets.size());
        return ticketTargets;
    }

    /** Picks the targets whose ticket was asked for, by ticket id; an asked id without a target stays out. */
    private Map<UUID, MentionTargetSummary> selectRequestedTargets(List<MentionTargetSummary> ticketTargets,
                                                                   Collection<UUID> ids) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                TicketMentionProviderLogConstant.REQUESTED_TARGETS_SELECTING, ticketTargets.size(), ids.size());
        Set<UUID> requestedTickets = new HashSet<>(ids);
        Map<UUID, MentionTargetSummary> requestedTargets = new LinkedHashMap<>();
        // Keep every ticket target that was asked for, by its ticket id.
        for (MentionTargetSummary target : ticketTargets) {
            if (requestedTickets.contains(target.id())) {
                requestedTargets.put(target.id(), target);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                TicketMentionProviderLogConstant.REQUESTED_TARGETS_SELECTED, requestedTargets.size());
        return requestedTargets;
    }
}
