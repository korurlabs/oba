package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.constant.AgentWorkflowConstant;
import com.korur.oba.apps.kaya.agentwork.constant.service.AgentRunQueryServiceLogConstant;
import com.korur.oba.apps.kaya.agentwork.dto.AgentPlanVersionView;
import com.korur.oba.apps.kaya.agentwork.dto.AgentWaitingTicket;
import com.korur.oba.apps.kaya.agentwork.dto.projection.AgentRunOfPullRequestProjection;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentPushAllowanceQueryRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentChatInputRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPlanVersionRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPushAllowanceResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunBriefResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPushAllowanceReason;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.helper.AgentPlanReader;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunTicketOrDutyLock;
import com.korur.oba.apps.kaya.agentwork.mapper.AgentRunMapper;
import com.korur.oba.apps.kaya.agentwork.properties.AgentPullRequestProperties;
import com.korur.oba.apps.kaya.agentwork.properties.AgentRunProperties;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentChatInputQueryService;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunQueryService;
import com.korur.oba.apps.kaya.agentwork.validator.AgentRunValidator;
import com.korur.oba.apps.kaya.duty.entity.Duty;
import com.korur.oba.apps.kaya.duty.service.DutyQueryService;
import com.korur.oba.apps.kaya.dutyaction.service.DutyActionProposalQueryService;
import com.korur.oba.apps.kaya.dutyjournal.service.DutyJournalQueryService;
import com.korur.oba.apps.kaya.plan.enums.PlanReviewState;
import com.korur.oba.connect.github.client.GithubApprovalsClient;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.enums.AgentWorkPhase;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Implementation of agent run read operations.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AgentRunQueryServiceImpl implements AgentRunQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentRunQueryServiceImpl.class);

    private final AgentRunRepository agentRunRepository;
    private final AgentTicketReader agentTicketReader;
    private final AgentPlanVersionRepository agentPlanVersionRepository;
    private final AgentPlanReader agentPlanReader;
    private final AgentRunMapper agentRunMapper;
    private final UserQueryService userQueryService;
    private final AgentRunValidator agentRunValidator;
    private final AgentPullRequestRepository agentPullRequestRepository;
    private final AgentPullRequestProperties agentPullRequestProperties;
    private final AgentRunProperties agentRunProperties;
    private final GithubApprovalsClient githubApprovalsClient;
    private final GithubClient githubClient;
    private final LoggingService loggingService;
    private final AgentChatInputQueryService agentChatInputQueryService;
    private final DutyQueryService dutyQueryService;
    private final DutyJournalQueryService dutyJournalQueryService;
    private final DutyActionProposalQueryService dutyActionProposalQueryService;
    private final AgentRunTicketOrDutyLock agentRunTicketOrDutyLock;

    @Override
    public List<AgentRunOfPullRequestProjection> findRunsOfPullRequest(UUID organizationId,
                                                                       String repositoryFullName, int number) {
        return agentRunRepository.findRunsOfPullRequest(organizationId, repositoryFullName, number);
    }

    @Override
    public AgentRun getRunOfAgent(User agent, UUID runId) {
        UUID organizationId = organizationOf(agent);
        Optional<AgentRun> found = organizationId == null ? Optional.empty()
                : agentRunRepository.findByIdAndOrganizationId(runId, organizationId);
        AgentRun run = agentRunValidator.ensureRunFound(found, runId, organizationId);
        agentRunValidator.ensureRunOfCaller(run, agent.getId());
        return run;
    }

    @Override
    public AgentRun getRunOfOrganization(UUID organizationId, UUID runId) {
        // Record which run is asked for, so a refusal can be traced to its read.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AgentRunQueryServiceLogConstant.RUN_OF_ORGANIZATION_FINDING, runId);
        // Look only in the given organization, and refuse a run it does not have.
        AgentRun run = agentRunValidator.ensureRunFound(
                agentRunRepository.findByIdAndOrganizationId(runId, organizationId), runId, organizationId);
        // Record that the run was found.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AgentRunQueryServiceLogConstant.RUN_OF_ORGANIZATION_FOUND, runId);
        return run;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public AgentRun lockRunningDutyRun(User agent, UUID runId) {
        // Record which run is about to be locked, to explain a caller that waits here.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentRunQueryServiceLogConstant.RUNNING_DUTY_RUN_LOCKING,
                runId);
        // Only the agent's own run, in its own organization, may write for a duty.
        AgentRun run = getRunOfAgent(agent, runId);
        // A run on a ticket has no duty to write for, so it is refused before anything is locked.
        agentRunValidator.ensureDutyRun(run);
        // A run that has not started or has already ended is refused before anything is locked.
        agentRunValidator.ensureRunning(run);
        // Wait for a change of the duty that is being saved, then keep the duty as it is until the caller is done. The
        // duty comes before the run, as when a run ends, so the two never wait for each other.
        agentRunTicketOrDutyLock.lockBeforeTheRun(run);
        // Keep the run from ending until the caller is done. An empty answer means the run is gone; it is ignored on
        // purpose, because the check right below refuses a run that is gone.
        agentRunRepository.lockByIdAndOrganizationId(run.getId(), run.getOrganizationId());
        // The run may have ended while this call waited, so its state is read again and only a running run goes on.
        agentRunValidator.ensureStillRunning(run, agentRunRepository.findStateById(run.getId()));
        // Read the duty only now that it is locked, because a duty read earlier would still show its old values.
        Optional<Duty> duty = dutyQueryService.findDuty(run.getOrganizationId(), run.getDutyId());
        // A duty that is stopped, paused, gone or given to another agent takes no more writes from this run.
        agentRunValidator.ensureDutyActiveForRun(duty, run);
        // Record that the run and its duty are held for the caller.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentRunQueryServiceLogConstant.RUNNING_DUTY_RUN_LOCKED,
                runId);
        return run;
    }

    @Override
    public Optional<AgentRunResponse> findNext(User agent) {
        UUID organizationId = organizationOf(agent);
        if (organizationId == null) {
            return Optional.empty();
        }
        // The caller's oldest queued run on a ticket or, without one, its oldest queued duty run
        AgentRun next = findOldestQueuedRun(organizationId, agent.getId());
        // An agent without such a run has nothing to start
        if (next == null) {
            return Optional.empty();
        }
        return Optional.of(agentRunMapper.toNextResponse(next));
    }

    // The agent's oldest queued run on a ticket that waits for no other ticket, else its oldest queued duty run, or
    // null when neither waits.
    private AgentRun findOldestQueuedRun(UUID organizationId, UUID agentUserId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentRunQueryServiceLogConstant.OLDEST_QUEUED_RUN_FINDING,
                agentUserId);
        AgentRun queuedRun = agentRunRepository
                .findFirstByOrganizationIdAndAgentUserIdAndStateAndKindNotAndWaitingForTicketIdIsNullOrderByCreatedAtAsc(
                        organizationId, agentUserId, AgentRunState.QUEUED, AgentRunKind.DUTY)
                .orElse(null);
        // Work on a ticket goes before a duty, so a duty run is looked for only when no ticket run waits.
        if (queuedRun == null) {
            queuedRun = agentRunRepository.findFirstByOrganizationIdAndAgentUserIdAndStateAndKindOrderByCreatedAtAsc(
                    organizationId, agentUserId, AgentRunState.QUEUED, AgentRunKind.DUTY).orElse(null);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentRunQueryServiceLogConstant.OLDEST_QUEUED_RUN_FOUND,
                agentUserId, queuedRun != null);
        return queuedRun;
    }

    /**
     * A plan run serves every earlier version of the ticket with all feedback people gave on it, so a replan
     * answers the requested changes and the line comments. A build or fix run serves the approved plan, its
     * repository and the run's branch. A duty run serves the goal, the latest journal entries and the latest
     * refused and expired actions of its duty, and none of these.
     *
     * Only a plan run is served what people asked of the agent about the ticket in Updates; a build or fix run
     * gets none, so their words reach code only inside a plan a person approved.
     *
     * Every run is served the path of its kind's workflow, and a duty run that of its duty's workflow; its start
     * checked that the repository's current signed release delivers that file.
     */
    @Override
    public AgentRunBriefResponse getBrief(User agent, UUID runId) {
        AgentRun run = getRunOfAgent(agent, runId);
        // A duty run has no ticket to serve, so its brief is built from its duty.
        if (run.getKind() == AgentRunKind.DUTY) {
            return buildBriefOfDutyRun(agent, run);
        }
        AgentTicketView ticket = agentRunValidator.ensureTicketOpen(
                agentTicketReader.findLive(run.getOrganizationId(), run.getTicketId()), run);
        User owner = userQueryService.getUserEntityById(run.getAgentOwnerUserId());
        boolean planRun = run.getKind() == AgentRunKind.PLAN;

        AgentPlanVersionView approvedPlan = planRun ? null : agentRunValidator.ensurePlanOfRun(
                Optional.ofNullable(run.getPlanId()).flatMap(agentPlanReader::find), run);
        List<AgentPlanVersionRef> earlierPlans = planRun
                ? agentRunMapper.toPlanVersionRefs(agentPlanReader.listOfTicket(run.getTicketId()))
                : List.of();
        // A plan run reads what people asked of the agent about the ticket; every other run reads none.
        List<AgentChatInputRef> chatInputs = findChatInputsForPlanRun(run);

        // What every run on a ticket is served; the goal belongs to duty runs and stays null.
        AgentRunBriefResponse.AgentRunBriefResponseBuilder brief = AgentRunBriefResponse.builder()
                .runId(run.getId())
                .kind(run.getKind())
                .deadlineAt(run.getDeadlineAt())
                .agentUserId(agent.getId())
                .agentName(agentRunMapper.toDisplayName(agent))
                .ownerName(agentRunMapper.toDisplayName(owner))
                .workflowPath(AgentWorkflowConstant.WORKFLOW_PATH_OF_KIND.get(run.getKind()))
                .ticket(agentRunMapper.toTicketRef(ticket, run))
                .earlierPlans(earlierPlans)
                .chatInputs(chatInputs);
        // A build or fix run is also told which plan it follows and where it may push.
        addApprovedPlanToBrief(brief, run, approvedPlan, branchOf(ticket));
        return brief.build();
    }

    // The brief of a duty run: the goal and the workflow its duty holds now, the latest entries of its journal, and its
    // latest refused and expired actions, so the agent does not build on what was not approved. It names no ticket,
    // repository, branch or plan, because a duty run has none.
    private AgentRunBriefResponse buildBriefOfDutyRun(User agent, AgentRun run) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentRunQueryServiceLogConstant.BRIEF_OF_DUTY_RUN_BUILDING,
                run.getId(), run.getDutyId());
        Duty duty = agentRunValidator.ensureDutyOfRun(
                dutyQueryService.findDuty(run.getOrganizationId(), run.getDutyId()), run);
        User owner = userQueryService.getUserEntityById(run.getAgentOwnerUserId());
        AgentRunBriefResponse brief = AgentRunBriefResponse.builder()
                .runId(run.getId())
                .kind(run.getKind())
                .deadlineAt(run.getDeadlineAt())
                .agentUserId(agent.getId())
                .agentName(agentRunMapper.toDisplayName(agent))
                .ownerName(agentRunMapper.toDisplayName(owner))
                .workflowPath(String.format(AgentWorkflowConstant.DUTY_WORKFLOW_PATH_FORMAT, duty.getWorkflowName()))
                .goal(duty.getGoal())
                .earlierPlans(List.of())
                .chatInputs(List.of())
                .journal(agentRunMapper.toJournalRef(
                        dutyJournalQueryService.findLatestEntries(run.getOrganizationId(), run.getDutyId())))
                .unapprovedActions(agentRunMapper.toUnapprovedActionsRef(dutyActionProposalQueryService
                        .findLatestUnapprovedActions(run.getOrganizationId(), run.getDutyId())))
                .build();
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentRunQueryServiceLogConstant.BRIEF_OF_DUTY_RUN_BUILT,
                run.getId(), run.getDutyId());
        return brief;
    }

    // Adds the approved plan, its repository and the ticket's branch to the brief of a build or fix run. A plan run
    // has no approved plan and pushes nothing, so all three stay null.
    private void addApprovedPlanToBrief(AgentRunBriefResponse.AgentRunBriefResponseBuilder brief, AgentRun run,
                                        AgentPlanVersionView approvedPlan, String ticketBranch) {
        // Only a plan run comes without an approved plan.
        if (approvedPlan == null) {
            return;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AgentRunQueryServiceLogConstant.APPROVED_PLAN_OF_BRIEF_ADDING, run.getId(), run.getPlanId());
        brief.repository(approvedPlan.row().getRepositoryFullName())
                .branch(ticketBranch)
                .approvedPlan(agentRunMapper.toPlanVersionRef(approvedPlan));
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AgentRunQueryServiceLogConstant.APPROVED_PLAN_OF_BRIEF_ADDED, run.getId(), run.getPlanId());
    }

    /**
     * The newest 20 chat inputs of the run's ticket, oldest first, from
     * {@link AgentChatInputQueryService#findNewestChatInputs}, for a plan run; none for a build or fix run, which
     * follows its plan.
     */
    private List<AgentChatInputRef> findChatInputsForPlanRun(AgentRun run) {
        // Only a plan, which a person approves before any build, may take up what people asked in Updates.
        if (run.getKind() != AgentRunKind.PLAN) {
            return List.of();
        }
        return agentChatInputQueryService.findNewestChatInputs(run.getOrganizationId(), run.getTicketId());
    }

    @Override
    public AgentPushAllowanceResponse findPushAllowance(User agent, AgentPushAllowanceQueryRequest request) {
        String repository = request.getRepository();
        String branch = request.getBranch();
        UUID organizationId = organizationOf(agent);
        AgentPushAllowanceResponse answer = decidePush(agent, organizationId, repository, branch,
                request.getSessionId());
        // Every refusal is kept at info level, so an agent that tries branches that are not its own leaves a
        // trace in Kaya; an allowance is the normal case before each push and shows at debug level only.
        if (answer.allowed()) {
            loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentRunQueryServiceLogConstant.PUSH_ALLOWED,
                    organizationId, agent.getId(), repository, branch, answer.reason());
        } else {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunQueryServiceLogConstant.PUSH_REFUSED,
                    organizationId, agent.getId(), repository, branch, answer.reason());
        }
        return answer;
    }

    @Override
    public List<AgentWaitingTicket> listWaitingTickets() {
        // Record that the morning reminder reads, so a reminder that never came can be traced to its read.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentRunQueryServiceLogConstant.LISTING_WAITING_TICKETS);
        // A plan whose latest version is OPEN and whose ticket has no open run waits for a person's decision, as
        // long as a decision can still queue a run: the ticket is not DONE and the agent is still assigned to it.
        List<AgentWaitingTicket> plansWaiting = findPlansWaitingForDecision();
        // A queued build that shares files with another ticket's build waits for that ticket.
        List<AgentWaitingTicket> buildsWaiting = findBuildsWaitingForAnotherTicket();
        // A ticket back in TODO whose newest run failed or timed out waits to be retried or taken over while its
        // agent is still assigned, unless its plan already waits for a decision, which is the step a person takes
        // first.
        List<AgentWaitingTicket> runsToRetry = findRunsToRetry(plansWaiting);
        // The reminder names the plans first, then the builds, then the runs to retry.
        List<AgentWaitingTicket> waitingTickets = new ArrayList<>(plansWaiting);
        waitingTickets.addAll(buildsWaiting);
        waitingTickets.addAll(runsToRetry);
        // Record how many of each kind wait, so an empty reminder can be told from a missing one.
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentRunQueryServiceLogConstant.WAITING_TICKETS_LISTED,
                plansWaiting.size(), buildsWaiting.size(), runsToRetry.size());
        return waitingTickets;
    }

    /**
     * The tickets whose agent's plan waits for a decision that can still queue a run; the plan version names its
     * own agent and organization, so no run is read for them.
     */
    private List<AgentWaitingTicket> findPlansWaitingForDecision() {
        List<AgentWaitingTicket> plansWaiting = new ArrayList<>();
        List<AgentPlanVersion> versions = agentPlanVersionRepository.findWaitingForDecision(PlanReviewState.OPEN,
                AgentRunConstant.OPEN_STATES);
        // Look at every OPEN plan version whose ticket has no open run.
        for (AgentPlanVersion version : versions) {
            AgentTicketView ticket = agentTicketReader.findLive(version.getOrganizationId(), version.getTicketId())
                    .orElse(null);
            // A deleted ticket has nobody left to decide its plan for, and a decision on a DONE ticket queues no
            // run, so neither waits for anyone.
            if (ticket == null || ticket.stage() == AgentTicketStage.DONE) {
                continue;
            }
            // A decision queues no run for an agent a person unassigned from the ticket, so only a plan of an agent
            // still assigned waits.
            if (agentTicketReader.isAgentAssigned(version.getOrganizationId(), version.getTicketId(),
                    version.getAgentUserId())) {
                plansWaiting.add(new AgentWaitingTicket(version.getOrganizationId(), version.getAgentUserId(),
                        ticket, AgentWorkPhase.PLAN_WAITING));
            }
        }
        return plansWaiting;
    }

    /**
     * The tickets whose queued build waits for another ticket's build on the same files.
     */
    private List<AgentWaitingTicket> findBuildsWaitingForAnotherTicket() {
        List<AgentWaitingTicket> buildsWaiting = new ArrayList<>();
        List<AgentRun> runs = agentRunRepository.findAllByStateAndWaitingForTicketIdIsNotNull(AgentRunState.QUEUED);
        // Look at every queued build that waits for another ticket's build.
        for (AgentRun run : runs) {
            AgentTicketView ticket = agentTicketReader.findLive(run.getOrganizationId(), run.getTicketId())
                    .orElse(null);
            // A deleted ticket's build is cancelled by the sweep and waits for nobody.
            if (ticket != null) {
                buildsWaiting.add(new AgentWaitingTicket(run.getOrganizationId(), run.getAgentUserId(), ticket,
                        AgentWorkPhase.BUILD_WAITING));
            }
        }
        return buildsWaiting;
    }

    /**
     * The tickets back in TODO whose newest run failed or timed out and whose agent is still assigned, leaving out
     * the tickets whose plan already waits for a decision.
     */
    private List<AgentWaitingTicket> findRunsToRetry(List<AgentWaitingTicket> plansWaiting) {
        Set<UUID> ticketsWithAPlanWaiting = new HashSet<>();
        // Note the ticket of every plan that waits, so the same ticket is not named again as a run to retry.
        for (AgentWaitingTicket planWaiting : plansWaiting) {
            ticketsWithAPlanWaiting.add(planWaiting.ticket().id());
        }
        List<AgentWaitingTicket> runsToRetry = new ArrayList<>();
        List<AgentRun> runs = agentRunRepository.findNewestRunOfEachTicketInStates(
                AgentRunConstant.FAILED_STATES_TO_RETRY);
        // Look at the newest run of every ticket whose newest run failed or timed out.
        for (AgentRun run : runs) {
            // A plan that waits for a decision is the step a person takes first, so its ticket is named once.
            if (ticketsWithAPlanWaiting.contains(run.getTicketId())) {
                continue;
            }
            AgentTicketView ticket = agentTicketReader.findLive(run.getOrganizationId(), run.getTicketId())
                    .orElse(null);
            // Only a live ticket still in TODO waits; one a person moved on is already taken over.
            if (ticket == null || ticket.stage() != AgentTicketStage.TODO) {
                continue;
            }
            // An agent a person unassigned from the ticket gets no retry, so only a run of an agent still assigned
            // waits.
            if (agentTicketReader.isAgentAssigned(run.getOrganizationId(), run.getTicketId(),
                    run.getAgentUserId())) {
                runsToRetry.add(new AgentWaitingTicket(run.getOrganizationId(), run.getAgentUserId(), ticket,
                        AgentWorkPhase.BACK_TO_TODO));
            }
        }
        return runsToRetry;
    }

    /**
     * Decides a push in the order of its reasons: a person's machine, then the open agent pull requests on
     * the branch, then the branch of a running run; any other branch is refused. On the agent's own branch
     * only the session of the run that owns it may push, as {@link AgentRunValidator#isPushFromRunSession}
     * decides. On an open pull request a later build run of the ticket may push too, when its session is the one
     * of the running run {@link #findRunningRunOfBranch} finds; a plan run's session never may.
     */
    private AgentPushAllowanceResponse decidePush(User agent, UUID organizationId, String repository,
                                                  String branch, String sessionId) {
        int maxPushes = agentPullRequestProperties.getMaxFixRuns();
        boolean sessionIdRequired = agentRunProperties.isRequireRunSession();
        // A caller without an agent organization is a person. Only agents are held to their own branches and
        // capped: a person is the one who takes a pull request over once its agent used every push, so a
        // person's push is never refused.
        if (organizationId == null) {
            return new AgentPushAllowanceResponse(true, 0, maxPushes, AgentPushAllowanceReason.NOT_AN_AGENT);
        }
        List<AgentPullRequest> openPullRequests = agentPullRequestRepository.findAllOpenByHead(organizationId,
                repository, branch, AgentPullRequestState.OPEN);
        // No open agent pull request on the branch. A build run pushes its branch before its finish links the
        // pull request, so the branch a running run of this agent was served is its own; every other branch,
        // the default branch and a colleague's branch included, is not the agent's to push to.
        if (openPullRequests.isEmpty()) {
            AgentRun runOfBranch = findRunningRunOfBranch(agent, organizationId, repository, branch);
            if (runOfBranch == null) {
                return new AgentPushAllowanceResponse(false, 0, maxPushes, AgentPushAllowanceReason.NOT_OWN_BRANCH);
            }
            // The agent may hold a plan run next to this build run, and both sessions send the same token, so
            // only the build run's own session may push its branch.
            if (!agentRunValidator.isPushFromRunSession(sessionId, runOfBranch, sessionIdRequired, repository,
                    branch)) {
                return new AgentPushAllowanceResponse(false, 0, maxPushes,
                        AgentPushAllowanceReason.NOT_THE_RUN_SESSION);
            }
            return new AgentPushAllowanceResponse(true, 0, maxPushes, AgentPushAllowanceReason.OWN_RUN);
        }
        int pushesUsed = 0;
        boolean changesAgentConfiguration = false;
        boolean headNotChecked = false;
        for (AgentPullRequest pullRequest : openPullRequests) {
            // The run that opened the pull request names the agent it belongs to. A run that cannot be found
            // names nobody, so the pull request counts as another agent's and the push is refused rather
            // than let through unchecked.
            AgentRun openingRun = agentRunRepository.findById(pullRequest.getAgentRunId()).orElse(null);
            if (openingRun == null || !agent.getId().equals(openingRun.getAgentUserId())) {
                // This push would change another agent's work. The count stays 0, so the caller does not
                // learn how far the other agent got.
                return new AgentPushAllowanceResponse(false, 0, maxPushes, AgentPushAllowanceReason.OTHER_AGENT);
            }
            // The session of the run that opened the pull request watches it after the run ended and pushes its
            // fixes. Another session of the same agent, such as a plan run's on another ticket, may not.
            if (!agentRunValidator.isPushFromRunSession(sessionId, openingRun, sessionIdRequired, repository,
                    branch)) {
                // A later build run of the ticket may push, from its own session, to the pull request an earlier
                // one opened. A plan run never counts: findRunningRunOfBranch skips it.
                AgentRun runOfBranch = findRunningRunOfBranch(agent, organizationId, repository, branch);
                if (sessionId == null || runOfBranch == null || !sessionId.equals(runOfBranch.getSessionId())) {
                    return new AgentPushAllowanceResponse(false, 0, maxPushes,
                            AgentPushAllowanceReason.NOT_THE_RUN_SESSION);
                }
            }
            // Each ticket has its own branch and at most one open pull request, so this is one row in
            // practice; should there be more, the one with the most pushes decides.
            pushesUsed = Math.max(pushesUsed, pullRequest.getFixRunsUsed());
            // A head of the pull request changed agent configuration. The record is never cleared, so every
            // later push is refused too, also one that would undo the change.
            changesAgentConfiguration |= pullRequest.getAgentConfigHeadSha() != null;
            // GitHub reported a head Kaya could not check yet, so the pushes before it are not counted and its
            // files are not checked.
            headNotChecked |= pullRequest.getNotCheckedHeadSha() != null;
        }
        // An agent changing the files that steer the next agent is for a person to review, whatever pushes
        // are left, so this refusal comes before the count.
        if (changesAgentConfiguration) {
            return new AgentPushAllowanceResponse(false, pushesUsed, maxPushes,
                    AgentPushAllowanceReason.AGENT_CONFIGURATION);
        }
        // Kaya counts every push GitHub reports on the pull request, so the push that would go past the
        // maximum is the one refused here; the push that reached it already moved the ticket to TODO.
        if (pushesUsed >= maxPushes) {
            return new AgentPushAllowanceResponse(false, pushesUsed, maxPushes, AgentPushAllowanceReason.PUSHES_USED);
        }
        // Kaya checks and counts each head through the approvals App, and takes the pushes in only while the main
        // GitHub App is set up for this organization: without it, deliveries are not applied and the sweep reads
        // nothing. Without either App, or while a head could not be checked, the next push would be neither
        // counted nor checked, so the agent waits instead, until both Apps are set up and a sweep has read the
        // head GitHub shows. The two refusals above are final and come first, so they are not hidden behind this
        // one, which passes.
        if (headNotChecked || !githubApprovalsClient.isConfigured() || !githubClient.isEnabledFor(organizationId)) {
            return new AgentPushAllowanceResponse(false, pushesUsed, maxPushes,
                    AgentPushAllowanceReason.HEAD_NOT_CHECKED);
        }
        return new AgentPushAllowanceResponse(true, pushesUsed, maxPushes, AgentPushAllowanceReason.OWN_PULL_REQUEST);
    }

    /**
     * The running run of the agent that was served the branch in its brief: the run's ticket branch in the
     * repository of the plan the run builds. Null when no running run of the agent was served it.
     */
    private AgentRun findRunningRunOfBranch(User agent, UUID organizationId, String repository, String branch) {
        for (AgentRun run : agentRunRepository.findAllByOrganizationIdAndAgentUserIdAndState(organizationId,
                agent.getId(), AgentRunState.RUNNING)) {
            // A plan run's brief names no branch, because it proposes a plan and pushes nothing; a run whose
            // ticket was deleted has no branch left either.
            if (run.getKind() == AgentRunKind.PLAN || run.getTicketId() == null) {
                continue;
            }
            // The brief serves the repository of the approved plan and the ticket's branch, so both must
            // match: the same branch name in another repository is not the run's. GitHub ignores the case of
            // a repository name, while a branch is a git ref and compared exactly.
            boolean sameRepository = Optional.ofNullable(run.getPlanId())
                    .flatMap(agentPlanVersionRepository::findById)
                    .map(AgentPlanVersion::getRepositoryFullName)
                    .filter(repository::equalsIgnoreCase)
                    .isPresent();
            boolean sameBranch = sameRepository && agentTicketReader.findLive(organizationId, run.getTicketId())
                    .map(AgentRunQueryServiceImpl::branchOf)
                    .filter(branch::equals)
                    .isPresent();
            if (sameBranch) {
                return run;
            }
        }
        return null;
    }

    /**
     * The branch every build run of a ticket pushes to.
     *
     * @param ticket the run's ticket
     * @return the prefix and the ticket key in lower case
     */
    static String branchOf(AgentTicketView ticket) {
        return AgentRunConstant.BRANCH_PREFIX + ticket.key().toLowerCase(Locale.ROOT);
    }

    private static UUID organizationOf(User agent) {
        return agent.getAgentDetail() == null ? null : agent.getAgentDetail().getOrganizationId();
    }
}
