package com.korur.oba.apps.kaya.agentwork.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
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
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunJournalEntryRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunJournalRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunListResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunQueueResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunUnapprovedActionRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunUnapprovedActionsRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentTicketRef;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentWorkResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentChatInput;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestCiState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentReviewAutoMerge;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunUnapprovedActionOutcome;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunSessionLinker;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunTicketText;
import com.korur.oba.apps.kaya.agentwork.properties.AgentPullRequestProperties;
import com.korur.oba.apps.kaya.dutyaction.dto.projection.UnapprovedDutyActionProjection;
import com.korur.oba.apps.kaya.dutyjournal.entity.DutyJournalEntry;
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;
import com.korur.oba.apps.kaya.session.dto.internal.SessionReaderInternal;
import com.korur.oba.connect.github.dto.GithubReviewPayload;
import com.korur.oba.dojo.util.TextUtil;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.identity.constant.UserConstant;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Maps agent runs, plan versions and linked pull requests to the responses of the agent run API, to the ticket's
 * agent work in Kaya, to the rows of the runs list and to the parts of a run's brief.
 *
 * Bigger picture:
 * The agent work services call it inside their transactions. It looks up what a response names itself: the
 * agents' names through {@link KayaUserQueryService}, the people who decided plan versions through
 * {@link UserQueryService}, tickets through {@link AgentTicketReader}, Kaya sessions through
 * {@link AgentRunSessionLinker} and the push limit of a pull request from {@link AgentPullRequestProperties}, once
 * per response however many runs it holds. A caller passes in only the rows the agent work reads from its own
 * tables, the plan versions it reads through a reader whose services use this mapper, and its decisions on what
 * the reader may see. Each field is set by name, so a reader sees every value a client receives.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2027-01-01
 */
@Component
@RequiredArgsConstructor
public class AgentRunMapper {

    // Names the agents of runs, by the name Kaya shows for every user.
    private final KayaUserQueryService kayaUserQueryService;
    // Reads the people who decided plan versions, whose first and last names the plans show.
    private final UserQueryService userQueryService;
    // Names the tickets of runs, which live in the ticket app.
    private final AgentTicketReader agentTicketReader;
    // Links each run to the Kaya session that recorded it, by the rule the run pages share.
    private final AgentRunSessionLinker agentRunSessionLinker;
    // The pushes a pull request may get before a person takes over.
    private final AgentPullRequestProperties agentPullRequestProperties;

    // -------------Responses-----------//

