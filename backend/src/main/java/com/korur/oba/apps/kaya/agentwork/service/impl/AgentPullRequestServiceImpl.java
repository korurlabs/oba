package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentPullRequestConstant;
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestCiState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.event.AgentRunFireRequestedEvent;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunTicketReporter;
import com.korur.oba.apps.kaya.agentwork.helper.CiVerdict;
import com.korur.oba.apps.kaya.agentwork.properties.AgentPullRequestProperties;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestDeliveryRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentPullRequestService;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunService;
import com.korur.oba.connect.github.client.GithubApprovalsClient;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.dto.GithubPullRequestFileListPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.enums.GithubPullRequestState;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.helper.AgentConfigPathMatcher;

import static com.korur.oba.apps.kaya.agentwork.constant.service.AgentPullRequestServiceLogConstant.*;

/**
 * Implementation of the loop on the pull requests agent runs opened.
 *
 * GitHub is read outside any transaction, and each change is a short transaction that locks the
 * pull request's row and checks again what the read assumed: the state, the head and that no run
 * is open on the ticket. A change that no longer fits is dropped, and the next delivery or sweep
 * reads the pull request again.
 *
 * The methods that apply a GitHub delivery or a sweep's reading never join a caller's transaction,
 * for two reasons. {@link #applyWorkflowRun} and {@link #reconcile} read GitHub over HTTP between
 * their change steps: inside a caller's transaction, the pull request's row lock and a database
 * connection would be held while GitHub answers, and a step that already applied would roll back
 * when a later read fails. {@link #applyPush} and {@link #applyClose} read nothing from GitHub,
 * but their change step must commit when it returns: the {@link TransactionTemplate} joins a
 * transaction that is already open, so inside a caller's transaction the change and the delivery
 * ID recorded with it would wait for the caller's commit, and a waiting run the change frees would
 * be fired only then.
 *
 * CI is judged only while no run is open on the ticket, so a run's own pushes never move the
 * ticket to review in the middle of the run. The sweeper judges the head once the run has ended.
 *
 * The sweep also lists the changed files of each open pull request and records a head that changes
 * agent configuration, on which the agent's pushes are refused until a later head changes none.
 */
