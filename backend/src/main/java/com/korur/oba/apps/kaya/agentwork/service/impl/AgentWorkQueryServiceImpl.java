package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.service.AgentWorkServiceLogConstant;
import com.korur.oba.apps.kaya.agentwork.dto.AgentPlanVersionView;
import com.korur.oba.apps.kaya.agentwork.dto.AgentRunSession;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentRunQueryRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPlanResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPullRequestResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunListResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunQueueResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentWorkResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.helper.AgentPlanReader;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunSessionLinker;
import com.korur.oba.apps.kaya.agentwork.helper.RunAgentReader;
import com.korur.oba.apps.kaya.agentwork.mapper.AgentRunMapper;
import com.korur.oba.apps.kaya.agentwork.properties.AgentPullRequestProperties;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunQueryService;
import com.korur.oba.apps.kaya.agentwork.service.AgentWorkQueryService;
import com.korur.oba.apps.kaya.agentwork.specification.AgentRunSpecification;
import com.korur.oba.apps.kaya.agentwork.validator.AgentRunValidator;
import com.korur.oba.apps.kaya.identity.helper.UserAccessHelper;
import com.korur.oba.apps.kaya.plan.dto.response.PlanFeedbackResponse;
import com.korur.oba.apps.kaya.session.dto.internal.SessionReaderInternal;
import com.korur.oba.apps.kaya.session.service.SessionQueryService;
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
 * Implementation of the read behind the ticket's runs in Kaya.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AgentWorkQueryServiceImpl implements AgentWorkQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentWorkQueryServiceImpl.class);

    private final AgentRunRepository agentRunRepository;
    private final AgentPlanReader agentPlanReader;
    private final AgentPullRequestRepository agentPullRequestRepository;
    private final AgentPullRequestProperties agentPullRequestProperties;
    private final AgentRunQueryService agentRunQueryService;
    private final AgentRunMapper agentRunMapper;
    private final AgentTicketReader agentTicketReader;
    private final AgentRunValidator agentRunValidator;
    private final UserAccessHelper userAccessHelper;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final UserQueryService userQueryService;
    private final LoggingService loggingService;
    private final AgentRunSessionLinker agentRunSessionLinker;
    private final RunAgentReader runAgentReader;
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
        // The Kaya session that recorded each run, and whether the run waits there for a person.
        Map<UUID, AgentRunSession> sessions = agentRunSessionLinker.sessionsOf(organizationId, runs);
        // The name of each run's agent, read once for all runs.
        Map<UUID, String> agentNames = runAgentReader.agentNamesOf(organizationId, runs);
        // Whose sessions the caller may read: the owner of one of the ticket's agents reads this page, but not
        // the sessions of the ticket's other agents.
        SessionReaderInternal reader = sessionQueryService.getReader(user, organizationId);
        // Each run as the page shows it, with its agent's name and, where the caller may read it, its Kaya session.
        List<AgentRunResponse> runResponses = mapRuns(reader, runs, agentNames, sessions);
        // The ticket's plan versions, newest first, each with its decision.
        List<AgentPlanResponse> plans = mapPlans(organizationId, ticketId, runs);
        // The open pull request of the ticket's runs, else the newest one.
        AgentPullRequest pullRequest = findPullRequest(organizationId, ticketId).orElse(null);
        // Only a person who is an ADMIN or OWNER may approve a plan or request changes.
        boolean callerCanDecide = canDecide(user, organizationId);
        // The tickets the queued builds are held for, because they change the same files.
        Set<UUID> ticketsHeldFor = selectTicketsWaitedFor(runs);
        // Those tickets, read in one query so the queue can name them by key.
        Map<UUID, AgentTicketView> ticketsWaitedFor = agentTicketReader.findAllByIds(organizationId, ticketsHeldFor);
        // The ticket's queued run, the one whose wait the page explains.
        AgentRun queuedRun = selectQueuedRun(runs);
        // Why the ticket's queued run has not started yet, so a person sees what it waits on.
        AgentRunQueueResponse queue = buildQueue(queuedRun, ticketsWaitedFor);
        // The pull request with how many of its pushes were used, so a person sees how close it is to the limit.
        AgentPullRequestResponse pullRequestResponse = buildPullRequest(pullRequest);
        // Record what came back, to explain a page that looks too short.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentWorkServiceLogConstant.AGENT_WORK_READ,
                ticketId, runResponses.size(), plans.size());
        return new AgentWorkResponse(runResponses, plans, pullRequestResponse, callerCanDecide,
                startableAgents(user, organizationId, assignedAgentIds, callerCanDecide), queue, ticket.key(),
                ticket.title(), ticket.stage());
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

        // The agents, tickets, sessions and pull requests of the whole page come in a few queries instead
        // of a few per run.
        List<AgentRun> content = runs.getContent();
        Set<UUID> ticketIds = content.stream().map(AgentRun::getTicketId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, String> agentNames = runAgentReader.agentNamesOf(organizationId, content);
        // The tickets the page's queued builds are held for are read with the runs' own tickets, in one query.
        Set<UUID> ticketsToName = selectTicketsWaitedFor(content);
        ticketsToName.addAll(ticketIds);
        Map<UUID, AgentTicketView> ticketsById = agentTicketReader.findAllByIds(organizationId, ticketsToName);
        Map<UUID, AgentRunSession> sessions = agentRunSessionLinker.sessionsOf(organizationId, content);
        Map<UUID, List<AgentPullRequest>> pullRequestsByTicket = ticketIds.isEmpty() ? Map.of()
                : agentPullRequestRepository.findAllByTicketIdIn(ticketIds).stream()
                        .collect(Collectors.groupingBy(AgentPullRequest::getTicketId));
        return runs.map((AgentRun run) -> {
            // A run whose ticket row was removed has no ticket id; the immutable maps refuse a null key.
            UUID ticketId = run.getTicketId();
            AgentTicketView ticket = ticketId == null ? null : ticketsById.get(ticketId);
            List<AgentPullRequest> ticketPullRequests = ticketId == null ? List.of()
                    : pullRequestsByTicket.getOrDefault(ticketId, List.of());
            return agentRunMapper.toListResponse(run, agentNames.get(run.getAgentUserId()), ticket,
                    sessions.get(run.getId()), selectPullRequestTheRunOpened(run, ticketPullRequests),
                    buildQueue(run, ticketsById));
        });
    }

    /**
     * Maps the ticket's runs for the caller. A run of an agent whose sessions the caller may not read is mapped
     * without its Kaya session, waiting state, session URL and failure detail, since each of those opens,
     * describes or was written by that agent's session.
     *
     * @param reader     whose sessions the caller may read
     * @param runs       the ticket's runs, newest first
     * @param agentNames the display name of each run's agent
     * @param sessions   the Kaya session that recorded each run, by run id
     * @return the runs in the same order
     */
    private List<AgentRunResponse> mapRuns(SessionReaderInternal reader, List<AgentRun> runs,
            Map<UUID, String> agentNames, Map<UUID, AgentRunSession> sessions) {
        List<AgentRunResponse> responses = new ArrayList<>();
        for (AgentRun run : runs) {
            String agentName = agentNames.get(run.getAgentUserId());
            if (reader.canRead(run.getAgentUserId())) {
                responses.add(agentRunMapper.toResponse(run, agentName, sessions.get(run.getId())));
            } else {
                loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentWorkServiceLogConstant.RUN_SESSION_HIDDEN,
                        run.getId(), run.getAgentUserId());
                responses.add(agentRunMapper.toNextResponse(run, agentName, null));
            }
        }
        return responses;
    }

    /**
     * Picks the ticket's QUEUED run, the one whose queue the page explains; a ticket has at most one open run.
     *
     * @return the newest QUEUED run, or null when none is queued
     */
    private AgentRun selectQueuedRun(List<AgentRun> runs) {
        // The runs come newest first, so the first QUEUED one is the newest.
        for (AgentRun run : runs) {
            if (run.getState() == AgentRunState.QUEUED) {
                return run;
            }
        }
        return null;
    }

    /**
     * Picks the tickets the queued builds among the runs are held for, because both change the same files.
     *
     * @return the tickets waited for; a new set the caller may add to, empty when no queued build is held
     */
    private Set<UUID> selectTicketsWaitedFor(List<AgentRun> runs) {
        Set<UUID> ticketsWaitedFor = new HashSet<>();
        // Only a QUEUED run is held, and only a run held for a ticket names one.
        for (AgentRun run : runs) {
            if (run.getState() == AgentRunState.QUEUED && run.getWaitingForTicketId() != null) {
                ticketsWaitedFor.add(run.getWaitingForTicketId());
            }
        }
        return ticketsWaitedFor;
    }

    /**
     * Builds why a run has not started yet, naming by key the ticket a build is held for.
     *
     * @param run              the run, or null when the ticket has no queued run
     * @param ticketsWaitedFor the tickets queued builds are held for, by id
     * @return the queue of a QUEUED run; null for any other run, which no longer waits to start
     */
    private AgentRunQueueResponse buildQueue(AgentRun run, Map<UUID, AgentTicketView> ticketsWaitedFor) {
        // Only a QUEUED run waits to start, so only it has a queue to explain.
        if (run == null || run.getState() != AgentRunState.QUEUED) {
            return null;
        }
        AgentTicketView waitingForTicket = null;
        // A build held for no ticket names none; the immutable empty map refuses a null key.
        if (run.getWaitingForTicketId() != null) {
            waitingForTicket = ticketsWaitedFor.get(run.getWaitingForTicketId());
        }
        return agentRunMapper.toQueueResponse(run, waitingForTicket);
    }

    /**
     * Builds the pull request the page shows, with the pushes it may get as configured in
     * {@link AgentPullRequestProperties}.
     *
     * @return the pull request, or null when no run of the ticket opened one
     */
    private AgentPullRequestResponse buildPullRequest(AgentPullRequest pullRequest) {
        // A ticket whose runs opened no pull request shows none.
        if (pullRequest == null) {
            return null;
        }
        return agentRunMapper.toPullRequestResponse(pullRequest, agentPullRequestProperties.getMaxFixRuns());
    }

    /**
     * Picks the pull request a run opened from its ticket's pull requests, so its row in the runs list shows that
     * pull request's URL, number, state and check verdict together. A pull request is linked to the run that
     * opened it by {@link AgentPullRequest#getAgentRunId()}. A plan run opens none, and a build run that opened
     * none has none.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param run                the run of the row
     * @param ticketPullRequests the pull requests of the run's ticket, read for the whole page at once
     * @return the pull request the run opened, or null when it opened none
     */
    private static AgentPullRequest selectPullRequestTheRunOpened(AgentRun run,
            List<AgentPullRequest> ticketPullRequests) {
        // A ticket can hold the pull requests of several runs, and only the one this run opened belongs on its row.
        for (AgentPullRequest pullRequest : ticketPullRequests) {
            if (run.getId().equals(pullRequest.getAgentRunId())) {
                return pullRequest;
            }
        }
        return null;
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
     * The ticket's agents the caller may start, by the rule a start checks: only a person starts a run, an
     * ADMIN or OWNER of the organization starts any agent assigned to the ticket, and anyone else only the
     * assigned agents they own now. An agent that only has a run on the ticket is left out, since a start
     * needs an assigned agent, and so is an id that is no agent of the organization. Kaya shows the
     * organization's agent list to an ADMIN or OWNER only, so this is how an owning MEMBER finds the agent.
     *
     * @param callerIsAdmin whether the caller is a person who is an ADMIN or OWNER of the organization
     * @return the agents ordered by name, ignoring case; empty for an agent caller
     */
    private List<AgentRef> startableAgents(User user, UUID organizationId, List<UUID> assignedAgentIds,
                                           boolean callerIsAdmin) {
        if (AgentValidator.isAgent(user)) {
            return List.of();
        }
        List<AgentRef> startable = new ArrayList<>(assignedAgentIds.size());
        for (UUID agentUserId : assignedAgentIds) {
            userQueryService.findAgent(organizationId, agentUserId)
                    .filter((User agent) -> callerIsAdmin || UserAccessHelper.ownsAgent(user, agent))
                    .map(agentRunMapper::toAgentRef)
                    .ifPresent(startable::add);
        }
        startable.sort(Comparator.comparing(AgentRef::name, String.CASE_INSENSITIVE_ORDER));
        return startable;
    }

    /**
     * Maps the ticket's plan versions, newest first, each with its decider, the ticket text its plan run
     * read and whether the ticket changed since.
     */
    private List<AgentPlanResponse> mapPlans(UUID organizationId, UUID ticketId, List<AgentRun> runs) {
        List<AgentPlanVersionView> plans = new ArrayList<>(agentPlanReader.listOfTicket(ticketId));
        Collections.reverse(plans);
        if (plans.isEmpty()) {
            return List.of();
        }
        Map<UUID, AgentRun> runsById = new HashMap<>();
        for (AgentRun run : runs) {
            runsById.put(run.getId(), run);
        }
        Map<UUID, User> decidersById = findDeciders(plans);
        List<AgentPlanResponse> responses = new ArrayList<>(plans.size());
        for (AgentPlanVersionView plan : plans) {
            boolean ticketChanged = agentRunQueryService.isTicketChangedSincePlan(organizationId, plan.row().getId());
            User decider = plan.decision() == null ? null : decidersById.get(plan.decision().reviewer().id());
            responses.add(agentRunMapper.toPlanResponse(plan, decider, runsById.get(plan.row().getRunId()),
                    ticketChanged));
        }
        return responses;
    }

    private Map<UUID, User> findDeciders(List<AgentPlanVersionView> plans) {
        List<UUID> deciderIds = plans.stream()
                .map(AgentPlanVersionView::decision)
                .filter(Objects::nonNull)
                .map((PlanFeedbackResponse decision) -> decision.reviewer().id())
                .distinct()
                .toList();
        Map<UUID, User> decidersById = new HashMap<>();
        if (deciderIds.isEmpty()) {
            return decidersById;
        }
        for (User decider : userQueryService.getUserEntitiesByIds(deciderIds)) {
            decidersById.put(decider.getId(), decider);
        }
        return decidersById;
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
     * Tells whether the caller may approve a plan or request changes, by the checks the Kaya plan feedback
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