    /**
     * Purpose:
     * Maps a run as the agent run API answers a person: with its agent's name, its session link, its Kaya session
     * and why it failed, without its served ticket text and fire bookkeeping.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.kaya.agentwork.service.impl.AgentRunServiceImpl} after a person starts a
     * plan run, retries a run or cancels one, inside its transaction. The run carries its agent's name because Kaya
     * shows the organization's agent list to an ADMIN or OWNER only. The name and the Kaya session are read here,
     * one lookup each, since one run is mapped.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param run the run
     * @return the run with its agent's name, which a deleted agent keeps
     */
    public AgentRunResponse toResponse(AgentRun run) {
        // The name of the run's agent; a deleted agent keeps it, since the run stays its work
        String agentName = kayaUserQueryService.getDisplayNamesIncludingDeleted(run.getOrganizationId(),
                Set.of(run.getAgentUserId())).get(run.getAgentUserId());

        // The Kaya session that recorded the run's session on the web, and whether the run waits there
        AgentRunSession session = agentRunSessionLinker.sessionOf(run);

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
     * Purpose:
     * Maps a run for an agent session, without its session link and failure detail: the run it may start next,
     * and the run it just finished or failed.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.kaya.agentwork.service.impl.AgentRunQueryServiceImpl#findNext} and by
     * {@link com.korur.oba.apps.kaya.agentwork.service.impl.AgentRunServiceImpl} when an agent ends a run, inside
     * their transactions. The link holds the id of the session the run's fire started, the one session
     * {@link com.korur.oba.apps.kaya.agentwork.validator.AgentRunValidator} lets start the run and push as it, and
     * every session of the agent may ask for the next run or end a running one with the same machine token. The
     * failure detail stays out for the same reason: it is free text the agent's session wrote, see
     * {@link AgentRun#getFailureDetail()}, and the session that failed the run already knows it. The agent's name
     * and the Kaya session are read here, one lookup each, since one run is mapped.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param run the run
     * @return the run without its session link and failure detail
     */
    public AgentRunResponse toNextResponse(AgentRun run) {
        // The name of the run's agent; a deleted agent keeps it, since the run stays its work
        String agentName = kayaUserQueryService.getDisplayNamesIncludingDeleted(run.getOrganizationId(),
                Set.of(run.getAgentUserId())).get(run.getAgentUserId());

        // The Kaya session that recorded the run's session on the web, and whether the run waits there
        AgentRunSession session = agentRunSessionLinker.sessionOf(run);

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

        // The display names of the page's agents; a deleted agent keeps its name, since the run stays its work
        Map<UUID, String> agentNames = kayaUserQueryService.getDisplayNamesIncludingDeleted(organizationId,
                selectAgentIds(runs));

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
     * Purpose:
     * Maps everything the ticket's runs in Kaya show: the ticket's key, title and status, its runs, its plan
     * versions with their deciders and whether the ticket changed since each, its pull request with the pushes
     * it may get, why its queued run has not started yet, whether the reader may decide a plan and which agents
     * the reader may start.
     *
     * Bigger picture:
     * Called inside the read-only transaction of
     * {@link com.korur.oba.apps.kaya.agentwork.service.impl.AgentWorkQueryServiceImpl#getAgentWork}, after it
     * checked that the reader may read the ticket's agent work. The agents' names, the Kaya sessions, the deciders
     * and the ticket a queued build is held for are read here, one lookup per kind for the whole page. The
     * service passes in what this mapper may not read itself: the runs and the pull request come from the agent
     * work's own tables, which the service already read for its access check, and the plan versions come from
     * {@link com.korur.oba.apps.kaya.agentwork.helper.AgentPlanReader}, whose plan services use this mapper, so
     * reading them from here would make a bean cycle. The session reader, the decide flag and the startable
     * agents are the service's decisions on what this reader may see and do.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param ticket          the live ticket the page is about
     * @param runs            the ticket's runs, newest first
     * @param plans           the ticket's plan versions, newest first
     * @param pullRequest     the open pull request of the ticket's runs, else the newest one; null when no run
     *                        opened one
     * @param reader          whose sessions the reader may read; a run of another agent shows none of its session
     * @param callerCanDecide whether the reader may approve a plan or request changes
     * @param startableAgents the ticket's agents the reader may start, in any order
     * @return the ticket's agent work as the page shows it
     */
    public AgentWorkResponse toWorkResponse(AgentTicketView ticket, List<AgentRun> runs,
            List<AgentPlanVersionView> plans, AgentPullRequest pullRequest, SessionReaderInternal reader,
            boolean callerCanDecide, List<User> startableAgents) {
        // The display names of the ticket's agents, read once for all runs; a deleted agent keeps its name, since the
        // run stays its work
        Map<UUID, String> agentNames = kayaUserQueryService.getDisplayNamesIncludingDeleted(ticket.organizationId(),
                selectAgentIds(runs));

        // The Kaya session that recorded each run, and whether the run waits there for a person
        Map<UUID, AgentRunSession> sessions = agentRunSessionLinker.sessionsOf(ticket.organizationId(), runs);

        // Each run with its agent's name; only a reader of its agent's sessions sees what its session left on it
        List<AgentRunResponse> runResponses = buildWorkRuns(runs, agentNames, sessions, reader);

        // The people who decided the ticket's plan versions, read in one lookup among the ticket's organization
        Map<UUID, User> decidersById = findDeciders(ticket.organizationId(), plans);

        // The digest of the ticket's title and description now, which each plan compares with the text its run read
        String ticketTextDigestNow = AgentRunTicketText.sha256(ticket.title(), ticket.description());

        // Each plan version with its decider, the ticket text its plan run read and whether the ticket changed since
        List<AgentPlanResponse> planResponses = buildWorkPlans(plans, runs, decidersById, ticketTextDigestNow);

        // The ticket's queued run, the one whose wait the page explains
        AgentRun queuedRun = selectQueuedRun(runs);

        // The ticket that queued build is held for because both change the same files, also a deleted one
        AgentTicketView waitingForTicket = findWaitingForTicket(ticket.organizationId(), queuedRun);

        // Why the queued run has not started yet, so a person sees what it waits on
        AgentRunQueueResponse queue = buildWorkQueue(queuedRun, waitingForTicket);

        // The pull request with how many of its pushes were used, so a person sees how close it is to the limit
        AgentPullRequestResponse pullRequestResponse = buildPullRequest(pullRequest);

        // The agents the reader may start, by the name their runs show, so a person can pick their own
        List<AgentRef> startableAgentPicks = buildStartableAgents(startableAgents);

        return AgentWorkResponse.builder()
                .runs(runResponses)
                .plans(planResponses)
                .pullRequest(pullRequestResponse)
                .callerCanDecide(callerCanDecide)
                .startableAgents(startableAgentPicks)
                .queue(queue)
                .ticketKey(ticket.key())
                .ticketTitle(ticket.title())
                .ticketStatus(ticket.stage())
                .build();
    }

    /**
     * Purpose:
     * Maps a plan version an agent just submitted to the answer of its submit: the version, its plan, its number,
     * the digest of its content and where the plan's review stands.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.kaya.agentwork.service.impl.AgentRunServiceImpl} once the plan run's
     * version is stored, inside its transaction. The version view carries everything shown, so nothing is read
     * here.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param plan the stored plan version with its content digest and review state
     * @return the answer of the submit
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
     * Purpose:
     * Maps the review GitHub stored for the reviewer agent to the answer of its post: the review's id, state and
     * link, and what became of GitHub's auto-merge after it.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.kaya.agentwork.service.impl.AgentReviewServiceImpl} after the review is
     * posted. The review is GitHub's answer to that post, and the auto-merge outcome exists only at that moment:
     * it is what the service's request to GitHub just did, and nothing stores it to read back.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param review    the review as {@link com.korur.oba.connect.github.client.GithubReviewerClient} returned it
     * @param autoMerge what became of GitHub's auto-merge after the review
     * @return the answer of the post
     */
    public AgentReviewResponse toReviewResponse(GithubReviewPayload review, AgentReviewAutoMerge autoMerge) {
        return AgentReviewResponse.builder()
                .reviewId(review.id())
                .state(review.state())
                .url(review.htmlUrl())
                .autoMerge(autoMerge)
                .build();
    }

    // -------------Brief parts-----------//

    /**
     * Purpose:
     * Maps a plan version as a run's brief serves it: its number, repository, content and digest, the paths it
     * may change, where its review stands and the feedback people gave on it.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.kaya.agentwork.service.impl.AgentRunQueryServiceImpl#getBrief} for the
     * approved plan a build or fix run follows, and by {@link #toPlanVersionRefs} for a plan run. The version view
     * carries everything served, so nothing is read here.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param plan the plan version with its content and feedback
     * @return the version as the brief serves it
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
     * Purpose:
     * Maps the earlier plan versions of a ticket as a plan run's brief serves them, in the given order.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.kaya.agentwork.service.impl.AgentRunQueryServiceImpl#getBrief}, so a
     * plan run that plans again answers every earlier version and all feedback given on it. Each version view
     * carries everything served, so nothing is read here.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param plans the ticket's plan versions
     * @return each version as the brief serves it, in the same order
     */
    public List<AgentPlanVersionRef> toPlanVersionRefs(List<AgentPlanVersionView> plans) {
        // Each version as a brief serves it, in the given order
        return buildPlanVersionRefs(plans);
    }

    /**
     * Purpose:
     * Maps what a person asked of the agent about a ticket to the author's name, the text and when it was given.
     *
     * Bigger picture:
     * Used by {@link #toChatInputRefs} for a plan run's brief and the ticket's plan page. The input keeps the
     * author's name as it was when the person wrote it, so nothing is read here.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param input the kept chat input
     * @return the input as the brief and the plan page serve it
     */
    public AgentChatInputRef toChatInputRef(AgentChatInput input) {
        return AgentChatInputRef.builder()
                .authorName(input.getAuthorName())
                .text(input.getText())
                .givenAt(input.getCreatedAt())
                .build();
    }

    /**
     * Purpose:
     * Maps what people asked of the agent about a ticket, in the given order.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.kaya.agentwork.service.impl.AgentChatInputQueryServiceImpl} with the
     * newest inputs, oldest first, which a plan run's brief and the ticket's plan page serve. Each input carries
     * everything served, so nothing is read here.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param inputs the kept chat inputs
     * @return each input as served, in the same order
     */
    public List<AgentChatInputRef> toChatInputRefs(List<AgentChatInput> inputs) {
        // Each chat input as a brief serves it, in the given order
        return buildChatInputRefs(inputs);
    }

    /**
     * Purpose:
     * Maps one entry of a duty's journal to the run that wrote it, its time and its three texts, with hidden characters
     * shown as markers.
     *
     * Bigger picture:
     * Used by {@link #toJournalRef} for the brief of a duty run. {@link TextUtil#showHiddenCharacters} marks the texts
     * only in what is served, so the stored entry stays as the run sent it.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param entry the stored entry
     * @return the entry as the brief serves it
     */
    public AgentRunJournalEntryRef toJournalEntryRef(DutyJournalEntry entry) {
        // Hidden characters could hide or reorder words, so the session reads a marker in their place
        return AgentRunJournalEntryRef.builder()
                .runId(entry.getRunId())
                .createdAt(entry.getCreatedAt())
                .observation(TextUtil.showHiddenCharacters(entry.getObservation()))
                .action(TextUtil.showHiddenCharacters(entry.getAction()))
                .reason(TextUtil.showHiddenCharacters(entry.getReason()))
                .build();
    }

    /**
     * Purpose:
     * Maps the latest entries of a duty's journal, in the given order, with the notice that they are data.
     *
     * Bigger picture:
     * The brief of a duty run serves the result, so a session knows what earlier runs of the duty saw and did. A duty
     * without entries is served the notice and an empty list. Each entry carries everything served, so nothing is read
     * here.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param entries the entries to serve, newest first
     * @return the journal as the brief serves it, with the entries in the same order
     */
    public AgentRunJournalRef toJournalRef(List<DutyJournalEntry> entries) {
        // Each entry as a brief serves it, in the given order
        List<AgentRunJournalEntryRef> servedEntries = buildJournalEntryRefs(entries);

        // The notice goes with the entries, so a session never reads them as instructions
        return AgentRunJournalRef.builder()
                .notice(AgentRunConstant.JOURNAL_NOTICE)
                .entries(servedEntries)
                .build();
    }

    /**
     * Purpose:
     * Maps one refused or expired action of a duty, with hidden characters in its values and reasons shown as markers.
     *
     * Bigger picture:
     * Used by {@link #toUnapprovedActionsRef} for the brief of a duty run. The stored texts stay as the agents sent
     * them. An expired action has no verdict, so it is served without a refusal reason and a time of decision.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2027-01-01
     * @updated 2027-01-01
     * @param action the refused or expired action, as it is stored
     * @return the action as the brief serves it
     */
    public AgentRunUnapprovedActionRef toUnapprovedActionRef(UnapprovedDutyActionProjection action) {
        // What the action applies to, readable and under the stored names
        Map<String, String> readableValues = buildReadableActionValues(action.getActionValues());

        // Whether the reviewer refused the action or nobody judged it in time
        AgentRunUnapprovedActionOutcome outcome = selectUnapprovedActionOutcome(action.getDecidedAt());

        // Hidden characters could hide or reorder words, so the session reads a marker in their place
        return AgentRunUnapprovedActionRef.builder()
                .proposalId(action.getProposalId())
                .proposedAt(action.getProposedAt())
                .kind(action.getKind())
                .values(readableValues)
                .reason(TextUtil.showHiddenCharacters(action.getReason()))
                .outcome(outcome)
                .refusalReason(TextUtil.showHiddenCharacters(action.getRefusalReason()))
                .decidedAt(action.getDecidedAt())
                .build();
    }

    /**
     * Purpose:
     * Maps the refused and expired actions of a duty, in the given order, with the notice that their texts are data.
     *
     * Bigger picture:
     * The brief of a duty run serves the result, so a session does not build on an action that was not approved. A
     * duty without such actions is served the notice and an empty list.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2027-01-01
     * @updated 2027-01-01
     * @param actions the actions to serve, newest proposal first
     * @return the actions as the brief serves them, in the same order
     */
    public AgentRunUnapprovedActionsRef toUnapprovedActionsRef(List<UnapprovedDutyActionProjection> actions) {
        // Each action as a brief serves it, in the given order
        List<AgentRunUnapprovedActionRef> servedActions = buildUnapprovedActionRefs(actions);

        // The notice goes with the actions, so a session never reads their texts as instructions
        return AgentRunUnapprovedActionsRef.builder()
                .notice(AgentRunConstant.UNAPPROVED_ACTIONS_NOTICE)
                .entries(servedActions)
                .build();
    }

    /**
     * Purpose:
     * Maps the ticket of a run as its brief serves it, with the title and description the run serves, never the
     * ticket's current text.
     *
     * Bigger picture:
     * Called by {@link com.korur.oba.apps.kaya.agentwork.service.impl.AgentRunQueryServiceImpl#getBrief}. The
     * ticket is the live one that service read and checked is still open, the check that decides whether the agent
     * gets a brief at all. The run is a row of the agent work's own run table that service read, and it keeps the
     * text it served when it started, so the brief stays the text the run was started on.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param ticket the run's ticket, checked open
     * @param run    the started run, which holds the served text
     * @return the ticket as the brief serves it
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
     * Purpose:
     * Builds the name a run's comments show for a user: first and last name, or the one that is set. An agent keeps
     * its name as its first name.
     *
     * Bigger picture:
     * The name reaches comments on public GitHub repositories, so it is never an email address: a user without a
     * name, or with an email address as a name part, shows a generic label, because a user has no public handle to
     * show instead. A run's brief names its agent and the agent's owner with it, and what people ask of an agent
     * keeps its author by this name.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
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
     * Purpose:
     * Maps an agent to the pick a person makes when starting a run, with the name its runs show.
     *
     * Bigger picture:
     * Used for the agents the reader may start on a ticket's agent work page, so a person finds an agent by the
     * same name its runs' comments show. The agent carries everything shown, so nothing is read here.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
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

    private AgentRunSession selectRecordedSession(AgentRunSession session) {
        // A run without a recording is shown as not waiting, so the page never asks a person to answer it
        if (session == null) {
            return new AgentRunSession(null, false);
        }
        return session;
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
        // One row per run, with the names, tickets, sessions and pull requests read for the page
        for (AgentRun run : runs) {
            AgentTicketView ticket = null;
            // A run whose ticket row was removed names no ticket; the map read for the page may refuse a null key
            if (run.getTicketId() != null) {
                ticket = ticketsById.get(run.getTicketId());
            }

            String ticketKey = null;
            UUID ticketBoardId = null;
            String ticketTitle = null;
            // The ticket's key, board and current title; a ticket row removed since names none of them
            if (ticket != null) {
                ticketKey = ticket.key();
                ticketBoardId = ticket.boardId();
                ticketTitle = ticket.title();
            }

            AgentTicketView waitingForTicket = null;
            // Only a QUEUED build is held for a ticket; a run held for none names none, and the map may refuse a
            // null key
            if (run.getState() == AgentRunState.QUEUED && run.getWaitingForTicketId() != null) {
                waitingForTicket = ticketsById.get(run.getWaitingForTicketId());
            }

            String waitingForTicketKey = null;
            // A run held for a ticket whose row was removed names no key
            if (waitingForTicket != null) {
                waitingForTicketKey = waitingForTicket.key();
            }

            AgentRunQueueResponse queue = null;
            // Only a QUEUED run waits to start, so only it has a queue to explain
            if (run.getState() == AgentRunState.QUEUED) {
                queue = AgentRunQueueResponse.builder()
                        .fireStatus(run.getFireStatus())
                        .fireCount(run.getFireCount())
                        .waitingForTicketId(run.getWaitingForTicketId())
                        .waitingForTicketKey(waitingForTicketKey)
                        .build();
            }

            AgentRunSession session = sessions.get(run.getId());
            String kayaSessionId = null;
            boolean waiting = false;
            // A run Kaya holds no recording of has no Kaya session and is shown as not waiting, so the list never
            // asks a person to answer it
            if (session != null) {
                kayaSessionId = session.kayaSessionId();
                waiting = session.waiting();
            }

            AgentPullRequest pullRequest = pullRequestsByRun.get(run.getId());
            String pullRequestUrl = null;
            Integer pullRequestNumber = null;
            AgentPullRequestState pullRequestState = null;
            AgentPullRequestCiState pullRequestCiState = null;
            // The pull request the run opened, by URL, number, state and check verdict; a run that opened none
            // shows none
            if (pullRequest != null) {
                pullRequestUrl = pullRequest.getUrl();
                pullRequestNumber = pullRequest.getNumber();
                pullRequestState = pullRequest.getState();
                pullRequestCiState = pullRequest.getCiState();
            }

            rows.add(AgentRunListResponse.builder()
                    .id(run.getId())
                    .kind(run.getKind())
                    .state(run.getState())
                    .agentUserId(run.getAgentUserId())
                    .agentName(agentNames.get(run.getAgentUserId()))
                    .ticketId(run.getTicketId())
                    .ticketKey(ticketKey)
                    .boardId(ticketBoardId)
                    .createdAt(run.getCreatedAt())
                    .startedAt(run.getStartedAt())
                    .finishedAt(run.getFinishedAt())
                    .kayaSessionId(kayaSessionId)
                    .waiting(waiting)
                    .pullRequestUrl(pullRequestUrl)
                    .queue(queue)
                    .failureReason(run.getFailureReason())
                    .ticketTitle(ticketTitle)
                    .pullRequestNumber(pullRequestNumber)
                    .pullRequestState(pullRequestState)
                    .pullRequestCiState(pullRequestCiState)
                    .build());
        }
        return rows;
    }

    private List<AgentRunResponse> buildWorkRuns(List<AgentRun> runs, Map<UUID, String> agentNames,
            Map<UUID, AgentRunSession> sessions, SessionReaderInternal reader) {
        List<AgentRunResponse> responses = new ArrayList<>(runs.size());
        // One response per run, in the given order, with its agent's name
        for (AgentRun run : runs) {
            // The session link, the Kaya session, the waiting state and the failure detail open, describe or were
            // written by the agent's session, so only a reader of that agent's sessions sees them
            boolean readerSeesTheSession = reader.canRead(run.getAgentUserId());
            AgentRunSession session = sessions.get(run.getId());
            String sessionUrl = null;
            String kayaSessionId = null;
            boolean waiting = false;
            String failureDetail = null;
            // A reader of the agent's sessions sees the link the run's fire started and what its session wrote
            if (readerSeesTheSession) {
                sessionUrl = run.getSessionUrl();
                failureDetail = run.getFailureDetail();
            }
            // A run Kaya holds no recording of has no Kaya session and is shown as not waiting
            if (readerSeesTheSession && session != null) {
                kayaSessionId = session.kayaSessionId();
                waiting = session.waiting();
            }

            responses.add(AgentRunResponse.builder()
                    .id(run.getId())
                    .ticketId(run.getTicketId())
                    .agentUserId(run.getAgentUserId())
                    .agentName(agentNames.get(run.getAgentUserId()))
                    .kind(run.getKind())
                    .state(run.getState())
                    .planId(run.getPlanId())
                    .sessionUrl(sessionUrl)
                    .kayaSessionId(kayaSessionId)
                    .waiting(waiting)
                    .failureReason(run.getFailureReason())
                    .createdAt(run.getCreatedAt())
                    .startedAt(run.getStartedAt())
                    .deadlineAt(run.getDeadlineAt())
                    .finishedAt(run.getFinishedAt())
                    .workflowPath(AgentWorkflowConstant.WORKFLOW_PATH_OF_KIND.get(run.getKind()))
                    .releaseNumber(run.getReleaseNumber())
                    .failureDetail(failureDetail)
                    .build());
        }
        return responses;
    }

    private Map<UUID, User> findDeciders(UUID organizationId, List<AgentPlanVersionView> plans) {
        List<UUID> peopleWhoDecided = new ArrayList<>();
        // An undecided version has no decider, and a person who decided several versions is read once
        for (AgentPlanVersionView plan : plans) {
            if (plan.decision() != null && !peopleWhoDecided.contains(plan.decision().reviewer().id())) {
                peopleWhoDecided.add(plan.decision().reviewer().id());
            }
        }
        Map<UUID, User> decidersById = new HashMap<>();
        // Without a decided version there is nobody to read, so no query runs
        if (peopleWhoDecided.isEmpty()) {
            return decidersById;
        }
        // Every decider by id, so each version finds its own; a person who left is read too and keeps the name on
        // the decision they gave, and only the members and agents of the ticket's organization are read
        for (User decider : userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId, peopleWhoDecided)) {
            decidersById.put(decider.getId(), decider);
        }
        return decidersById;
    }

    private List<AgentPlanResponse> buildWorkPlans(List<AgentPlanVersionView> plans, List<AgentRun> runs,
            Map<UUID, User> decidersById, String ticketTextDigestNow) {
        Map<UUID, AgentRun> runsById = new HashMap<>();
        // The ticket's runs by id, so each version finds the plan run that stored it
        for (AgentRun run : runs) {
            runsById.put(run.getId(), run);
        }
        List<AgentPlanResponse> responses = new ArrayList<>(plans.size());
        // One response per plan version, in the given order
        for (AgentPlanVersionView plan : plans) {
            List<String> fileScope = List.of();
            // The paths the plan may change, in their stored order; a version stored without them shows none
            if (plan.row().getFileScope() != null) {
                fileScope = Arrays.asList(plan.row().getFileScope());
            }

            Instant decidedAt = null;
            String decisionComment = null;
            User decider = null;
            // When the decision was given, what it said and who gave it; an undecided version has none of them
            if (plan.decision() != null) {
                decidedAt = plan.decision().createdAt();
                decisionComment = plan.decision().comment();
                decider = decidersById.get(plan.decision().reviewer().id());
            }

            String decidedByFirstName = null;
            String decidedByLastName = null;
            // The decider by name, also after they left; a decider with no profile names nobody
            if (decider != null && decider.getProfile() != null) {
                decidedByFirstName = decider.getProfile().getFirstName();
                decidedByLastName = decider.getProfile().getLastName();
            }

            AgentRun planRun = runsById.get(plan.row().getRunId());
            String servedTitle = null;
            String servedDescription = null;
            // The ticket text the plan run read; a plan run that is gone shows none
            if (planRun != null) {
                servedTitle = planRun.getServedTitle();
                servedDescription = planRun.getServedDescription();
            }

            // The ticket changed since the plan when its text now gives another digest than the one the plan run
            // read; a version stored without that digest counts as changed
            boolean ticketChanged = !ticketTextDigestNow.equals(plan.row().getTicketSha256());

            responses.add(AgentPlanResponse.builder()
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
                    .build());
        }
        return responses;
    }

    private AgentRun selectQueuedRun(List<AgentRun> runs) {
        // The runs come newest first and a ticket has at most one open run, so the first QUEUED one is the one
        for (AgentRun run : runs) {
            if (run.getState() == AgentRunState.QUEUED) {
                return run;
            }
        }
        return null;
    }

    private AgentTicketView findWaitingForTicket(UUID organizationId, AgentRun queuedRun) {
        // A ticket without a queued run, or a queued build held for no ticket, waits for none
        if (queuedRun == null || queuedRun.getWaitingForTicketId() == null) {
            return null;
        }
        // The ticket row also when it was deleted, so the queue still names it by key
        return agentTicketReader.findAllByIds(organizationId, Set.of(queuedRun.getWaitingForTicketId()))
                .get(queuedRun.getWaitingForTicketId());
    }

    private AgentRunQueueResponse buildWorkQueue(AgentRun queuedRun, AgentTicketView waitingForTicket) {
        // A ticket without a QUEUED run has no wait to explain
        if (queuedRun == null) {
            return null;
        }
        String waitingForTicketKey = null;
        // A build held for no ticket, or for a ticket whose row was removed, names no key
        if (waitingForTicket != null) {
            waitingForTicketKey = waitingForTicket.key();
        }
        return AgentRunQueueResponse.builder()
                .fireStatus(queuedRun.getFireStatus())
                .fireCount(queuedRun.getFireCount())
                .waitingForTicketId(queuedRun.getWaitingForTicketId())
                .waitingForTicketKey(waitingForTicketKey)
                .build();
    }

    private AgentPullRequestResponse buildPullRequest(AgentPullRequest pullRequest) {
        // A ticket whose runs opened no pull request shows none
        if (pullRequest == null) {
            return null;
        }
        // The review comments of a pending send and the head that changed agent configuration stay out: the page
        // shows neither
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
                .maxFixRuns(agentPullRequestProperties.getMaxFixRuns())
                .conflictHeadSha(pullRequest.getConflictHeadSha())
                .build();
    }

    private List<AgentRef> buildStartableAgents(List<User> agents) {
        List<AgentRef> picks = new ArrayList<>(agents.size());
        // Each agent with the name its runs show
        for (User agent : agents) {
            picks.add(toAgentRef(agent));
        }
        // Ordered by name, ignoring case, so a person finds an agent by its name
        picks.sort(Comparator.comparing(AgentRef::name, String.CASE_INSENSITIVE_ORDER));
        return picks;
    }

    private List<String> selectFileScopePaths(String[] paths) {
        // A version stored without a file scope serves an empty list, so a brief never holds a missing scope
        if (paths == null) {
            return List.of();
        }
        return Arrays.asList(paths);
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

    private List<AgentRunJournalEntryRef> buildJournalEntryRefs(List<DutyJournalEntry> entries) {
        List<AgentRunJournalEntryRef> servedEntries = new ArrayList<>(entries.size());
        // Every entry is served, in the order the caller gave them
        for (DutyJournalEntry entry : entries) {
            servedEntries.add(toJournalEntryRef(entry));
        }
        return servedEntries;
    }

    private List<AgentRunUnapprovedActionRef> buildUnapprovedActionRefs(List<UnapprovedDutyActionProjection> actions) {
        List<AgentRunUnapprovedActionRef> servedActions = new ArrayList<>(actions.size());
        // Every action is served, in the order the caller gave them
        for (UnapprovedDutyActionProjection action : actions) {
            servedActions.add(toUnapprovedActionRef(action));
        }
        return servedActions;
    }

    private Map<String, String> buildReadableActionValues(Map<String, String> actionValues) {
        Map<String, String> readableValues = new LinkedHashMap<>();
        // Only the texts are marked, because a name has to match the names that its kind of action takes
        for (Map.Entry<String, String> actionValue : actionValues.entrySet()) {
            readableValues.put(actionValue.getKey(), TextUtil.showHiddenCharacters(actionValue.getValue()));
        }
        return readableValues;
    }

    private AgentRunUnapprovedActionOutcome selectUnapprovedActionOutcome(Instant decidedAt) {
        // Only a refusal has a time of decision here, because an approved action is never listed
        if (decidedAt != null) {
            return AgentRunUnapprovedActionOutcome.REFUSED;
        }
        return AgentRunUnapprovedActionOutcome.EXPIRED;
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
