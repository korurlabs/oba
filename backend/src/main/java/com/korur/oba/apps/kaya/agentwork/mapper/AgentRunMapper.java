package com.korur.oba.apps.kaya.agentwork.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.constant.AgentWorkflowConstant;
import com.korur.oba.apps.kaya.agentwork.dto.AgentPlanVersionView;
import com.korur.oba.apps.kaya.agentwork.dto.AgentRunSession;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentChatInputRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPlanResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPlanVersionRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPlanVersionResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPullRequestResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentReviewResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunListResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunQueueResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentTicketRef;
import com.korur.oba.apps.kaya.agentwork.entity.AgentChatInput;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestCiState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentReviewAutoMerge;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunSessionLinker;
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;
import com.korur.oba.apps.kaya.plan.dto.response.PlanFeedbackResponse;
import com.korur.oba.connect.github.dto.GithubReviewPayload;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.identity.constant.UserConstant;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;

/**
 * Maps agent runs, plan versions and linked pull requests to the responses of the
 * agent run API, to the ticket's runs in Kaya and to the parts of a run's brief.
 *
 * A row of the runs list names its agent, ticket and Kaya session, which this mapper reads through
 * {@link KayaUserQueryService}, {@link AgentTicketReader} and {@link AgentRunSessionLinker} once per page. The
 * other responses get those values from the caller. Each field is set by name, so a reader sees every value a
 * client receives.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class AgentRunMapper {

    private final KayaUserQueryService kayaUserQueryService;
    // Names the tickets of runs, which live in the ticket app.
    private final AgentTicketReader agentTicketReader;
    // Links each run to the Kaya session that recorded it, by the rule the run pages share.
    private final AgentRunSessionLinker agentRunSessionLinker;

    // -------------Responses-----------//

    /**
     * Maps a run without its served ticket text and fire bookkeeping.
     *
     * @param run           the run
     * @param agentName     the display name of the run's agent; null when the agent was deleted
     * @param session       the Kaya session that recorded the run's session on the web, and whether the run
     *                      waits there; null when none did
     */
    public AgentRunResponse toResponse(AgentRun run, String agentName, AgentRunSession session) {
        // A run Kaya holds no recording of has no Kaya session and does not wait there
        AgentRunSession recordedSession = selectRecordedSession(session);

        // The workflow the run's kind follows; a kind without one names none
        String workflowPath = AgentWorkflowConstant.WORKFLOW_PATH_OF_KIND.get(run.getKind());

        return AgentRunResponse.builder()
                .id(run.getId())
                .ticketId(run.getTicketId())
                .agentUserId(run.getAgentUserId())
                .agentName(agentName)
                .kind(run.getKind())
                .state(run.getState())
                .planId(run.getPlanId())
                .sessionUrl(run.getSessionUrl())
                .kayaSessionId(recordedSession.kayaSessionId())
                .waiting(recordedSession.waiting())
                .failureReason(run.getFailureReason())
                .createdAt(run.getCreatedAt())
                .startedAt(run.getStartedAt())
                .deadlineAt(run.getDeadlineAt())
                .finishedAt(run.getFinishedAt())
                .workflowPath(workflowPath)
                .releaseNumber(run.getReleaseNumber())
                .failureDetail(run.getFailureDetail())
                .build();
    }

    /**
     * Maps a run for an agent session, without its session link: the run it may start next, and the run it just
     * finished or failed. The link holds the id of the session the run's fire started, the one session
     * {@link com.korur.oba.apps.kaya.agentwork.validator.AgentRunValidator} lets start the run and push as it, and
     * every session of the agent may ask for the next run or end a running one with the same machine token.
     *
     * The ticket's runs in Kaya use it too, for a run of an agent whose sessions the reader may not read. The
     * failure detail is left out for the same reason as the link: it is free text the agent's session wrote, see
     * {@link AgentRun#getFailureDetail()}, and the session that failed the run already knows it.
     *
     * @param run       the run
     * @param agentName the display name of the run's agent
     * @param session   the Kaya session that recorded the run's session on the web; null when none did
     */
    public AgentRunResponse toNextResponse(AgentRun run, String agentName, AgentRunSession session) {
        // A run Kaya holds no recording of has no Kaya session and does not wait there
        AgentRunSession recordedSession = selectRecordedSession(session);

        // The workflow the run's kind follows; a kind without one names none
        String workflowPath = AgentWorkflowConstant.WORKFLOW_PATH_OF_KIND.get(run.getKind());

        // The session link and the failure detail stay out: both open or were written by the agent's session
        return AgentRunResponse.builder()
                .id(run.getId())
                .ticketId(run.getTicketId())
                .agentUserId(run.getAgentUserId())
                .agentName(agentName)
                .kind(run.getKind())
                .state(run.getState())
                .planId(run.getPlanId())
                .sessionUrl(null)
                .kayaSessionId(recordedSession.kayaSessionId())
                .waiting(recordedSession.waiting())
                .failureReason(run.getFailureReason())
                .createdAt(run.getCreatedAt())
                .startedAt(run.getStartedAt())
                .deadlineAt(run.getDeadlineAt())
                .finishedAt(run.getFinishedAt())
                .workflowPath(workflowPath)
                .releaseNumber(run.getReleaseNumber())
                .failureDetail(null)
                .build();
    }

    /**
     * Purpose:
     * Maps a page of runs to the rows of the runs list, in the page's order. Each row shows why its run failed,
     * its agent's name, its ticket's key and title, its Kaya session, why a queued build has not started yet, and
     * the URL, number, state and check verdict of the pull request the run opened.
     *
     * Bigger picture:
     * Called inside the read-only transaction of
     * {@link com.korur.oba.apps.kaya.agentwork.service.impl.AgentWorkQueryServiceImpl#listRuns}. The agents,
     * tickets and sessions of the whole page are read in one lookup per kind, however many runs it holds. The
     * pull requests come from the caller's read of the agent work's own pull request table, because the
     * mapper reads no repository and the agent work query services that could read them use this mapper, so
     * calling them from here would make a bean cycle.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param runs         the runs of one organization's page, in the order to keep
     * @param pullRequests the pull requests of the page's tickets; a run shows the one linked to it by
     *                     {@link AgentPullRequest#getAgentRunId()}
     * @return one row per run, in the same order
     */
    public List<AgentRunListResponse> toListResponses(List<AgentRun> runs, List<AgentPullRequest> pullRequests) {
        // The organization of the page; every run of one page belongs to it
        UUID organizationId = selectOrganizationId(runs);

        // The display names of the page's agents; a deleted agent has none
        Map<UUID, String> agentNames = kayaUserQueryService.getDisplayNames(organizationId, selectAgentIds(runs));

        // The runs' tickets and the tickets the page's queued builds are held for, deleted ones included, in one read
        Map<UUID, AgentTicketView> ticketsById = agentTicketReader.findAllByIds(organizationId,
                selectTicketIds(runs));

        // The Kaya session that recorded each run, and whether the run waits there
        Map<UUID, AgentRunSession> sessions = agentRunSessionLinker.sessionsOf(organizationId, runs);

        // The pull request each run opened; a plan run, and a build run that opened none, have none
        Map<UUID, AgentPullRequest> pullRequestsByRun = selectPullRequestsByRun(pullRequests);

        // One row per run, in the page's order
        return buildListRows(runs, agentNames, ticketsById, sessions, pullRequestsByRun);
    }

    /**
     * Maps why a QUEUED run has not started yet: the answer to its latest fire, the fires that count against
     * its limit, and the ticket a build is held for because both change the same files.
     *
     * @param run              the QUEUED run
     * @param waitingForTicket the ticket row the run is held for, also a deleted one; null when it is held for
     *                         none or the row was removed
     */
    public AgentRunQueueResponse toQueueResponse(AgentRun run, AgentTicketView waitingForTicket) {
        // The key of the ticket the build is held for; a run held for none, or for a removed ticket, names none
        String waitingForTicketKey = selectWaitingForTicketKey(waitingForTicket);

        return AgentRunQueueResponse.builder()
                .fireStatus(run.getFireStatus())
                .fireCount(run.getFireCount())
                .waitingForTicketId(run.getWaitingForTicketId())
                .waitingForTicketKey(waitingForTicketKey)
                .build();
    }

    /**
     * Maps a stored plan version to the answer of its submit.
     *
     * @param plan the plan version
     */
    public AgentPlanVersionResponse toPlanVersionResponse(AgentPlanVersionView plan) {
        return AgentPlanVersionResponse.builder()
                .id(plan.row().getId())
                .planId(plan.row().getPlanId())
                .versionNumber(plan.row().getVersionNumber())
                .sha256(plan.contentSha256())
                .reviewState(plan.reviewState())
                .build();
    }

    /**
     * Maps the review GitHub stored for the reviewer agent to the answer of its post.
     *
     * @param review    the review as {@link com.korur.oba.connect.github.client.GithubReviewerClient} returned it
     * @param autoMerge what became of GitHub's auto-merge after the review
     */
    public AgentReviewResponse toReviewResponse(GithubReviewPayload review, AgentReviewAutoMerge autoMerge) {
        return AgentReviewResponse.builder()
                .reviewId(review.id())
                .state(review.state())
                .url(review.htmlUrl())
                .autoMerge(autoMerge)
                .build();
    }

    // -------------Ticket runs-----------//

    /**
     * Maps a plan version as the ticket's runs in Kaya show it.
     *
     * @param plan          the plan version
     * @param decider       the person who decided it; null while undecided
     * @param planRun       the plan run that stored it, which holds the ticket text it read; null when gone
     * @param ticketChanged whether the ticket's title or description changed after that run read them
     */
    public AgentPlanResponse toPlanResponse(AgentPlanVersionView plan, User decider, AgentRun planRun,
            boolean ticketChanged) {
        // The paths the plan may change, in their stored order
        List<String> fileScope = selectFileScopePaths(plan.row().getFileScope());

        // Who decided the version, by name; an undecided version, or a decider without a profile, names nobody
        String decidedByFirstName = selectDeciderFirstName(decider);
        String decidedByLastName = selectDeciderLastName(decider);

        // When the decision was given and what it said; an undecided version has neither
        Instant decidedAt = selectDecidedAt(plan.decision());
        String decisionComment = selectDecisionComment(plan.decision());

        // The ticket text the plan run read; a plan run that is gone shows none
        String servedTitle = selectServedTitle(planRun);
        String servedDescription = selectServedDescription(planRun);

        return AgentPlanResponse.builder()
                .id(plan.row().getId())
                .planId(plan.row().getPlanId())
                .versionNumber(plan.row().getVersionNumber())
                .repositoryFullName(plan.row().getRepositoryFullName())
                .content(plan.content())
                .sha256(plan.contentSha256())
                .fileScope(fileScope)
                .reviewState(plan.reviewState())
                .decidedByFirstName(decidedByFirstName)
                .decidedByLastName(decidedByLastName)
                .decidedAt(decidedAt)
                .decisionComment(decisionComment)
                .createdAt(plan.row().getCreatedAt())
                .ticketChanged(ticketChanged)
                .servedTitle(servedTitle)
                .servedDescription(servedDescription)
                .build();
    }

    /**
     * Maps a pull request of the ticket's agent runs as the ticket's runs in Kaya show it. The review comments of a
     * pending send and the head that changed agent configuration are left out: the page shows neither.
     *
     * @param pullRequest the pull request
     * @param maxFixRuns  the pushes a pull request may get before a person takes over, as configured in
     *                    {@link com.korur.oba.apps.kaya.agentwork.properties.AgentPullRequestProperties}
     */
    public AgentPullRequestResponse toPullRequestResponse(AgentPullRequest pullRequest, int maxFixRuns) {
        return AgentPullRequestResponse.builder()
                .repositoryFullName(pullRequest.getRepositoryFullName())
                .number(pullRequest.getNumber())
                .url(pullRequest.getUrl())
                .headBranch(pullRequest.getHeadBranch())
                .headSha(pullRequest.getHeadSha())
                .authorLogin(pullRequest.getAuthorLogin())
                .state(pullRequest.getState())
                .ciState(pullRequest.getCiState())
                .fixRunsUsed(pullRequest.getFixRunsUsed())
                .maxFixRuns(maxFixRuns)
                .conflictHeadSha(pullRequest.getConflictHeadSha())
                .build();
    }

    // -------------Brief parts-----------//

    /**
     * Maps a plan version as a brief serves it.
     *
     * @param plan the plan version
     */
    public AgentPlanVersionRef toPlanVersionRef(AgentPlanVersionView plan) {
        // The paths the plan may change, in their stored order
        List<String> fileScope = selectFileScopePaths(plan.row().getFileScope());

        return AgentPlanVersionRef.builder()
                .versionNumber(plan.row().getVersionNumber())
                .repository(plan.row().getRepositoryFullName())
                .content(plan.content())
                .sha256(plan.contentSha256())
                .fileScope(fileScope)
                .reviewState(plan.reviewState())
                .feedback(plan.feedback())
                .build();
    }

    /**
     * Maps plan versions as a brief serves them, in the given order.
     *
     * @param plans the plan versions
     */
    public List<AgentPlanVersionRef> toPlanVersionRefs(List<AgentPlanVersionView> plans) {
        // Each version as a brief serves it, in the given order
        return buildPlanVersionRefs(plans);
    }

    /**
     * Maps what a person asked of the agent about a ticket, as a plan run's brief and the ticket's plan serve it.
     *
     * @param input the kept chat input
     */
    public AgentChatInputRef toChatInputRef(AgentChatInput input) {
        return AgentChatInputRef.builder()
                .authorName(input.getAuthorName())
                .text(input.getText())
                .givenAt(input.getCreatedAt())
                .build();
    }

    /**
     * Maps chat inputs as a brief serves them, in the given order.
     *
     * @param inputs the kept chat inputs
     */
    public List<AgentChatInputRef> toChatInputRefs(List<AgentChatInput> inputs) {
        // Each chat input as a brief serves it, in the given order
        return buildChatInputRefs(inputs);
    }

    /**
     * Maps the ticket with the title and description the run serves, never the ticket's current text.
     *
     * @param ticket the run's ticket
     * @param run    the started run, which holds the served text
     */
    public AgentTicketRef toTicketRef(AgentTicketView ticket, AgentRun run) {
        // The title and description come from the run, which keeps the text it served when it started
        return AgentTicketRef.builder()
                .id(ticket.id())
                .key(ticket.key())
                .title(run.getServedTitle())
                .description(run.getServedDescription())
                .boardId(ticket.boardId())
                .build();
    }

    /**
     * The name a run's comments show for a user: first and last name, or the one that is set. An agent
     * keeps its name as its first name. The name reaches comments on public GitHub repositories, so it is
     * never an email address: a user without a name, or with an email address as a name part, shows a
     * generic label, because a user has no public handle to show instead.
     *
     * @param user the agent or its owner
     * @return the display name, never an email address
     */
    public String toDisplayName(User user) {
        // The name parts the user's profile holds; a user without a profile has none
        String firstNameOnProfile = selectFirstNameOnProfile(user);
        String lastNameOnProfile = selectLastNameOnProfile(user);

        // A part that is blank or holds an email address is not shown, since the name reaches public comments
        String firstName = selectShowableNamePart(firstNameOnProfile);
        String lastName = selectShowableNamePart(lastNameOnProfile);

        // Both parts, the one that is set, or the generic label for a user without a name to show
        return buildDisplayName(firstName, lastName);
    }

    /**
     * Maps an agent to the pick a person makes, with the name its runs show.
     *
     * @param agent the agent user
     * @return the agent's ID and display name
     */
    public AgentRef toAgentRef(User agent) {
        // The agent shows the same name its runs' comments show
        String agentName = toDisplayName(agent);

        return AgentRef.builder()
                .id(agent.getId())
                .name(agentName)
                .build();
    }

    private UUID selectOrganizationId(List<AgentRun> runs) {
        // An empty page names no organization; its lookups then have no ids and ask nothing
        if (runs.isEmpty()) {
            return null;
        }
        return runs.getFirst().getOrganizationId();
    }

    private Set<UUID> selectAgentIds(List<AgentRun> runs) {
        Set<UUID> agentIds = new HashSet<>();
        // Every run has an agent; runs of the same agent name it once
        for (AgentRun run : runs) {
            agentIds.add(run.getAgentUserId());
        }
        return agentIds;
    }

    private Set<UUID> selectTicketIds(List<AgentRun> runs) {
        Set<UUID> ticketIds = new HashSet<>();
        for (AgentRun run : runs) {
            // A run whose ticket row was removed has no ticket id
            if (run.getTicketId() != null) {
                ticketIds.add(run.getTicketId());
            }
            // Only a QUEUED run is held, and only a run held for a ticket names one
            if (run.getState() == AgentRunState.QUEUED && run.getWaitingForTicketId() != null) {
                ticketIds.add(run.getWaitingForTicketId());
            }
        }
        return ticketIds;
    }

    private Map<UUID, AgentPullRequest> selectPullRequestsByRun(List<AgentPullRequest> pullRequests) {
        Map<UUID, AgentPullRequest> pullRequestsByRun = new HashMap<>();
        // A pull request is linked to the run that opened it; one opened by no run belongs on no row
        for (AgentPullRequest pullRequest : pullRequests) {
            if (pullRequest.getAgentRunId() != null) {
                pullRequestsByRun.putIfAbsent(pullRequest.getAgentRunId(), pullRequest);
            }
        }
        return pullRequestsByRun;
    }

    private List<AgentRunListResponse> buildListRows(List<AgentRun> runs, Map<UUID, String> agentNames,
            Map<UUID, AgentTicketView> ticketsById, Map<UUID, AgentRunSession> sessions,
            Map<UUID, AgentPullRequest> pullRequestsByRun) {
        List<AgentRunListResponse> rows = new ArrayList<>();
        // One row per run, with the names, ticket, session and pull request read for the page
        for (AgentRun run : runs) {
            String agentName = agentNames.get(run.getAgentUserId());
            AgentTicketView ticket = selectTicketOfRun(run, ticketsById);
            AgentRunQueueResponse queue = buildQueue(run, ticketsById);
            rows.add(buildListRow(run, agentName, ticket, sessions.get(run.getId()),
                    pullRequestsByRun.get(run.getId()), queue));
        }
        return rows;
    }

    private AgentRunListResponse buildListRow(AgentRun run, String agentName, AgentTicketView ticket,
            AgentRunSession session, AgentPullRequest pullRequest, AgentRunQueueResponse queue) {
        // The ticket's key, board and current title; a ticket row removed since names none of them
        String ticketKey = selectTicketKey(ticket);
        UUID ticketBoardId = selectTicketBoard(ticket);
        String ticketTitle = selectTicketTitle(ticket);

        // A run Kaya holds no recording of has no Kaya session and does not wait there
        AgentRunSession recordedSession = selectRecordedSession(session);

        // The pull request the run opened, by URL, number, state and check verdict; a run that opened none shows none
        String pullRequestUrl = selectPullRequestUrl(pullRequest);
        Integer pullRequestNumber = selectPullRequestNumber(pullRequest);
        AgentPullRequestState pullRequestState = selectPullRequestState(pullRequest);
        AgentPullRequestCiState pullRequestCiState = selectPullRequestCiState(pullRequest);

        return AgentRunListResponse.builder()
                .id(run.getId())
                .kind(run.getKind())
                .state(run.getState())
                .agentUserId(run.getAgentUserId())
                .agentName(agentName)
                .ticketId(run.getTicketId())
                .ticketKey(ticketKey)
                .boardId(ticketBoardId)
                .createdAt(run.getCreatedAt())
                .startedAt(run.getStartedAt())
                .finishedAt(run.getFinishedAt())
                .kayaSessionId(recordedSession.kayaSessionId())
                .waiting(recordedSession.waiting())
                .pullRequestUrl(pullRequestUrl)
                .queue(queue)
                .failureReason(run.getFailureReason())
                .ticketTitle(ticketTitle)
                .pullRequestNumber(pullRequestNumber)
                .pullRequestState(pullRequestState)
                .pullRequestCiState(pullRequestCiState)
                .build();
    }

    private AgentTicketView selectTicketOfRun(AgentRun run, Map<UUID, AgentTicketView> ticketsById) {
        // A run whose ticket row was removed names none; the map read for the page may refuse a null key
        if (run.getTicketId() == null) {
            return null;
        }
        return ticketsById.get(run.getTicketId());
    }

    private AgentRunQueueResponse buildQueue(AgentRun run, Map<UUID, AgentTicketView> ticketsById) {
        // Only a QUEUED run waits to start, so only it has a queue to explain
        if (run.getState() != AgentRunState.QUEUED) {
            return null;
        }
        AgentTicketView waitingForTicket = null;
        // A build held for no ticket names none; the map read for the page may refuse a null key
        if (run.getWaitingForTicketId() != null) {
            waitingForTicket = ticketsById.get(run.getWaitingForTicketId());
        }
        return toQueueResponse(run, waitingForTicket);
    }

    private AgentRunSession selectRecordedSession(AgentRunSession session) {
        // A run without a recording is shown as not waiting, so the list never asks a person to answer it
        if (session == null) {
            return new AgentRunSession(null, false);
        }
        return session;
    }

    private String selectTicketKey(AgentTicketView ticket) {
        // A ticket row removed since has no key to show
        if (ticket == null) {
            return null;
        }
        return ticket.key();
    }

    private UUID selectTicketBoard(AgentTicketView ticket) {
        // A ticket row removed since has no board to link to
        if (ticket == null) {
            return null;
        }
        return ticket.boardId();
    }

    private String selectTicketTitle(AgentTicketView ticket) {
        // A ticket row removed since has no title to show
        if (ticket == null) {
            return null;
        }
        return ticket.title();
    }

    private String selectPullRequestUrl(AgentPullRequest pullRequest) {
        // A run that opened no pull request links to none
        if (pullRequest == null) {
            return null;
        }
        return pullRequest.getUrl();
    }

    private Integer selectPullRequestNumber(AgentPullRequest pullRequest) {
        // A run that opened no pull request has no number to show
        if (pullRequest == null) {
            return null;
        }
        return pullRequest.getNumber();
    }

    private AgentPullRequestState selectPullRequestState(AgentPullRequest pullRequest) {
        // A run that opened no pull request has no state to show
        if (pullRequest == null) {
            return null;
        }
        return pullRequest.getState();
    }

    private AgentPullRequestCiState selectPullRequestCiState(AgentPullRequest pullRequest) {
        // A run that opened no pull request has no check verdict to show
        if (pullRequest == null) {
            return null;
        }
        return pullRequest.getCiState();
    }

    private String selectWaitingForTicketKey(AgentTicketView waitingForTicket) {
        // A run held for no ticket, or for a ticket whose row was removed, names no key
        if (waitingForTicket == null) {
            return null;
        }
        return waitingForTicket.key();
    }

    private List<String> selectFileScopePaths(String[] paths) {
        // A version stored without a file scope serves an empty list, so a brief never holds a missing scope
        if (paths == null) {
            return List.of();
        }
        return Arrays.asList(paths);
    }

    private String selectDeciderFirstName(User decider) {
        // An undecided version, or a decider without a profile, names no first name
        if (decider == null || decider.getProfile() == null) {
            return null;
        }
        return decider.getProfile().getFirstName();
    }

    private String selectDeciderLastName(User decider) {
        // An undecided version, or a decider without a profile, names no last name
        if (decider == null || decider.getProfile() == null) {
            return null;
        }
        return decider.getProfile().getLastName();
    }

    private Instant selectDecidedAt(PlanFeedbackResponse decision) {
        // An undecided version has no decision time
        if (decision == null) {
            return null;
        }
        return decision.createdAt();
    }

    private String selectDecisionComment(PlanFeedbackResponse decision) {
        // An undecided version has no decision comment
        if (decision == null) {
            return null;
        }
        return decision.comment();
    }

    private String selectServedTitle(AgentRun planRun) {
        // A plan run that is gone no longer shows the title it read
        if (planRun == null) {
            return null;
        }
        return planRun.getServedTitle();
    }

    private String selectServedDescription(AgentRun planRun) {
        // A plan run that is gone no longer shows the description it read
        if (planRun == null) {
            return null;
        }
        return planRun.getServedDescription();
    }

    private List<AgentPlanVersionRef> buildPlanVersionRefs(List<AgentPlanVersionView> plans) {
        List<AgentPlanVersionRef> servedVersions = new ArrayList<>(plans.size());
        // Every version is served, so a plan run that plans again answers all earlier feedback
        for (AgentPlanVersionView plan : plans) {
            servedVersions.add(toPlanVersionRef(plan));
        }
        return servedVersions;
    }

    private List<AgentChatInputRef> buildChatInputRefs(List<AgentChatInput> inputs) {
        List<AgentChatInputRef> servedInputs = new ArrayList<>(inputs.size());
        // Every kept input is served, in the order the caller gave them
        for (AgentChatInput input : inputs) {
            servedInputs.add(toChatInputRef(input));
        }
        return servedInputs;
    }

    private String selectFirstNameOnProfile(User user) {
        UserProfile profile = user.getProfile();
        // A user without a profile has no first name
        if (profile == null) {
            return null;
        }
        return profile.getFirstName();
    }

    private String selectLastNameOnProfile(User user) {
        UserProfile profile = user.getProfile();
        // A user without a profile has no last name
        if (profile == null) {
            return null;
        }
        return profile.getLastName();
    }

    private String selectShowableNamePart(String namePart) {
        // A missing name part shows nothing
        if (namePart == null) {
            return null;
        }
        String trimmed = namePart.trim();
        // A blank part, or one that holds an email address, is never shown
        if (trimmed.isEmpty() || trimmed.contains(AgentRunConstant.EMAIL_AT_SIGN)) {
            return null;
        }
        return trimmed;
    }

    private String buildDisplayName(String firstName, String lastName) {
        // A user with both parts shows them joined
        if (firstName != null && lastName != null) {
            return firstName + UserConstant.FULL_NAME_SEPARATOR + lastName;
        }
        // A user with only a first name shows it; an agent keeps its name there
        if (firstName != null) {
            return firstName;
        }
        // A user with only a last name shows it
        if (lastName != null) {
            return lastName;
        }
        // A user without a name to show gets the generic label, never an email address
        return AgentRunConstant.UNNAMED_USER_DISPLAY_NAME;
    }
}
