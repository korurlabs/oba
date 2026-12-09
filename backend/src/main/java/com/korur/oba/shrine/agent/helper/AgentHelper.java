package com.korur.oba.shrine.agent.helper;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.token.entity.ApiToken;
import com.korur.oba.shrine.access.dto.response.AppGrantResponse;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.enums.AppGrantTargetType;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.constant.helper.AgentHelperLogConstant;
import com.korur.oba.shrine.agent.enums.AgentWorkPhase;
import com.korur.oba.shrine.agent.event.AgentTicketNoticeRequestedEvent;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Reads and describes what belongs to an agent for the agent services: its USER grants, the values an
 * audit entry records and whether a write failed on the agent name index. It also asks for a notice from an
 * agent about a ticket on which people must act, naming the agent's owner or the people a caller names.
 *
 * Audit values carry ids, enum values and the token prefix, never the agent name, a token or a secret.
 */
@Component
@RequiredArgsConstructor
public class AgentHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentHelper.class);

    private final AppAccessQueryService appAccessQueryService;
    private final AuditLogMapper auditLogMapper;
    private final AuditService auditService;
    private final UserQueryService userQueryService;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final LoggingService loggingService;

    /**
     * Tells whether a failed write hit the unique index of agent names in an organization. A parallel
     * request can take a name after the service checked it, so the index is the last guard; any other
     * integrity failure is not a name conflict.
     *
     * @param exception the failure of the write
     * @return true when the violated constraint is the agent name index
     */
    public static boolean isNameConflict(DataIntegrityViolationException exception) {
        Throwable cause = exception;
        while (cause != null) {
            if (cause instanceof ConstraintViolationException violation) {
                return AgentConstant.AGENT_NAME_UNIQUE_INDEX.equalsIgnoreCase(violation.getConstraintName());
            }
            cause = cause.getCause();
        }
        return false;
    }

    /**
     * Reads the agent's own grants. Grants to everyone or to a group are left out, because the agent's
     * apps are the ones granted to it alone.
     *
     * @param actor          the user who calls
     * @param organizationId the organization of the agent
     * @param agentId        the agent user
     * @return the agent's USER grants by grant id
     */
    public Map<UUID, App> userGrants(User actor, UUID organizationId, UUID agentId) {
        Map<UUID, App> grants = new HashMap<>();
        for (AppGrantResponse grant : appAccessQueryService.listGrants(actor, organizationId)) {
            if (grant.targetType() == AppGrantTargetType.USER && agentId.equals(grant.userId())) {
                grants.put(grant.id(), grant.app());
            }
        }
        return grants;
    }

    /**
     * Describes the role, owner and apps of an agent for an audit entry.
     *
     * @param agent the agent user
     * @param apps  the agent's apps
     * @return the role, the owner's user id when the agent has one, and the app names in name order, in a
     *         map the caller may extend
     */
    public Map<String, Object> describe(User agent, Collection<App> apps) {
        Map<String, Object> values = new HashMap<>();
        values.put(AgentConstant.FIELD_ROLE, agent.getAgentDetail().getRole().name());
        UUID ownerUserId = agent.getAgentDetail().getOwnerUserId();
        if (ownerUserId != null) {
            values.put(AgentConstant.FIELD_OWNER_USER_ID, ownerUserId.toString());
        }
        List<String> appNames = new ArrayList<>();
        for (App app : apps) {
            appNames.add(app.name());
        }
        Collections.sort(appNames);
        values.put(AgentConstant.FIELD_APPS, List.copyOf(appNames));
        return values;
    }

    /**
     * Describes an agent token for an audit entry, without its secret part.
     *
     * @param token the token
     * @return the token id, prefix and expiry, in a map the caller may extend
     */
    public Map<String, Object> tokenDetails(ApiToken token) {
        Map<String, Object> details = new HashMap<>();
        details.put(AgentConstant.FIELD_TOKEN_ID, token.getId().toString());
        details.put(AgentConstant.FIELD_TOKEN_PREFIX, token.getTokenPrefix());
        details.put(AgentConstant.FIELD_EXPIRES_AT, token.getExpiresAt().toString());
        return details;
    }

    /**
     * Writes an audit entry of a change to an agent.
     *
     * @param organizationId the organization of the agent
     * @param actor          the user who made the change
     * @param action         the audit action, one of the actions in {@link AgentConstant}
     * @param agentId        the agent user
     * @param oldValues      the values before the change, or null
     * @param newValues      the values after the change, or null
     */
    public void audit(UUID organizationId, User actor, String action, UUID agentId,
            Map<String, Object> oldValues, Map<String, Object> newValues) {
        auditService.log(auditLogMapper.toRequest(organizationId, actor.getId(), action,
                AgentConstant.AUDIT_ENTITY_TYPE, agentId, oldValues, newValues));
    }

    /**
     * Tells the agent's owner about a ticket in a notice from the agent, because the owner answers for the
     * agent's work and so is the person who must act on it; the notice names the owner after the label
     * {@link AgentConstant#NOTICE_LABEL_OWNER}. The agent is read through {@link UserQueryService#findAgent}, so
     * only an agent of this organization counts. The notice is asked for with an
     * {@link AgentTicketNoticeRequestedEvent}, which Kazan posts once the caller's transaction commits, so a
     * change that rolls back tells nobody. A deleted ticket, an agent that left the organization or an agent
     * without an owner tells nobody.
     *
     * @param organizationId the organization of the agent and the ticket
     * @param agentUserId    the agent, the author of the notice
     * @param ticketId       the ticket the notice is about, nullable once it was deleted
     * @param phase          where the agent's work on the ticket stands now, which the ticket's line on the
     *                       agent's daily update card shows
     * @param text           what the owner must know, with the link to act on
     * @return the owner who is told, or an empty set when nobody is
     */
    public Set<UUID> notifyOwnerAboutTicket(UUID organizationId, UUID agentUserId, UUID ticketId,
                                            AgentWorkPhase phase, String text) {
        // The owner answers for the agent's work, so the owner is the one person who must act.
        Set<UUID> ownerToTell = findOwnerToTell(organizationId, agentUserId, ticketId);
        // Ask Kazan to post the notice after the commit, naming the owner; with nobody to tell, nothing is asked.
        requestTicketNotice(organizationId, agentUserId, ticketId, phase, text, AgentConstant.NOTICE_LABEL_OWNER,
                ownerToTell);
        return ownerToTell;
    }

    /**
     * Asks for a notice from the agent about a ticket that mentions each recipient, with an
     * {@link AgentTicketNoticeRequestedEvent}. Kazan posts it in the organization's Updates channel once the
     * caller's transaction commits, so a change that rolls back tells nobody. This is the one place that asks
     * for an agent's notice: {@link #notifyOwnerAboutTicket} uses it for the owner, and other callers name the
     * people who must act, such as those who decide a plan. With nobody to tell, nothing is asked.
     *
     * @param organizationId the organization of the agent and the ticket
     * @param agentUserId    the agent, the author of the notice
     * @param ticketId       the ticket the notice is about, nullable once it was deleted
     * @param phase          where the agent's work on the ticket stands now; the notice carries it, because Kazan
     *                       may handle the notice before the phase change and must then show the phase on the
     *                       agent's daily update card itself
     * @param text           what the recipients must know, with the link to act on
     * @param recipientLabel why the recipients are named, such as "Reviewer"; it leads the line that mentions them
     * @param recipients     the people to tell, empty when nobody is
     */
    public void requestTicketNotice(UUID organizationId, UUID agentUserId, UUID ticketId, AgentWorkPhase phase,
                                    String text, String recipientLabel, Set<UUID> recipients) {
        // Record which agent asks for a notice about which ticket, so a notice that never arrived can be traced.
        loggingService.info(LOG_PREFIX, LogLayer.HELPER, AgentHelperLogConstant.TICKET_NOTICE_REQUESTING,
                ticketId, agentUserId);
        // Ask Kazan to post the notice for the recipients after the commit; nobody to tell needs no notice.
        publishNoticeToTheRecipients(organizationId, agentUserId, ticketId, phase, text, recipientLabel, recipients);
        // Record who is told, so a notice asked for nobody shows as an empty list.
        loggingService.info(LOG_PREFIX, LogLayer.HELPER, AgentHelperLogConstant.TICKET_NOTICE_REQUESTED,
                ticketId, agentUserId, recipients);
    }

    /**
     * Finds the owner of an agent of the organization, the one person who answers for the agent's work and so
     * must act when it waits. The agent is read through {@link UserQueryService#findAgent}, so only an agent of
     * this organization counts. An agent that left the organization, or whose owner was removed, has nobody.
     *
     * @param organizationId the organization of the agent
     * @param agentUserId    the agent
     * @return the owner, or an empty set when the agent has none in this organization
     */
    public Set<UUID> findOwnerOfAgent(UUID organizationId, UUID agentUserId) {
        // Only an agent of this organization counts, so the agent is read in this organization.
        User agent = userQueryService.findAgent(organizationId, agentUserId).orElse(null);
        // The owner answers for the agent's work; an agent that is gone or lost its owner leaves nobody.
        return selectTheAgentsOwner(agent);
    }

    /**
     * The owner of an agent of the organization, as the one person to tell; nobody for a deleted ticket, and
     * otherwise the owner {@link #findOwnerOfAgent} finds.
     */
    private Set<UUID> findOwnerToTell(UUID organizationId, UUID agentUserId, UUID ticketId) {
        // A deleted ticket has no key to name, so nobody is told about it and the agent is not read.
        if (ticketId == null) {
            return Set.of();
        }
        return findOwnerOfAgent(organizationId, agentUserId);
    }

    /**
     * The owner of the agent read in the organization; nobody for an agent that is not, or no longer, one of the
     * organization's, or whose owner was removed.
     */
    private Set<UUID> selectTheAgentsOwner(User agent) {
        // An agent that is not, or no longer, one of this organization's has no owner here.
        if (agent == null) {
            return Set.of();
        }
        UUID ownerUserId = agent.getAgentDetail().getOwnerUserId();
        // An agent whose owner was removed has nobody.
        if (ownerUserId == null) {
            return Set.of();
        }
        return Set.of(ownerUserId);
    }

    /**
     * Publishes the {@link AgentTicketNoticeRequestedEvent} for the recipients, only when there is somebody to
     * tell.
     */
    private void publishNoticeToTheRecipients(UUID organizationId, UUID agentUserId, UUID ticketId,
                                              AgentWorkPhase phase, String text, String recipientLabel,
                                              Set<UUID> recipients) {
        // Nobody to tell needs no notice, so no event is published.
        if (recipients.isEmpty()) {
            return;
        }
        applicationEventPublisher.publishEvent(new AgentTicketNoticeRequestedEvent(organizationId, ticketId,
                agentUserId, phase, text, recipientLabel, recipients));
    }
}
