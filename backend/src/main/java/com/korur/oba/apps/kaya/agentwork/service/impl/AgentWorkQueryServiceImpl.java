package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.dto.AgentPlanVersionView;
import com.korur.oba.apps.kaya.agentwork.dto.AgentRunSession;
import com.korur.oba.apps.kaya.agentwork.dto.embedded.AgentReviewComment;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentRunQueryRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPlanResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentReviewCommentResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunListResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentWorkResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.entity.AgentTicket;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.helper.AgentPlanReader;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunSessionLinker;
import com.korur.oba.apps.kaya.agentwork.helper.CountingReviewComments;
import com.korur.oba.apps.kaya.agentwork.helper.ReviewEventFilter;
import com.korur.oba.apps.kaya.agentwork.helper.RunAgentReader;
import com.korur.oba.apps.kaya.agentwork.mapper.AgentRunMapper;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunQueryService;
import com.korur.oba.apps.kaya.agentwork.service.AgentTicketQueryService;
import com.korur.oba.apps.kaya.agentwork.service.AgentWorkQueryService;
import com.korur.oba.apps.kaya.agentwork.specification.AgentRunSpecification;
import com.korur.oba.apps.kaya.agentwork.validator.AgentRunValidator;
import com.korur.oba.apps.kaya.identity.helper.UserAccessHelper;
import com.korur.oba.apps.kaya.plan.dto.response.PlanFeedbackResponse;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

import static com.korur.oba.apps.kaya.agentwork.constant.service.AgentWorkServiceLogConstant.*;