@Service
@RequiredArgsConstructor
public class AgentPullRequestServiceImpl implements AgentPullRequestService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentPullRequestServiceImpl.class);

    private final AgentPullRequestRepository agentPullRequestRepository;
    private final AgentPullRequestDeliveryRepository agentPullRequestDeliveryRepository;
    private final AgentRunRepository agentRunRepository;
    private final AgentRunService agentRunService;
    private final AgentPullRequestProperties agentPullRequestProperties;
    private final AgentRunTicketReporter agentRunTicketReporter;
    private final GithubClient githubClient;
    private final GithubApprovalsClient githubApprovalsClient;
    private final AgentConfigPathMatcher agentConfigPathMatcher;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final LoggingService loggingService;
    private final EntityManager entityManager;

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public boolean applyPush(UUID organizationId, String deliveryId, String repositoryFullName, int number,
                             String before, String headSha) {
        Optional<UUID> id = agentPullRequestRepository.findIdOf(organizationId, repositoryFullName, number);
        return id.isPresent() && movedHead(id.get(), deliveryId, before, headSha);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public boolean applyClose(UUID organizationId, String deliveryId, String repositoryFullName, int number,
                              boolean merged) {
        Optional<UUID> id = agentPullRequestRepository.findIdOf(organizationId, repositoryFullName, number);
        return id.isPresent() && ended(id.get(), deliveryId, merged);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void applyWorkflowRun(UUID organizationId, String deliveryId, String repositoryFullName, String headSha) {
        if (headSha == null || !githubClient.isEnabledFor(organizationId)) {
            return;
        }
        for (UUID id : agentPullRequestRepository.findIdsByHead(organizationId, repositoryFullName, headSha,
                AgentPullRequestState.OPEN)) {
            judgeCi(id, deliveryId);
        }
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void reconcile(UUID pullRequestId) {
        Optional<AgentPullRequest> found = agentPullRequestRepository.findById(pullRequestId);
        // A merged or closed pull request was settled already, and GitHub may be read only for the
        // organization the integration is set up for.
        if (found.isEmpty() || found.get().getState() != AgentPullRequestState.OPEN
                || !githubClient.isEnabledFor(found.get().getOrganizationId())) {
            return;
        }
        AgentPullRequest snapshot = found.get();
        Optional<GithubPullRequestPayload> onGithub =
                githubClient.getPullRequest(snapshot.getRepositoryFullName(), snapshot.getNumber());
        // GitHub has no pull request with this number in the repository any more. The row is left open and
        // the warning tells a person to look; the next sweep reads it again.
        if (onGithub.isEmpty()) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, PULL_REQUEST_GONE_ON_GITHUB, pullRequestId,
                    snapshot.getRepositoryFullName(), snapshot.getNumber());
            return;
        }
        // The pull request ended on GitHub but its webhook never reached Kaya: it ends here the same way the
        // delivery would have ended it, and an ended pull request has no head or CI left to follow.
        GithubPullRequestState state = onGithub.get().state();
        if (state == GithubPullRequestState.MERGED || state == GithubPullRequestState.CLOSED) {
            ended(pullRequestId, null, state == GithubPullRequestState.MERGED);
            return;
        }
        // A push whose webhook never reached Kaya or was dropped as out of order: GitHub shows another head
        // than the one recorded. A sweep has no delivery ID and settles the head GitHub shows, counted as one
        // push however many pushes it took; a webhook that arrives later no longer starts from the recorded
        // head and is dropped.
        String headSha = onGithub.get().headSha();
        if (headSha != null && !headSha.equalsIgnoreCase(snapshot.getHeadSha())) {
            movedHead(pullRequestId, null, null, headSha);
        }
        // A finished workflow run's webhook can be missed as well, so each sweep also judges the head; this
        // reads GitHub only while the head still waits for its verdict.
        judgeCi(pullRequestId, null);
        // GitHub sends no event when a push to the base branch puts the pull request in conflict, so this
        // read is where Kaya finds out. GitHub answers null while it still computes mergeable after a push;
        // only a definite false counts, and a null is read again by the next sweep. A head reported before
        // is skipped here, so the sweep does not report it on every pass. The reports run after the head and
        // the CI verdict, so a check run post that fails and is thrown never keeps those from being applied.
        if (headSha != null && Boolean.FALSE.equals(onGithub.get().mergeable())
                && !headSha.equalsIgnoreCase(snapshot.getConflictHeadSha())) {
            reportConflict(snapshot, headSha);
        }
        // Every sweep reads the changed files of the current head, so the head linked when the run finished,
        // a head a webhook moved and a head whose read failed before are all checked within one sweep. It
        // runs after the conflict report: a file listing that keeps failing must not keep conflicts
        // unreported, while a conflict check post that fails delays this check by one sweep only.
        if (headSha != null) {
            checkAgentConfiguration(snapshot, headSha);
        }
    }

    // ── Changes, each in its own transaction ────────────────────────────────

    private boolean movedHead(UUID id, String deliveryId, String before, String headSha) {
        Boolean moved = transactionTemplate.execute((TransactionStatus status) -> {
            AgentPullRequest pullRequest = lockOpen(id);
            // Nothing moved when the pull request is no longer open, GitHub named no head, or the head is the
            // one already recorded (the webhook and a sweep can both report the same push, and it counts once).
            if (pullRequest == null || headSha == null || headSha.equalsIgnoreCase(pullRequest.getHeadSha())) {
                return false;
            }
            // A webhook push applies only on top of the head Kaya recorded. A delivery that arrives after a
            // later push, one sent again after the head moved on, and an "opened" delivery, which names no
            // earlier head, would otherwise move the head to a commit that is no longer the tip or count a push
            // twice. It is left to the sweep, which reads the head from GitHub.
            if (deliveryId != null && (before == null || !before.equalsIgnoreCase(pullRequest.getHeadSha()))) {
                loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PUSH_OUT_OF_ORDER, id, deliveryId, before, headSha,
                        pullRequest.getHeadSha());
                return false;
            }
            // A delivery applied before is dropped even when it fits the recorded head again, as after a
            // force-push back to an earlier commit.
            if (!isFirstDelivery(pullRequest, deliveryId, GithubConstant.EVENT_PULL_REQUEST)) {
                return false;
            }
            // A new head starts CI over: the verdict on the old commit no longer holds, and the wait for a
            // first workflow run on the new one counts from now.
            pullRequest.setHeadSha(headSha);
            pullRequest.setHeadPushedAt(clock.instant());
            pullRequest.setCiState(AgentPullRequestCiState.PENDING);
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, HEAD_MOVED, id, pullRequest.getNumber(), headSha);
            // Every push GitHub reports after the pull request was linked counts once: the delivery check
            // above drops a redelivery, and the count lives here, so a rebuilt cloud VM cannot reset it.
            pullRequest.setFixRunsUsed(pullRequest.getFixRunsUsed() + 1);
            // The ticket moves back to TODO only on the push that reaches the cap, so a push after it does
            // not move the ticket or comment again; a ticket a person moved on meanwhile stays where it is.
            if (pullRequest.getFixRunsUsed() == agentPullRequestProperties.getMaxFixRuns()) {
                loggingService.info(LOG_PREFIX, LogLayer.SERVICE, FIX_CAP_REACHED, id, pullRequest.getNumber(),
                        pullRequest.getFixRunsUsed());
                // The ticket is moved and commented in the agent's name; when the run that opened the pull
                // request is gone, there is no name to write in and only the log above records the cap.
                agentOf(pullRequest).ifPresent((UUID agentUserId) -> {
                    agentRunTicketReporter.move(pullRequest.getOrganizationId(), pullRequest.getTicketId(),
                            agentUserId, AgentPullRequestConstant.STATUSES_RESET_TO_TODO, AgentTicketStage.TODO);
                    agentRunTicketReporter.comment(pullRequest.getOrganizationId(), agentUserId,
                            pullRequest.getTicketId(), String.format(AgentPullRequestConstant.COMMENT_FIX_RUNS_USED,
                                    pullRequest.getNumber(), pullRequest.getFixRunsUsed()));
                });
            }
            // A push past the cap still counts, but the ticket went back to TODO on the push that reached it and
            // nothing else reacts: the cap bounds cost and is no security boundary, since the session's hook that
            // refuses such pushes can be bypassed. Each push past it warns, so a person sees which pull request
            // keeps getting pushes after its cap.
            if (pullRequest.getFixRunsUsed() > agentPullRequestProperties.getMaxFixRuns()) {
                loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, FIX_CAP_EXCEEDED, id, pullRequest.getNumber(),
                        pullRequest.getFixRunsUsed(), agentPullRequestProperties.getMaxFixRuns(),
                        pullRequest.getTicketId());
            }
            return true;
        });
        return Boolean.TRUE.equals(moved);
    }

    private boolean ended(UUID id, String deliveryId, boolean merged) {
        Boolean ended = transactionTemplate.execute((TransactionStatus status) -> {
            AgentPullRequest pullRequest = lockOpen(id);
            // Nothing to end when the pull request was ended already, by the webhook or an earlier sweep, or
            // when this delivery was applied before.
            if (pullRequest == null
                    || !isFirstDelivery(pullRequest, deliveryId, GithubConstant.EVENT_PULL_REQUEST)) {
                return false;
            }
            pullRequest.setState(merged ? AgentPullRequestState.MERGED : AgentPullRequestState.CLOSED);
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PULL_REQUEST_ENDED, id, pullRequest.getNumber(),
                    pullRequest.getState(), pullRequest.getTicketId());

            Optional<UUID> agentUserId = agentOf(pullRequest);
            // Closed without a merge: a run still queued or running on the ticket is cancelled, also when the
            // agent is gone, since the pull request it would work on is closed.
            if (!merged) {
                agentRunService.cancelOpenRuns(pullRequest.getOrganizationId(), pullRequest.getTicketId(),
                        AgentPullRequestConstant.REASON_PULL_REQUEST_CLOSED);
            }
            // The ticket is moved and commented in the agent's name, so without the run's agent neither happens.
            if (agentUserId.isPresent()) {
                // Closed: the ticket goes back from IN_PROGRESS or IN_REVIEW to TODO, so a person picks it up
                // again. Merged: the status is left as it is, and only the comment reports the merge.
                if (!merged) {
                    agentRunTicketReporter.move(pullRequest.getOrganizationId(), pullRequest.getTicketId(),
                            agentUserId.get(), AgentPullRequestConstant.STATUSES_RESET_TO_TODO, AgentTicketStage.TODO);
                }
                agentRunTicketReporter.comment(pullRequest.getOrganizationId(), agentUserId.get(),
                        pullRequest.getTicketId(), String.format(merged ? AgentPullRequestConstant.COMMENT_MERGED
                                : AgentPullRequestConstant.COMMENT_CLOSED, pullRequest.getNumber()));
            }
            // Merged or closed, the pull request no longer changes its files, so build runs that waited on
            // those files may start now.
            endWaitsFor(pullRequest.getTicketId());
            return true;
        });
        return Boolean.TRUE.equals(ended);
    }

    /**
     * Reports merge conflicts on a head once: a failing check run on the head, which the agent's session
     * watching the pull request sees, and a comment on the ticket in the agent's name, which a person
     * reads also after the session has stopped watching.
     *
     * The head is recorded and the ticket commented in one transaction before the check run is posted,
     * so the comment never waits for GitHub to accept a check. A post that fails is thrown to the sweep,
     * which logs it as an error, and is not tried again for this head: the ticket comment already reports
     * the conflict, and posting again on every pass would repeat the same failure every few minutes.
     */
    private void reportConflict(AgentPullRequest snapshot, String headSha) {
        Boolean reported = transactionTemplate.execute((TransactionStatus status) -> {
            // GitHub was read without a lock. A push that came in since moved the head, and the next sweep
            // reads that head afresh; a sweep that ran in between may already have reported this head.
            AgentPullRequest pullRequest = lockOpen(snapshot.getId());
            if (pullRequest == null || !headSha.equalsIgnoreCase(pullRequest.getHeadSha())
                    || headSha.equalsIgnoreCase(pullRequest.getConflictHeadSha())) {
                return false;
            }
            // Recorded even when the agent is gone and no comment can be written, so the sweep does not
            // report the same head again on every pass.
            pullRequest.setConflictHeadSha(headSha);
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MERGE_CONFLICT_REPORTED, pullRequest.getId(),
                    pullRequest.getNumber(), headSha);
            agentOf(pullRequest).ifPresent((UUID agentUserId) -> agentRunTicketReporter.comment(
                    pullRequest.getOrganizationId(), agentUserId, pullRequest.getTicketId(),
                    String.format(AgentPullRequestConstant.COMMENT_MERGE_CONFLICT, pullRequest.getNumber(), headSha)));
            return true;
        });
        if (!Boolean.TRUE.equals(reported)) {
            return;
        }
        // Without the approvals App, the only App oba posts check runs as, the ticket comment is the whole
        // report.
        if (!githubApprovalsClient.isConfigured()) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONFLICT_CHECK_RUN_NOT_CONFIGURED, snapshot.getId(),
                    headSha);
            return;
        }
        githubApprovalsClient.createConflictCheckRun(snapshot.getRepositoryFullName(), headSha,
                snapshot.getId().toString());
    }

    /**
     * Records whether the current head of an open pull request changes agent configuration: the files
     * that steer the next agent working in the repository, such as its instructions, hooks and workflows.
     * An agent that could change them could widen what the next run of any agent may do, so a person
     * reviews such a change, and the agent's pushes to the pull request are refused from the head that
     * changes them until a later head changes none.
     *
     * A head that changes them is reported once: a comment on the ticket in the agent's name and a
     * failing check run on the head, which the agent's session watching the pull request sees. As with the
     * conflict report, the files are read without a lock, the head is recorded and the ticket commented in
     * one transaction, and the check run is posted after the commit. A post that fails is thrown to the
     * sweep, which logs it as an error, and is not tried again for this head: the record already refuses
     * the pushes and the comment already tells a person.
     */
    private void checkAgentConfiguration(AgentPullRequest snapshot, String headSha) {
        GithubPullRequestFileListPayload files = githubClient.listPullRequestFiles(snapshot.getRepositoryFullName(),
                snapshot.getNumber());
        List<String> paths = agentConfigPathMatcher.findAgentConfigPaths(files.files());
        // GitHub lists at most 3000 changed files of a pull request. A longer list may hide agent
        // configuration past its end, so it counts as changing it, and a person looks.
        boolean changesAgentConfiguration = !paths.isEmpty() || !files.complete();
        Boolean found = transactionTemplate.execute((TransactionStatus status) -> {
            // The files were read without a lock. A push that came in since moved the head, and the next sweep
            // reads the files of that head afresh.
            AgentPullRequest pullRequest = lockOpen(snapshot.getId());
            if (pullRequest == null || !headSha.equalsIgnoreCase(pullRequest.getHeadSha())) {
                return false;
            }
            if (!changesAgentConfiguration) {
                // A head that changes none lifts the refusal an earlier head set; there is nothing to report.
                if (pullRequest.getAgentConfigHeadSha() != null) {
                    pullRequest.setAgentConfigHeadSha(null);
                    loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AGENT_CONFIGURATION_CLEARED,
                            pullRequest.getId(), pullRequest.getNumber(), headSha);
                }
                return false;
            }
            // This head was reported before; the sweep reads it again on every pass but reports it once.
            if (headSha.equalsIgnoreCase(pullRequest.getAgentConfigHeadSha())) {
                return false;
            }
            // Recorded even when the agent is gone and no comment can be written, because the refusal of
            // the agent's pushes rests on this record and not on the comment.
            pullRequest.setAgentConfigHeadSha(headSha);
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, AGENT_CONFIGURATION_FOUND, pullRequest.getId(),
                    pullRequest.getNumber(), headSha, files.complete(), paths);
            agentOf(pullRequest).ifPresent((UUID agentUserId) -> agentRunTicketReporter.comment(
                    pullRequest.getOrganizationId(), agentUserId, pullRequest.getTicketId(),
                    String.format(AgentPullRequestConstant.COMMENT_AGENT_CONFIGURATION, pullRequest.getNumber(),
                            headSha)));
            return true;
        });
        if (!Boolean.TRUE.equals(found)) {
            return;
        }
        // Without the approvals App, the only App oba posts check runs as, the record and the ticket comment
        // are the whole report.
        if (!githubApprovalsClient.isConfigured()) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AGENT_CONFIGURATION_CHECK_RUN_NOT_CONFIGURED,
                    snapshot.getId(), headSha);
            return;
        }
        githubApprovalsClient.createAgentConfigurationCheckRun(snapshot.getRepositoryFullName(), headSha,
                snapshot.getId().toString());
    }

    /**
     * Judges the head of an open pull request once: a PENDING head is read on GitHub, and a verdict it
     * reaches is stored. A head already judged is left alone until a push moves it back to PENDING.
     */
    private void judgeCi(UUID id, String deliveryId) {
        Optional<AgentPullRequest> found = agentPullRequestRepository.findById(id);
        // Only an open pull request with a known head commit has CI to judge.
        if (found.isEmpty() || found.get().getState() != AgentPullRequestState.OPEN
                || found.get().getHeadSha() == null) {
            return;
        }
        AgentPullRequest snapshot = found.get();
        // While a run is open on the ticket, its agent may still push to this branch, and a verdict now could
        // move the ticket to review in the middle of the run. The sweeper judges the head once the run ended.
        if (hasOpenRun(snapshot.getTicketId())) {
            loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, CI_DEFERRED_RUN_OPEN, id, snapshot.getTicketId());
            return;
        }
        // Only a head that still waits for its verdict is read: GREEN, NONE and RED were reported on this
        // head already, and reading GitHub again would only repeat the ticket comment.
        if (snapshot.getCiState() != AgentPullRequestCiState.PENDING) {
            return;
        }
        String headSha = snapshot.getHeadSha();
        CiVerdict verdict = CiVerdict.of(githubClient.listWorkflowRuns(snapshot.getRepositoryFullName(), headSha),
                snapshot, pushedAt(snapshot), clock.instant(), agentPullRequestProperties.getCiMissingAfter());
        // Workflows still run on the head: the next finished workflow run or sweep reads it again.
        if (verdict.state() == AgentPullRequestCiState.PENDING) {
            return;
        }
        transactionTemplate.executeWithoutResult((TransactionStatus status) -> {
            // GitHub was read without a lock, so the verdict is stored only while the row still shows what
            // the read assumed: still open and PENDING on the same head, with no run open on the ticket. A
            // push or a run that came in between is judged by the next delivery or sweep instead.
            AgentPullRequest pullRequest = lockOpen(id);
            if (pullRequest == null || pullRequest.getCiState() != AgentPullRequestCiState.PENDING
                    || !headSha.equalsIgnoreCase(pullRequest.getHeadSha()) || hasOpenRun(pullRequest.getTicketId())
                    || !isFirstDelivery(pullRequest, deliveryId, GithubConstant.EVENT_WORKFLOW_RUN)) {
                return;
            }
            // The verdict moves and comments the ticket in the agent's name. Without the run's agent it is not
            // stored, so the head stays PENDING; agentOf has logged the missing run.
            Optional<UUID> agentUserId = agentOf(pullRequest);
            if (agentUserId.isEmpty()) {
                return;
            }
            applyVerdict(pullRequest, verdict.state(), agentUserId.get());
        });
    }

    // ── Steps inside a transaction ──────────────────────────────────────────

    private void applyVerdict(AgentPullRequest pullRequest, AgentPullRequestCiState verdict, UUID agentUserId) {
        // Every verdict is stored, RED included, so this head is not judged again until a push moves it back
        // to PENDING.
        pullRequest.setCiState(verdict);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CI_VERDICT, pullRequest.getId(), pullRequest.getNumber(),
                pullRequest.getHeadSha(), verdict);
        String comment;
        if (verdict == AgentPullRequestCiState.GREEN) {
            // CI passed on the head: the pull request is ready for a person's review.
            comment = String.format(AgentPullRequestConstant.COMMENT_CI_GREEN, pullRequest.getNumber());
        } else if (verdict == AgentPullRequestCiState.NONE) {
            // No workflow ran on the head within the wait: the pull request goes to review all the same, and the
            // comment tells the reviewer that CI checked nothing.
            comment = String.format(AgentPullRequestConstant.COMMENT_CI_NOT_RUN, pullRequest.getNumber(),
                    agentPullRequestProperties.getCiMissingAfter().toMinutes());
        } else {
            // RED is only recorded: the agent's session watches the pull request and fixes the failing
            // checks itself, so the ticket keeps its status and nobody is asked to review a red head.
            return;
        }
        // Only a ticket still in TODO or IN_PROGRESS moves to IN_REVIEW; one a person already moved on, to DONE
        // for example, stays where it is.
        agentRunTicketReporter.move(pullRequest.getOrganizationId(), pullRequest.getTicketId(), agentUserId,
                AgentPullRequestConstant.STATUSES_LEFT_FOR_REVIEW, AgentTicketStage.IN_REVIEW);
        agentRunTicketReporter.comment(pullRequest.getOrganizationId(), agentUserId, pullRequest.getTicketId(),
                comment);
    }

    /**
     * Ends the wait of the build runs that waited for this ticket's pull request because they
     * share files with it, and fires them after the commit.
     */
    private void endWaitsFor(UUID ticketId) {
        Instant now = clock.instant();
        for (AgentRun run : agentRunRepository.findAllByWaitingForTicketIdAndState(ticketId, AgentRunState.QUEUED)) {
            if (agentRunRepository.endWait(run.getId(), ticketId, AgentRunState.QUEUED, now) == 1) {
                loggingService.info(LOG_PREFIX, LogLayer.SERVICE, WAIT_ENDED, run.getId(), ticketId);
                applicationEventPublisher.publishEvent(
                        new AgentRunFireRequestedEvent(run.getOrganizationId(), run.getAgentUserId()));
            }
        }
    }

    private boolean isFirstDelivery(AgentPullRequest pullRequest, String deliveryId, String event) {
        if (deliveryId == null) {
            return true;
        }
        boolean first = agentPullRequestDeliveryRepository.insertIfAbsent(deliveryId, event, clock.instant(),
                pullRequest.getOrganizationId(), pullRequest.getId()) == 1;
        if (!first) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DELIVERY_ALREADY_APPLIED, pullRequest.getId(),
                    deliveryId, event);
        }
        return first;
    }

    // ── Reads ───────────────────────────────────────────────────────────────

    /**
     * Locks the pull request's row and returns it while it is open. The row may already sit in the
     * persistence context with values read before the lock, which the locking query does not
     * overwrite, and the entity writes every column back; so it is read again under the lock, and a
     * change never restores what a webhook recorded while GitHub was read.
     */
    private AgentPullRequest lockOpen(UUID id) {
        Optional<AgentPullRequest> locked = agentPullRequestRepository.findByIdForUpdate(id);
        locked.ifPresent(entityManager::refresh);
        return locked
                .filter((AgentPullRequest pullRequest) -> pullRequest.getState() == AgentPullRequestState.OPEN)
                .orElse(null);
    }

    /**
     * The agent of the run that opened the pull request: the agent whose name the loop writes in.
     */
    private Optional<UUID> agentOf(AgentPullRequest pullRequest) {
        Optional<UUID> agentUserId = agentRunRepository.findById(pullRequest.getAgentRunId())
                .map(AgentRun::getAgentUserId);
        if (agentUserId.isEmpty()) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, RUN_OF_PULL_REQUEST_MISSING, pullRequest.getId(),
                    pullRequest.getAgentRunId());
        }
        return agentUserId;
    }

    private boolean hasOpenRun(UUID ticketId) {
        return agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES);
    }

    private static Instant pushedAt(AgentPullRequest pullRequest) {
        return pullRequest.getHeadPushedAt() != null ? pullRequest.getHeadPushedAt() : pullRequest.getCreatedAt();
    }
}
