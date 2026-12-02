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
import com.korur.oba.apps.kaya.agentwork.constant.AgentWorkflowConstant;
import com.korur.oba.apps.kaya.agentwork.dto.AgentPlanVersionView;
import com.korur.oba.apps.kaya.agentwork.dto.projection.AgentRunOfPullRequestProjection;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPlanVersionRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPushAllowanceResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunBriefResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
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
import com.korur.oba.apps.kaya.agentwork.mapper.AgentRunMapper;
import com.korur.oba.apps.kaya.agentwork.properties.AgentPullRequestProperties;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunQueryService;
import com.korur.oba.apps.kaya.agentwork.service.AgentTicketQueryService;
import com.korur.oba.apps.kaya.agentwork.validator.AgentRunValidator;
import com.korur.oba.apps.kaya.identity.helper.UserDisplayNameHelper;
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
    private final AgentRunMapper agentRunMapper;
    private final UserQueryService userQueryService;
    private final AgentRunValidator agentRunValidator;
    private final AgentRunSessionLinker agentRunSessionLinker;
    private final AgentPullRequestRepository agentPullRequestRepository;
    private final AgentPullRequestProperties agentPullRequestProperties;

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
                .map((AgentRun run) -> agentRunMapper.toResponse(run, UserDisplayNameHelper.displayNameOf(agent),
                        agentRunSessionLinker.sessionOf(run)));
    }

    /**
     * A plan run serves every earlier version of the ticket with all feedback people gave on it, so a replan
     * answers the requested changes and the line comments. Every other run serves the approved plan, its
     * repository and the run's branch.
     *
     * Every run is served the path of its kind's workflow; its start checked that the repository's current
     * signed release delivers that file.
     */
    @Override
    public AgentRunBriefResponse getBrief(User agent, UUID runId) {
        AgentRun run = getRunOfAgent(agent, runId);
        AgentTicket ticket = agentTicketQueryService.findLive(run.getTicketId())
                .orElseThrow(() -> agentRunValidator.ticketClosed(run));
        User owner = userQueryService.getUserEntityById(run.getAgentOwnerUserId());
        boolean planRun = run.getKind() == AgentRunKind.PLAN;

        AgentPlanVersionView approvedPlan = planRun ? null : Optional.ofNullable(run.getPlanId())
                .flatMap(agentPlanReader::find)
                .orElseThrow(() -> agentRunValidator.planTextMissing(run));
        List<AgentPlanVersionRef> earlierPlans = planRun
                ? agentRunMapper.toPlanVersionRefs(agentPlanReader.listOfTicket(run.getTicketId()))
                : List.of();

        return new AgentRunBriefResponse(
                run.getId(),
                run.getKind(),
                run.getDeadlineAt(),
                agent.getId(),
                agentRunMapper.toDisplayName(agent),
                agentRunMapper.toDisplayName(owner),
                AgentWorkflowConstant.WORKFLOW_PATH_OF_KIND.get(run.getKind()),
                agentRunMapper.toTicketRef(ticket, run),
                approvedPlan == null ? null : approvedPlan.row().getRepositoryFullName(),
                planRun ? null : branchOf(ticket),
                approvedPlan == null ? null : agentRunMapper.toPlanVersionRef(approvedPlan),
                earlierPlans);
    }

    @Override
    public AgentPushAllowanceResponse findPushAllowance(User agent, String repository, String branch) {
        int maxPushes = agentPullRequestProperties.getMaxFixRuns();
        UUID organizationId = organizationOf(agent);
        // A caller without an agent organization is a person. Only agents are capped: a person is the one who
        // takes a pull request over once its agent used every push, so a person's push is never refused.
        if (organizationId == null) {
            return new AgentPushAllowanceResponse(true, 0, maxPushes);
        }
        List<AgentPullRequest> openPullRequests = agentPullRequestRepository.findAllOpenByHead(organizationId,
                repository, branch, AgentPullRequestState.OPEN);
        // No open agent pull request on the branch: a build run pushes its branch before its finish links the
        // pull request, so nothing is counted yet and the push goes through.
        if (openPullRequests.isEmpty()) {
            return new AgentPushAllowanceResponse(true, 0, maxPushes);
        }
        int pushesUsed = 0;
        for (AgentPullRequest pullRequest : openPullRequests) {
            // The run that opened the pull request names the agent it belongs to. A run that cannot be found
            // names nobody, so the pull request counts as another agent's and the push is refused rather
            // than let through unchecked.
            boolean callersPullRequest = agentRunRepository.findById(pullRequest.getAgentRunId())
                    .map(AgentRun::getAgentUserId)
                    .filter(agent.getId()::equals)
                    .isPresent();
            if (!callersPullRequest) {
                // This push would change another agent's work. The count stays 0, below the maximum, which
                // the session's hook reads as this reason and not as "no pushes left", and which does not
                // show the caller how far the other agent got.
                return new AgentPushAllowanceResponse(false, 0, maxPushes);
            }
            // Each ticket has its own branch and at most one open pull request, so this is one row in
            // practice; should there be more, the one with the most pushes decides.
            pushesUsed = Math.max(pushesUsed, pullRequest.getFixRunsUsed());
        }
        // Kaya counts every push GitHub reports on the pull request, so the push that would go past the
        // maximum is the one refused here; the push that reached it already moved the ticket to TODO.
        return new AgentPushAllowanceResponse(pushesUsed < maxPushes, pushesUsed, maxPushes);
    }

    /**
     * The branch every build run of a ticket pushes to.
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
