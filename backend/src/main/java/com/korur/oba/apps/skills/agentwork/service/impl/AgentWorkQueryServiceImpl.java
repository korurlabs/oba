package com.korur.oba.apps.skills.agentwork.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.service.AgentWorkServiceLogConstant;
import com.korur.oba.apps.skills.agentwork.dto.AgentPlanVersionView;
import com.korur.oba.apps.skills.agentwork.dto.request.AgentRunQueryRequest;
import com.korur.oba.apps.skills.agentwork.dto.response.AgentRunListResponse;
import com.korur.oba.apps.skills.agentwork.dto.response.AgentWorkResponse;
import com.korur.oba.apps.skills.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.skills.agentwork.entity.AgentRun;
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.skills.agentwork.helper.AgentPlanReader;
import com.korur.oba.apps.skills.agentwork.mapper.AgentRunMapper;
import com.korur.oba.apps.skills.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.skills.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.skills.agentwork.service.AgentWorkQueryService;
import com.korur.oba.apps.skills.agentwork.specification.AgentRunSpecification;
import com.korur.oba.apps.skills.agentwork.validator.AgentRunValidator;
import com.korur.oba.apps.skills.identity.helper.UserAccessHelper;
import com.korur.oba.apps.skills.session.dto.internal.SessionReaderInternal;
import com.korur.oba.apps.skills.session.service.SessionQueryService;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Implementation of the read behind the ticket's runs in Skills.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AgentWorkQueryServiceImpl implements AgentWorkQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentWorkQueryServiceImpl.class);

    private final AgentRunRepository agentRunRepository;
    private final AgentPlanReader agentPlanReader;
    private final AgentPullRequestRepository agentPullRequestRepository;
    private final AgentRunMapper agentRunMapper;
    private final AgentTicketReader agentTicketReader;
    private final AgentRunValidator agentRunValidator;
    private final UserAccessHelper userAccessHelper;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final UserQueryService userQueryService;
    private final LoggingService loggingService;
    private final SessionQueryService sessionQueryService;
    private final SortResolver sortResolver;

    @Override
    public AgentWorkResponse getAgentWork(User user, UUID organizationId, UUID boardId, UUID ticketId) {
        // Record which ticket's agent work is asked for, so a surprising answer can be traced to its request.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentWorkServiceLogConstant.READING_AGENT_WORK,
                ticketId, boardId, organizationId);
        // Only a live ticket on the board the request names is read; its view also gives the key, title and status
        // the page shows.
        AgentTicketView ticket = agentRunValidator.ensureTicketOnBoard(
                agentTicketReader.findLiveOnBoard(organizationId, boardId, ticketId), boardId, ticketId);
        // The ticket's runs, newest first.
        List<AgentRun> runs = agentRunRepository.findAllByTicketIdOrderByCreatedAtDesc(ticketId);
        // The agents assigned to the ticket, whose owners may read its work and start them.
        List<UUID> assignedAgentIds = agentTicketReader.findAssignedAgentIds(organizationId, ticketId);
        // Only an ADMIN or OWNER, or the owner of one of the ticket's agents, reads the ticket's agent work.
        userAccessHelper.requireAdminOrAgentOwner(user, organizationId, agentsOf(assignedAgentIds, runs));
        // Whose sessions the caller may read: the owner of one of the ticket's agents reads this page, but not
        // the sessions of the ticket's other agents.
        SessionReaderInternal reader = sessionQueryService.getReader(user, organizationId);
        // The ticket's plan versions, newest first, each with its decision.
        List<AgentPlanVersionView> plans = agentPlanReader.listOfTicket(ticketId).reversed();
        // The open pull request of the ticket's runs, else the newest one.
        AgentPullRequest pullRequest = findPullRequest(organizationId, ticketId).orElse(null);
        // Only a person who is an ADMIN or OWNER may approve a plan or request changes.
        boolean callerCanDecide = canDecide(user, organizationId);
        // The ticket's agents the caller may start, so a person who may not list the organization's agents can
        // still pick their own.
        List<User> startableAgents = findStartableAgents(user, organizationId, assignedAgentIds, callerCanDecide);
        // The page as the caller may see it; the mapper reads the agents' names, sessions and deciders itself.
        AgentWorkResponse agentWork = agentRunMapper.toWorkResponse(ticket, runs, plans, pullRequest, reader,
                callerCanDecide, startableAgents);
        // Record what came back, to explain a page that looks too short.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentWorkServiceLogConstant.AGENT_WORK_READ,
                ticketId, agentWork.runs().size(), agentWork.plans().size());
        return agentWork;
    }

    @Override
    public Page<AgentRunListResponse> listRuns(User user, UUID organizationId, AgentRunQueryRequest request) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentWorkServiceLogConstant.LISTING_RUNS,
                organizationId, request);
        // The same ADMIN or OWNER check that lets a person decide on any agent's plan.
        boolean readsEveryRun = canDecide(user, organizationId);
        Set<UUID> ownedAgentIds = readsEveryRun ? Set.of() : userAccessHelper.findOwnedAgentIds(user, organizationId);
        if (!readsEveryRun && ownedAgentIds.isEmpty()) {
            // Neither an ADMIN or OWNER nor an agent's owner: refused with the 403 of the ADMIN check.
            userAccessHelper.requireAdmin(user, organizationId);
        }
        Pageable pageable = sortResolver.toPageable(request);
        Page<AgentRun> runs = agentRunRepository.findAll(
                AgentRunSpecification.readableBy(organizationId, readsEveryRun, ownedAgentIds)
                        .and(AgentRunSpecification.filterBy(request)), pageable);

        // The pull requests of the page's tickets, read in one query; the mapper reads the agents, tickets and
        // sessions of the page itself.
        List<AgentPullRequest> pullRequests = findPullRequestsOfTickets(runs.getContent());
        List<AgentRunListResponse> rows = agentRunMapper.toListResponses(runs.getContent(), pullRequests);
        return new PageImpl<>(rows, runs.getPageable(), runs.getTotalElements());
    }

    /**
     * Purpose:
     * Reads the pull requests of the tickets of a page of runs in one query, so each row of the runs list can show
     * the one its run opened.
     *
     * Bigger picture:
     * Pull requests are rows of this domain's own table, so the service reads them and hands them to
     * {@link AgentRunMapper#toListResponses}, which matches each to the run that opened it. Reading them for the
     * whole page at once keeps the list at one pull request query, however many rows it shows.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param runs the runs of the page
     * @return the pull requests of their tickets; empty when no run of the page names a ticket
     */
    private List<AgentPullRequest> findPullRequestsOfTickets(List<AgentRun> runs) {
        Set<UUID> ticketIds = new HashSet<>();
        // A run whose ticket row was removed has no ticket id, and so no pull request to show.
        for (AgentRun run : runs) {
            if (run.getTicketId() != null) {
                ticketIds.add(run.getTicketId());
            }
        }
        // Without tickets there is nothing to read, so no query runs.
        if (ticketIds.isEmpty()) {
            return List.of();
        }
        return agentPullRequestRepository.findAllByTicketIdIn(ticketIds);
    }

    /**
     * The agents whose owners read the ticket's work: those assigned to it, who may be started on it, and
     * those with a run on it, whose work stays theirs to read after they are unassigned.
     */
    private Set<UUID> agentsOf(List<UUID> assignedAgentIds, List<AgentRun> runs) {
        Set<UUID> agentUserIds = new LinkedHashSet<>(assignedAgentIds);
        for (AgentRun run : runs) {
            agentUserIds.add(run.getAgentUserId());
        }
        return agentUserIds;
    }

    /**
     * Purpose:
     * Finds the ticket's agents the caller may start, by the rule a start checks: only a person starts a run
     * through the ticket's runs page, an ADMIN or OWNER of the organization starts any agent assigned to the
     * ticket, and anyone else only the assigned agents they own now. An agent that only has a run on the ticket
     * is left out, since a start needs an assigned agent, and so is an id that is no agent of the organization.
     *
     * Bigger picture:
     * Skills shows the organization's agent list to an ADMIN or OWNER only, so this is how an owning MEMBER finds
     * the agent on the ticket's runs page. {@link AgentRunMapper#toWorkResponse} names and orders the agents.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-29
     * @param user             the caller
     * @param organizationId   the organization of the request
     * @param assignedAgentIds the agents assigned to the ticket
     * @param callerIsAdmin    whether the caller is a person who is an ADMIN or OWNER of the organization
     * @return the agents in the order they are assigned; empty for an agent caller
     */
    private List<User> findStartableAgents(User user, UUID organizationId, List<UUID> assignedAgentIds,
                                           boolean callerIsAdmin) {
        // Only a person starts a run through the ticket's runs page, so an agent may start none of the ticket's
        // agents there.
        if (AgentValidator.isAgent(user)) {
            return List.of();
        }
        List<User> startable = new ArrayList<>(assignedAgentIds.size());
        // Each assigned agent of the organization that the caller may start.
        for (UUID agentUserId : assignedAgentIds) {
            User agent = userQueryService.findAgent(organizationId, agentUserId).orElse(null);
            // An id that is no agent of the organization is not startable; an ADMIN or OWNER starts any agent,
            // anyone else only an agent they own now.
            if (agent != null && (callerIsAdmin || UserAccessHelper.ownsAgent(user, agent))) {
                startable.add(agent);
            }
        }
        return startable;
    }

    /**
     * Finds the pull request the runs page shows: the open one of the ticket's agent runs, else the newest, so
     * a merged or closed pull request stays visible after the work ended.
     */
    private Optional<AgentPullRequest> findPullRequest(UUID organizationId, UUID ticketId) {
        return agentPullRequestRepository.findFirstByTicketIdAndState(ticketId, AgentPullRequestState.OPEN)
                .or(() -> agentPullRequestRepository.findFirstByTicketIdOrderByCreatedAtDesc(ticketId))
                .filter((AgentPullRequest candidate) -> organizationId.equals(candidate.getOrganizationId()));
    }

    /**
     * Tells whether the caller may approve a plan or request changes, by the checks the Skills plan feedback
     * makes on an AGENT plan: a person, not an agent, who is an ADMIN or OWNER of the organization.
     */
    private boolean canDecide(User user, UUID organizationId) {
        if (AgentValidator.isAgent(user)) {
            return false;
        }
        return organizationMemberQueryService.findMember(organizationId, user.getId())
                .map(OrganizationMember::getRole)
                .filter((OrganizationMemberRole role) -> role.isAtLeast(OrganizationMemberRole.ADMIN))
                .isPresent();
    }
}