/**
 * Implementation of the read behind the ticket's runs in Kaya.
 *
 * The review is read on GitHub under no transaction, so no database connection waits on it; each lookup
 * in Kaya's own records runs in a transaction of its own. A GitHub failure empties only the review and
 * marks it unavailable: the runs, plans and pull request are Kaya's own records and stay readable, and
 * the review is never shown in part.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AgentWorkQueryServiceImpl implements AgentWorkQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentWorkQueryServiceImpl.class);

    private final AgentRunRepository agentRunRepository;
    private final AgentPlanReader agentPlanReader;
    private final AgentPullRequestRepository agentPullRequestRepository;
    private final AgentRunQueryService agentRunQueryService;
    private final AgentRunMapper agentRunMapper;
    private final CountingReviewComments countingReviewComments;
    private final ReviewEventFilter reviewEventFilter;
    private final AgentTicketQueryService agentTicketQueryService;
    private final AgentRunValidator agentRunValidator;
    private final UserAccessHelper userAccessHelper;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final UserQueryService userQueryService;
    private final GithubClient githubClient;
    private final LoggingService loggingService;
    private final AgentRunSessionLinker agentRunSessionLinker;
    private final RunAgentReader runAgentReader;

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public AgentWorkResponse getAgentWork(User user, UUID organizationId, UUID boardId, UUID ticketId) {
        agentTicketQueryService.findLiveOnBoard(organizationId, boardId, ticketId)
                .orElseThrow(() -> agentRunValidator.ticketNotInBoard(boardId, ticketId));
        List<AgentRun> runs = agentRunRepository.findAllByTicketIdOrderByCreatedAtDesc(ticketId);
        List<UUID> assignedAgentIds = agentTicketQueryService.findAssignedAgentIds(ticketId);
        userAccessHelper.requireAdminOrAgentOwner(user, organizationId, agentsOf(assignedAgentIds, runs));
        Map<UUID, AgentRunSession> sessions = agentRunSessionLinker.sessionsOf(organizationId, runs);
        Map<UUID, String> agentNames = runAgentReader.agentNamesOf(organizationId, runs);
        List<AgentRunResponse> runResponses = runs.stream()
                .map((AgentRun run) -> agentRunMapper.toResponse(run, agentNames.get(run.getAgentUserId()),
                        sessions.get(run.getId())))
                .toList();
        List<AgentPlanResponse> plans = mapPlans(organizationId, ticketId, runs);
        AgentPullRequest pullRequest = findPullRequest(organizationId, ticketId).orElse(null);
        ReviewRead review = readReview(organizationId, pullRequest);
        boolean callerCanDecide = canDecide(user, organizationId);
        return new AgentWorkResponse(runResponses, plans,
                pullRequest == null ? null : agentRunMapper.toPullRequestResponse(pullRequest), review.comments(),
                callerCanDecide, review.unavailable(),
                startableAgents(user, organizationId, assignedAgentIds, callerCanDecide));
    }

    @Override
    public Page<AgentRunListResponse> listRuns(User user, UUID organizationId, AgentRunQueryRequest request) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, LISTING_RUNS, organizationId, request);
        // The same ADMIN or OWNER check that lets a person decide on any agent's plan.
        boolean readsEveryRun = canDecide(user, organizationId);
        Set<UUID> ownedAgentIds = readsEveryRun ? Set.of() : userAccessHelper.findOwnedAgentIds(user, organizationId);
        if (!readsEveryRun && ownedAgentIds.isEmpty()) {
            // Neither an ADMIN or OWNER nor an agent's owner: refused with the 403 of the ADMIN check.
            userAccessHelper.requireAdmin(user, organizationId);
        }
        // A fixed order, with the id as tie-breaker, keeps pages stable and keeps arbitrary sortBy
        // values from reaching the query.
        Pageable pageable = PageRequest.of(request.getPage() - 1, request.getAmount(),
                Sort.by(Sort.Direction.DESC, AgentRunConstant.FIELD_CREATED_AT)
                        .and(Sort.by(Sort.Direction.DESC, CommonConstant.ID)));
        Page<AgentRun> runs = agentRunRepository.findAll(
                AgentRunSpecification.readableBy(organizationId, readsEveryRun, ownedAgentIds)
                        .and(AgentRunSpecification.filterBy(request)), pageable);

        // The agents, tickets, sessions and pull requests of the whole page come in a few queries instead
        // of a few per run.
        List<AgentRun> content = runs.getContent();
        Set<UUID> ticketIds = content.stream().map(AgentRun::getTicketId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<UUID, String> agentNames = runAgentReader.agentNamesOf(organizationId, content);
        Map<UUID, AgentTicket> ticketsById = agentTicketQueryService.findAllByIds(ticketIds);
        Map<UUID, AgentRunSession> sessions = agentRunSessionLinker.sessionsOf(organizationId, content);
        Map<UUID, List<AgentPullRequest>> pullRequestsByTicket = ticketIds.isEmpty() ? Map.of()
                : agentPullRequestRepository.findAllByTicketIdIn(ticketIds).stream()
                        .collect(Collectors.groupingBy(AgentPullRequest::getTicketId));
        return runs.map((AgentRun run) -> {
            // A run whose ticket row was removed has no ticket id; the immutable maps refuse a null key.
            UUID ticketId = run.getTicketId();
            AgentTicket ticket = ticketId == null ? null : ticketsById.get(ticketId);
            List<AgentPullRequest> ticketPullRequests = ticketId == null ? List.of()
                    : pullRequestsByTicket.getOrDefault(ticketId, List.of());
            return agentRunMapper.toListResponse(run, agentNames.get(run.getAgentUserId()), ticket,
                    sessions.get(run.getId()), pullRequestUrlOf(run, ticketPullRequests));
        });
    }

    /**
     * The pull request a run opened, or for a fix run the ticket's pull request it fixes: the newest one
     * opened before the run was queued, since a fix run is queued only for a pull request the ticket has. A
     * plan run opens none, and a build run that opened none has none.
     */
    private static String pullRequestUrlOf(AgentRun run, List<AgentPullRequest> ticketPullRequests) {
        for (AgentPullRequest pullRequest : ticketPullRequests) {
            if (run.getId().equals(pullRequest.getAgentRunId())) {
                return pullRequest.getUrl();
            }
        }
        if (run.getKind() != AgentRunKind.FIX && run.getKind() != AgentRunKind.CI_FIX) {
            return null;
        }
        return ticketPullRequests.stream()
                .filter((AgentPullRequest pullRequest) -> !pullRequest.getCreatedAt().isAfter(run.getCreatedAt()))
                .max(Comparator.comparing(AgentPullRequest::getCreatedAt))
                .map(AgentPullRequest::getUrl)
                .orElse(null);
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
     * Reads the review a person may still send, only while the pull request is open: a send needs an open
     * pull request, so a closed one has nothing to list.
     */
    private ReviewRead readReview(UUID organizationId, AgentPullRequest pullRequest) {
        if (pullRequest == null || pullRequest.getState() != AgentPullRequestState.OPEN) {
            return new ReviewRead(List.of(), false);
        }
        if (!githubClient.isEnabledFor(organizationId)) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, REVIEW_COMMENTS_GITHUB_NOT_CONFIGURED,
                    pullRequest.getId(), organizationId);
            return new ReviewRead(List.of(), true);
        }
        List<AgentReviewComment> comments;
        try {
            comments = countingReviewComments.read(pullRequest);
        } catch (RuntimeException e) {
            // rule-10-no-op -- reason: logged as an error with the failure attached and surfaced to the
            // reader as an unavailable review, so the empty list is never taken for a pull request without
            // review, while Kaya's own runs, plans and pull request stay readable.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, REVIEW_COMMENTS_UNREADABLE, e, pullRequest.getId(),
                    pullRequest.getRepositoryFullName(), pullRequest.getNumber());
            return new ReviewRead(List.of(), true);
        }
        return new ReviewRead(markAgentPossible(organizationId, pullRequest, comments), false);
    }

    /**
     * Marks each comment whose author owns an agent with a run on the pull request. Each author is looked
     * up once, however many comments they wrote.
     */
    private List<AgentReviewCommentResponse> markAgentPossible(UUID organizationId, AgentPullRequest pullRequest,
                                                               List<AgentReviewComment> comments) {
        if (comments.isEmpty()) {
            return List.of();
        }
        Set<UUID> owners = reviewEventFilter.agentOwnersOf(organizationId, pullRequest.getRepositoryFullName(),
                pullRequest.getNumber());
        Map<String, Boolean> agentPossibleByLogin = new HashMap<>();
        List<AgentReviewCommentResponse> responses = new ArrayList<>(comments.size());
        for (AgentReviewComment comment : comments) {
            boolean agentPossible = comment.authorLogin() != null && agentPossibleByLogin.computeIfAbsent(
                    comment.authorLogin(),
                    (String login) -> reviewEventFilter.isAgentPossible(organizationId, login, owners));
            responses.add(agentRunMapper.toReviewCommentResponse(comment, agentPossible));
        }
        return responses;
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

    /**
     * The review as read for the runs page.
     *
     * @param comments    the counting comments, oldest first; empty when unavailable
     * @param unavailable true when the pull request is open but the organization has no GitHub connection or
     *                    GitHub could not be read
     */
    private record ReviewRead(List<AgentReviewCommentResponse> comments, boolean unavailable) {
    }
}
