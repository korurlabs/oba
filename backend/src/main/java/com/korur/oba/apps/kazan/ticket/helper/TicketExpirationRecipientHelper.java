package com.korur.oba.apps.kazan.ticket.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.constant.helper.TicketExpirationRecipientHelperLogConstant;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketAssignee;
import com.korur.oba.apps.kazan.ticket.entity.TicketReviewer;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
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
 * Decides who is reminded of an expiration ticket: its human assignees and reviewers who can still act on it, else
 * the owners and admins of the organization.
 *
 * Bigger picture:
 * The reminder run of {@link com.korur.oba.apps.kazan.ticket.service.TicketExpirationService} emails these people,
 * and a read of the reminders still to come must name the same people, so the rule lives here once. People and
 * access are read through {@link UserQueryService}, {@link AppAccessQueryService} and
 * {@link OrganizationMemberQueryService}, never through another domain's repository.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class TicketExpirationRecipientHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(TicketExpirationRecipientHelper.class);

    private final AppAccessQueryService appAccessQueryService;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final UserQueryService userQueryService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * The people to remind of an expiration ticket: each active human assignee and reviewer with Kazan access, once,
     * assignees first; when there is none, the active human OWNERs and ADMINs of the ticket's organization.
     *
     * Bigger picture:
     * A deleted user, an agent, a disabled account or someone who lost Kazan access cannot open the ticket, so a
     * reminder to them would be lost. Falling back to the roles that run the organization makes sure an expiry is
     * never missed only because nobody on the ticket can act; the switch is logged with the ticket id.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param ticket the expiration ticket, with its board, assignees and reviewers
     * @return the people to remind, never null; empty only when the organization has no active owner or admin either
     */
    public List<User> findRecipients(Ticket ticket) {
        // Record which ticket's people are looked up.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                TicketExpirationRecipientHelperLogConstant.RESOLVING_RECIPIENTS, ticket.getId());
        // The active human assignees and reviewers, each once, assignees first.
        List<User> peopleWhoCanReadEmail = selectActiveHumansOnTicket(ticket);
        // Someone who lost Kazan access cannot open the ticket, as a renewal takes over only those who can.
        UUID organizationId = ticket.getBoard().getOrganizationId();
        Set<UUID> peopleWithKazanAccess = appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN,
                selectPeopleToCheckForKazanAccess(peopleWhoCanReadEmail));
        // Only a person who can still open the ticket is reminded.
        List<User> peopleWhoCanAct = selectPeopleWithKazanAccess(peopleWhoCanReadEmail, peopleWithKazanAccess);
        // Nobody on the ticket who can act: the roles that run the organization are told instead.
        List<User> recipients = selectAdminsWhenNobodyCanAct(ticket.getId(), organizationId, peopleWhoCanAct);
        // Record how many people are reminded.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                TicketExpirationRecipientHelperLogConstant.RECIPIENTS_RESOLVED, ticket.getId(),
                recipients.size());
        return recipients;
    }

    private List<User> selectActiveHumansOnTicket(Ticket ticket) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                TicketExpirationRecipientHelperLogConstant.ACTIVE_HUMANS_SELECTING, ticket.getId(),
                ticket.getAssignees().size(), ticket.getReviewers().size());
        List<User> people = new ArrayList<>();
        // The assignees are reminded first.
        for (TicketAssignee assignee : ticket.getAssignees()) {
            people.add(assignee.getUser());
        }
        // The reviewers are reminded as well.
        for (TicketReviewer reviewer : ticket.getReviewers()) {
            people.add(reviewer.getUser());
        }
        List<User> activeHumans = new ArrayList<>();
        List<UUID> peopleAlreadyListed = new ArrayList<>();
        // A deleted user reads as null, an agent reads no email, and a disabled account cannot sign in to act.
        for (User person : people) {
            if (person != null && person.getKind() != UserKind.AGENT && person.getStatus() == UserStatus.ACTIVE
                    && !peopleAlreadyListed.contains(person.getId())) {
                peopleAlreadyListed.add(person.getId());
                activeHumans.add(person);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                TicketExpirationRecipientHelperLogConstant.ACTIVE_HUMANS_SELECTED, ticket.getId(),
                activeHumans.size());
        return activeHumans;
    }

    private List<UUID> selectPeopleToCheckForKazanAccess(List<User> people) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                TicketExpirationRecipientHelperLogConstant.KAZAN_ACCESS_CHECKS_SELECTING, people.size());
        List<UUID> peopleToCheck = new ArrayList<>();
        // The ids in the same order as the people.
        for (User person : people) {
            peopleToCheck.add(person.getId());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                TicketExpirationRecipientHelperLogConstant.KAZAN_ACCESS_CHECKS_SELECTED, peopleToCheck.size());
        return peopleToCheck;
    }

    private List<User> selectPeopleWithKazanAccess(List<User> people, Set<UUID> peopleWithKazanAccess) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                TicketExpirationRecipientHelperLogConstant.PEOPLE_WITH_KAZAN_ACCESS_SELECTING, people.size(),
                peopleWithKazanAccess.size());
        List<User> peopleWhoCanAct = new ArrayList<>();
        // Only a person who can still open the ticket is kept, in the same order.
        for (User person : people) {
            if (peopleWithKazanAccess.contains(person.getId())) {
                peopleWhoCanAct.add(person);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                TicketExpirationRecipientHelperLogConstant.PEOPLE_WITH_KAZAN_ACCESS_SELECTED, peopleWhoCanAct.size());
        return peopleWhoCanAct;
    }

    private List<User> selectAdminsWhenNobodyCanAct(UUID ticketId, UUID organizationId, List<User> peopleWhoCanAct) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                TicketExpirationRecipientHelperLogConstant.ADMIN_FALLBACK_SELECTING, ticketId,
                peopleWhoCanAct.size());
        // People on the ticket who can act are reminded themselves.
        List<User> recipients = peopleWhoCanAct;
        // Nobody on the ticket can act, so the roles that run the organization are reminded instead.
        if (peopleWhoCanAct.isEmpty()) {
            Set<UUID> organizationAdmins = organizationMemberQueryService.findActiveHumanUserIdsByRoles(
                    organizationId, Set.of(OrganizationMemberRole.OWNER, OrganizationMemberRole.ADMIN));
            // The switch is traceable, so a reminder an admin received can be explained by the ticket it came from.
            loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                    TicketExpirationRecipientHelperLogConstant.FALLING_BACK_TO_ADMINS, ticketId,
                    organizationAdmins.size());
            recipients = userQueryService.getUserEntitiesByIds(new ArrayList<>(organizationAdmins));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                TicketExpirationRecipientHelperLogConstant.ADMIN_FALLBACK_SELECTED, ticketId, recipients.size());
        return recipients;
    }
}
