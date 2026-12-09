package com.korur.oba.apps.kaya.agentwork.helper;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.constant.helper.AgentRunTicketReporterLogConstant;
import com.korur.oba.apps.kaya.delivery.DeliveryProposalProperties;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.event.AgentTicketNoticeRequestedEvent;
import com.korur.oba.shrine.agent.event.AgentTicketUpdateRequestedEvent;
import com.korur.oba.shrine.agent.helper.AgentHelper;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Decides what an agent's run and its pull request report on the ticket, a comment and a status move, both
 * in the agent's name because a comment needs a user as its author and the run is the agent's, and asks the
 * ticket app to write them with an {@link AgentTicketUpdateRequestedEvent}. The ticket app writes inside the
 * caller's transaction, so a change that rolls back takes its report with it.
 *
 * A comment on the ticket reaches nobody by itself, so when a person must act, the agent also tells that
 * person in a notice with an {@link AgentTicketNoticeRequestedEvent}: the owner when the agent's work stops or
 * waits, through {@link AgentHelper#notifyOwnerAboutTicket}; the deciders when a plan waits for a decision, and
 * the person who assigned the agent when the assignment started no plan run, through
 * {@link AgentHelper#requestTicketNotice}. Kazan posts the notice after the commit.
 */
@Component
@RequiredArgsConstructor
public class AgentRunTicketReporter {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentRunTicketReporter.class);

    private final UserQueryService userQueryService;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final AppAccessQueryService appAccessQueryService;
    private final AgentHelper agentHelper;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final DeliveryProposalProperties deliveryProposalProperties;
    private final LoggingService loggingService;

    /**
     * Comments on a ticket in the agent's name. A run whose ticket was deleted, or an agent that left the
     * organization, gets no comment, and the skip is logged; the ticket app skips a ticket deleted since.
     *
     * @param organizationId organization of the run
     * @param agentUserId    the agent
     * @param ticketId       the ticket, nullable once it was deleted
     * @param text           the comment
     */
    public void comment(UUID organizationId, UUID agentUserId, UUID ticketId, String text) {
        if (ticketId == null) {
            loggingService.warn(LOG_PREFIX, LogLayer.HELPER,
                    AgentRunTicketReporterLogConstant.COMMENT_SKIPPED_TICKET_GONE, null, agentUserId);
            return;
        }
        if (!isAgentOf(organizationId, agentUserId, ticketId)) {
            return;
        }
        applicationEventPublisher.publishEvent(new AgentTicketUpdateRequestedEvent(organizationId, ticketId,
                agentUserId, text, null, Set.of()));
    }

    /**
     * Moves a ticket in the agent's name, only from one of the given stages, so a person's later move is never
     * undone.
     *
     * @param organizationId organization of the run
     * @param ticketId       the ticket, nullable once it was deleted
     * @param agentUserId    the agent
     * @param fromStages     the stages the ticket may be in for the move
     * @param targetStage    the stage to move to; DONE only for a merged pull request
     */
    public void move(UUID organizationId, UUID ticketId, UUID agentUserId, Set<AgentTicketStage> fromStages,
                     AgentTicketStage targetStage) {
        if (ticketId != null) {
            applicationEventPublisher.publishEvent(new AgentTicketUpdateRequestedEvent(organizationId, ticketId,
                    agentUserId, null, targetStage, fromStages));
        }
    }

    /**
     * Tells the agent's owner in a notice from the agent, because the owner must act on the ticket:
     * take over a ticket the agent's work put back, or see why a build waits. The owner answers for the
     * agent, so the owner is the person to tell. An agent that left the organization, an agent without an
     * owner or a deleted ticket tells nobody.
     *
     * @param organizationId organization of the run
     * @param agentUserId    the agent, the author of the notice
     * @param ticketId       the ticket, nullable once it was deleted
     * @param text           what the owner must know, with the link to act on
     */
    public void notifyOwner(UUID organizationId, UUID agentUserId, UUID ticketId, String text) {
        // Record which agent tells its owner about which ticket, so a notice that never arrived can be traced.
        loggingService.info(LOG_PREFIX, LogLayer.HELPER, AgentRunTicketReporterLogConstant.NOTIFYING_OWNER,
                ticketId, agentUserId);
        // The owner answers for the agent's work, so the owner of a live agent is told after the commit.
        Set<UUID> ownerTold = agentHelper.notifyOwnerAboutTicket(organizationId, agentUserId, ticketId, text);
        // Record who is told, so an owner who got nothing shows as an empty list.
        loggingService.info(LOG_PREFIX, LogLayer.HELPER, AgentRunTicketReporterLogConstant.OWNER_NOTIFIED,
                ticketId, agentUserId, ownerTold);
    }

    /**
     * Tells the people who may decide the agent's plan in a notice from the agent, which names them as
     * {@link AgentRunConstant#NOTICE_LABEL_REVIEWER}, because the plan waits for their decision. A plan of an
     * agent is decided by an ADMIN or OWNER of the organization, a person, who may open Kaya, where the plan is
     * decided. A deleted ticket, or an organization without such a person, tells nobody.
     *
     * @param organizationId organization of the run
     * @param agentUserId    the agent, the author of the notice
     * @param ticketId       the ticket, nullable once it was deleted
     * @param text           what the deciders must know, with the link to the plan
     */
    public void notifyDeciders(UUID organizationId, UUID agentUserId, UUID ticketId, String text) {
        // Record which agent asks for a decision on which ticket, so a notice that never arrived can be traced.
        loggingService.info(LOG_PREFIX, LogLayer.HELPER, AgentRunTicketReporterLogConstant.NOTIFYING_DECIDERS,
                ticketId, agentUserId);
        // Only an active ADMIN or OWNER who is a person and may open Kaya can decide the plan.
        Set<UUID> decidersToTell = findDecidersToTell(organizationId, ticketId);
        // Ask Kazan to post the notice for the deciders after the commit; with nobody to tell, nothing is asked.
        agentHelper.requestTicketNotice(organizationId, agentUserId, ticketId, text,
                AgentRunConstant.NOTICE_LABEL_REVIEWER, decidersToTell);
        // Record who is told, so deciders who got nothing show as an empty list.
        loggingService.info(LOG_PREFIX, LogLayer.HELPER, AgentRunTicketReporterLogConstant.DECIDERS_NOTIFIED,
                ticketId, agentUserId, decidersToTell);
    }

    /**
     * Tells the person who assigned the agent why the assignment started no plan run, in a notice from the
     * agent that names them as {@link AgentRunConstant#NOTICE_LABEL_ASSIGNED_BY}, so the assignment does not
     * fail in silence. The notice is {@link AgentRunConstant#NOTICE_NO_PLAN_RUN_STARTED} followed by the reason.
     *
     * @param organizationId organization of the ticket
     * @param agentUserId    the assigned agent, the author of the notice
     * @param ticketId       the ticket the agent was assigned to
     * @param assignerUserId the person who made the assignment
     * @param reason         why no plan run started, one of the NO_PLAN_RUN_REASON_* texts, with its link
     */
    public void notifyAssigner(UUID organizationId, UUID agentUserId, UUID ticketId, UUID assignerUserId,
                               String reason) {
        // Record which agent tells its assigner about which ticket, so a notice that never arrived can be traced.
        loggingService.info(LOG_PREFIX, LogLayer.HELPER, AgentRunTicketReporterLogConstant.NOTIFYING_ASSIGNER,
                ticketId, agentUserId);
        // The assigner expected a plan run, so the notice says that none started and why.
        String noPlanRunStarted = String.format(AgentRunConstant.NOTICE_NO_PLAN_RUN_STARTED, reason);
        // Ask Kazan to post the notice for the assigner after the commit.
        agentHelper.requestTicketNotice(organizationId, agentUserId, ticketId, noPlanRunStarted,
                AgentRunConstant.NOTICE_LABEL_ASSIGNED_BY, Set.of(assignerUserId));
        // Record who is told.
        loggingService.info(LOG_PREFIX, LogLayer.HELPER, AgentRunTicketReporterLogConstant.ASSIGNER_NOTIFIED,
                ticketId, agentUserId, assignerUserId);
    }

    /**
     * Reports a run that ended without its result: the ticket goes back to TODO and the comment names what
     * happened, and the owner is told the same in a notice, because the owner must take over. The
     * assignment stays. An agent that left the organization still moves the ticket back, so the ticket does
     * not stay in progress, but writes no comment and tells nobody. A run whose ticket was deleted asks for
     * nothing, and the agent is not read for it. The end log records whether the agent signed the comment, and a
     * deleted ticket shows there without an id.
     *
     * @param organizationId organization of the run
     * @param agentUserId    the agent
     * @param ticketId       the ticket, nullable once it was deleted
     * @param text           the comment
     */
    public void reportEnd(UUID organizationId, UUID agentUserId, UUID ticketId, String text) {
        // Record which agent's run end is reported on which ticket, so a ticket left in progress can be traced.
        loggingService.info(LOG_PREFIX, LogLayer.HELPER, AgentRunTicketReporterLogConstant.REPORTING_RUN_END,
                ticketId, agentUserId);
        // Only an agent still in the organization may sign the comment; for a deleted ticket the agent is not read.
        boolean agentSignsTheComment = isAgentStillAllowedToComment(organizationId, agentUserId, ticketId);
        // The ticket goes back to TODO so it does not stay in progress; a deleted ticket has nothing to move.
        requestTheMoveBackToTodo(organizationId, agentUserId, ticketId, text, agentSignsTheComment);
        // The owner must take the ticket over, so the agent tells the owner too; a gone agent tells nobody.
        notifyOwner(organizationId, agentUserId, ticketId, text);
        // Record the outcome, so a comment that is missing because the agent left or the ticket is gone is explained.
        loggingService.info(LOG_PREFIX, LogLayer.HELPER, AgentRunTicketReporterLogConstant.RUN_END_REPORTED,
                ticketId, agentUserId, agentSignsTheComment);
    }

    /**
     * The absolute link of the Kaya page with the ticket's agent runs, where a person starts a new plan run.
     *
     * @param boardId  the ticket's board
     * @param ticketId the ticket
     * @return the page's URL under the web app's origin
     */
    public String ticketRunsUrl(UUID boardId, UUID ticketId) {
        String webUrl = deliveryProposalProperties.webUrl();
        String origin = webUrl.endsWith(AgentRunConstant.URL_PATH_SEPARATOR)
                ? webUrl.substring(0, webUrl.length() - AgentRunConstant.URL_PATH_SEPARATOR.length())
                : webUrl;
        return origin + String.format(AgentRunConstant.TICKET_RUNS_PAGE_PATH, boardId, ticketId);
    }

    /**
     * Whether the agent may sign the comment at a run's end: only while the organization still has the agent,
     * and never for a deleted ticket, for which the agent is not read.
     */
    private boolean isAgentStillAllowedToComment(UUID organizationId, UUID agentUserId, UUID ticketId) {
        // A deleted ticket gets no comment, so the agent is not read for it.
        if (ticketId == null) {
            return false;
        }
        // An agent that left the organization may no longer write on its tickets.
        return userQueryService.findAgent(organizationId, agentUserId).isPresent();
    }

    /**
     * Asks the ticket app, in one request, to move the ticket back to TODO from the stages a failed run resets,
     * with the comment when the agent signs it; an agent that left the organization moves the ticket without a
     * comment. A run whose ticket was deleted asks for nothing.
     */
    private void requestTheMoveBackToTodo(UUID organizationId, UUID agentUserId, UUID ticketId, String text,
                                          boolean agentSignsTheComment) {
        // A deleted ticket has nothing to move back, so nothing is asked.
        if (ticketId == null) {
            return;
        }
        String comment = null;
        // The comment goes with the move only when the agent signs it; the move back happens either way.
        if (agentSignsTheComment) {
            comment = text;
        }
        applicationEventPublisher.publishEvent(new AgentTicketUpdateRequestedEvent(organizationId, ticketId,
                agentUserId, comment, AgentTicketStage.TODO, AgentRunConstant.STATUSES_RESET_ON_FAILURE));
    }

    /**
     * The people who may decide an agent's plan: the active ADMIN and OWNER members who are people and may
     * open Kaya. Nobody for a deleted ticket.
     */
    private Set<UUID> findDecidersToTell(UUID organizationId, UUID ticketId) {
        // A deleted ticket has no key to name, so nobody is told about it.
        if (ticketId == null) {
            return Set.of();
        }
        Set<UUID> adminsAndOwners = organizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId,
                Set.of(OrganizationMemberRole.ADMIN, OrganizationMemberRole.OWNER));
        return appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAYA, adminsAndOwners);
    }

    private boolean isAgentOf(UUID organizationId, UUID agentUserId, UUID ticketId) {
        if (userQueryService.findAgent(organizationId, agentUserId).isPresent()) {
            return true;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.HELPER,
                AgentRunTicketReporterLogConstant.COMMENT_SKIPPED_AGENT_GONE, ticketId, agentUserId);
        return false;
    }
}
