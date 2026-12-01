package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.dto.AgentPlanVersionView;
import com.korur.oba.apps.kaya.agentwork.dto.embedded.AgentReviewComment;
import com.korur.oba.apps.kaya.agentwork.dto.projection.AgentRunOfPullRequestProjection;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentCiFailureRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPlanVersionRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPullRequestRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunBriefResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentWorkflowRef;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.entity.AgentTicket;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.helper.AgentPlanReader;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunSessionLinker;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunTicketText;
import com.korur.oba.apps.kaya.agentwork.helper.AgentWorkflowReader;
import com.korur.oba.apps.kaya.agentwork.mapper.AgentRunMapper;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunQueryService;
import com.korur.oba.apps.kaya.agentwork.service.AgentTicketQueryService;
import com.korur.oba.apps.kaya.agentwork.validator.AgentRunValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Implementation of agent run read operations.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AgentRunQueryServiceImpl implements AgentRunQueryService {

    private final AgentRunRepository agentRunRepository;
    private final AgentTicketQueryService agentTicketQueryService;
    private final AgentPlanVersionRepository agentPlanVersionRepository;
    private final AgentPlanReader agentPlanReader;
    private final AgentPullRequestRepository agentPullRequestRepository;
    private final AgentWorkflowReader agentWorkflowReader;
    private final AgentRunMapper agentRunMapper;
    private final UserQueryService userQueryService;
    private final AgentRunValidator agentRunValidator;
    private final AgentRunSessionLinker agentRunSessionLinker;

    @Override
    public List<AgentRunOfPullRequestProjection> findRunsOfPullRequest(UUID organizationId,
                                                                       String repositoryFullName, int number) {
        return agentRunRepository.findRunsOfPullRequest(organizationId, repositoryFullName, number);
    }

    @Override
    public boolean isTicketChangedSincePlan(UUID organizationId, UUID planId) {
        AgentPlanVersion plan = agentPlanVersionRepository.findById(planId)
                .filter((AgentPlanVersion found) -> organizationId.equals(found.getOrganizationId()))
                .orElseThrow(() -> agentRunValidator.runNotFound(planId, organizationId));
        Optional<AgentTicket> ticket = plan.getTicketId() == null ? Optional.empty()
                : agentTicketQueryService.findLive(plan.getTicketId());
        if (ticket.isEmpty()) {
            return true;
        }
        String now = AgentRunTicketText.sha256(ticket.get().getTitle(), ticket.get().getDescription());
        return !now.equals(plan.getTicketSha256());
    }

    @Override
    public AgentRunState getStoredState(AgentRun run) {
        return agentRunRepository.findStateById(run.getId())
                .orElseThrow(() -> agentRunValidator.runNotFound(run.getId(), run.getOrganizationId()));
    }

    @Override
    public AgentRun getRunOfAgent(User agent, UUID runId) {
        UUID organizationId = organizationOf(agent);
        Optional<AgentRun> found = organizationId == null ? Optional.empty()
                : agentRunRepository.findByIdAndOrganizationId(runId, organizationId);
        AgentRun run = found.orElseThrow(() -> agentRunValidator.runNotFound(runId, organizationId));
        agentRunValidator.ensureRunOfCaller(run, agent.getId());
        return run;
    }

    @Override
    public Optional<AgentRunResponse> findNext(User agent) {
        UUID organizationId = organizationOf(agent);
        if (organizationId == null) {
            return Optional.empty();
        }
        // Only the caller's own runs are read, so the caller is the run's agent and needs no lookup.
        return agentRunRepository
                .findFirstByOrganizationIdAndAgentUserIdAndStateAndWaitingForTicketIdIsNullOrderByCreatedAtAsc(
                        organizationId, agent.getId(), AgentRunState.QUEUED)
                .map((AgentRun run) -> agentRunMapper.toResponse(run, agent,
                        agentRunSessionLinker.kayaSessionIdOf(run)));
    }

    /**
     * A plan run serves every earlier version of the ticket with its decision, so a replan answers the
     * rejection. A build or fix run serves the approved plan, its repository and the run's branch, and a
     * fix run also the open pull request and what to fix in it: a FIX run the review comments it was sent,
     * a CI fix run the workflow runs that failed when the head's verdict turned RED.
     *
     * Every run is served the pack workflow its start recorded, read within the run's organization, so a
     * newer pack version approved later never changes what a session already follows.
     */
    @Override
    public AgentRunBriefResponse getBrief(User agent, UUID runId) {
        AgentRun run = getRunOfAgent(agent, runId);
        AgentTicket ticket = agentTicketQueryService.findLive(run.getTicketId())
                .orElseThrow(() -> agentRunValidator.ticketClosed(run));
        AgentWorkflowRef workflow = run.getWorkflowId() == null ? null
                : agentWorkflowReader.getServed(run.getOrganizationId(), run.getWorkflowId(), run.getKind()).workflow();
        User owner = userQueryService.getUserEntityById(run.getAgentOwnerUserId());
        boolean planRun = run.getKind() == AgentRunKind.PLAN;
        boolean fixRun = run.getKind() == AgentRunKind.FIX || run.getKind() == AgentRunKind.CI_FIX;

        AgentPlanVersionView approvedPlan = planRun ? null : Optional.ofNullable(run.getPlanId())
                .flatMap(agentPlanReader::find)
                .orElseThrow(() -> agentRunValidator.planTextMissing(run));
        List<AgentPlanVersionRef> earlierPlans = planRun
                ? agentRunMapper.toPlanVersionRefs(agentPlanReader.listOfTicket(run.getTicketId()))
                : List.of();
        List<AgentReviewComment> reviewComments = run.getKind() == AgentRunKind.FIX && run.getReviewComments() != null
                ? run.getReviewComments()
                : List.of();
        Optional<AgentPullRequest> openPullRequest = fixRun
                ? agentPullRequestRepository.findFirstByTicketIdAndState(run.getTicketId(), AgentPullRequestState.OPEN)
                : Optional.empty();
        List<AgentCiFailureRef> ciFailures = run.getKind() == AgentRunKind.CI_FIX
                ? openPullRequest.map(AgentPullRequest::getCiFailures)
                        .map(agentRunMapper::toCiFailureRefs)
                        .orElse(List.of())
                : List.of();
        AgentPullRequestRef pullRequest = openPullRequest
                .map((AgentPullRequest found) -> agentRunMapper.toPullRequestRef(found, run.getClassifiedHeadSha()))
                .orElse(null);

        return new AgentRunBriefResponse(
                run.getId(),
                run.getKind(),
                run.getDeadlineAt(),
                agent.getId(),
                agentRunMapper.toDisplayName(agent),
                agentRunMapper.toDisplayName(owner),
                workflow,
                agentRunMapper.toTicketRef(ticket, run),
                approvedPlan == null ? null : approvedPlan.row().getRepositoryFullName(),
                planRun ? null : branchOf(ticket),
                approvedPlan == null ? null : agentRunMapper.toPlanVersionRef(approvedPlan),
                earlierPlans,
                reviewComments,
                ciFailures,
                pullRequest);
    }

    /**
     * The branch every build and fix run of a ticket pushes to.
     *
     * @param ticket the run's ticket
     * @return the prefix and the ticket key in lower case
     */
    static String branchOf(AgentTicket ticket) {
        return AgentRunConstant.BRANCH_PREFIX + ticket.getKey().toLowerCase(Locale.ROOT);
    }

    private static UUID organizationOf(User agent) {
        return agent.getAgentDetail() == null ? null : agent.getAgentDetail().getOrganizationId();
    }
}
