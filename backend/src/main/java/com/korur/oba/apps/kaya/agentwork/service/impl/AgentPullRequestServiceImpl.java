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
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentPullRequestConstant;
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.constant.service.AgentPullRequestServiceLogConstant;
import com.korur.oba.apps.kaya.agentwork.dto.internal.CiVerdictInternal;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentMergeRetryStep;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestCiState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentReviewFolderState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.event.AgentRunFireRequestedEvent;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunTicketReporter;
import com.korur.oba.apps.kaya.agentwork.properties.AgentPullRequestProperties;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestDeliveryRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentPullRequestService;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunService;
import com.korur.oba.apps.kaya.agentwork.validator.AgentReviewFolderValidator;
import com.korur.oba.apps.kaya.agentwork.validator.AgentReviewValidator;
import com.korur.oba.apps.kaya.agentwork.validator.AgentRunValidator;
import com.korur.oba.connect.github.client.GithubApprovalsClient;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.client.GithubReviewerClient;
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.dto.GithubComparisonPayload;
import com.korur.oba.connect.github.dto.GithubMergeStatePayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.enums.GithubPullRequestState;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.enums.AgentWorkPhase;
import com.korur.oba.shrine.agent.event.AgentPullRequestMergedEvent;
import com.korur.oba.shrine.agent.helper.AgentConfigPathMatcher;
import com.korur.oba.shrine.agent.service.AgentTicketReader;

/**
 * Implementation of the loop on the pull requests agent runs opened.
 *
 * GitHub is read outside any transaction, and each change is a short transaction that locks the
 * pull request's row and checks again what the read assumed: the state, the head and that no run
 * is open on the ticket. A change that no longer fits is dropped, and the next delivery or sweep
 * reads the pull request again.
 *
 * The methods that apply a GitHub delivery or a sweep's reading never join a caller's transaction,
 * for two reasons. {@link #applyPush}, {@link #applyWorkflowRun}, {@link #reconcile} and {@link #applyFolderLimit}
 * read GitHub over HTTP around their change steps: inside a caller's transaction, the pull request's row lock
 * and a database connection would be held while GitHub answers, and a step that already applied
 * would roll back when a later read fails. {@link #closePullRequest} reads nothing from GitHub, but its
 * change step must commit when it returns: the {@link TransactionTemplate} joins a transaction that
 * is already open, so inside a caller's transaction the change and the delivery ID recorded with it
 * would wait for the caller's commit, and a waiting run the change frees would be fired only then.
 *
 * CI is judged only while no run is open on the ticket, so a run's own pushes never move the
 * ticket to review in the middle of the run. The sweeper judges the head once the run has ended.
 *
 * Two guards run on every head a push or a sweep moves the pull request to. The files that head
 * changes against the base branch are read before the move, and a head that changes agent
 * configuration is recorded for good: the agent's pushes are refused from then on. A move with no
 * push allowance given since the move before it is recorded too, since the agent's session asks for
 * one before each push. Each record gets one ticket comment and a failing check run on its head and
 * on every later head. A head whose files cannot be read or whose move fails is recorded as not checked
 * instead of moved, and so is a head a delivery reports out of order, which refuses the agent's pushes
 * until a sweep reads the head GitHub shows, so the guards and the push cap never stop holding while
 * GitHub cannot be read or a delivery is late.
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
    private final AgentTicketReader agentTicketReader;
    private final AgentRunValidator agentRunValidator;
    private final GithubClient githubClient;
    private final GithubApprovalsClient githubApprovalsClient;
    private final GithubReviewerClient githubReviewerClient;
    private final AgentReviewFolderValidator agentReviewFolderValidator;
    private final AgentReviewValidator agentReviewValidator;
    private final AgentConfigPathMatcher agentConfigPathMatcher;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final LoggingService loggingService;
    private final EntityManager entityManager;

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public boolean applyPush(UUID organizationId, String deliveryId, String repositoryFullName, int number,
                             String baseRef, String before, String headSha) {
        Optional<UUID> id = agentPullRequestRepository.findIdOf(organizationId, repositoryFullName, number);
        // A push that moves the head is checked on GitHub before it counts, which only the organization the
        // integration is set up for may do; a push with no head has nothing to move.
        if (id.isEmpty() || headSha == null || !githubClient.isEnabledFor(organizationId)) {
            return false;
        }
        // The files of exactly the pushed head are read before the change step, so no head counts without its
        // check. When the read fails, the head does not move and is recorded as not checked instead, which
        // refuses the agent's pushes until a sweep has read the head GitHub shows: the push cap and the agent
        // configuration check keep holding while GitHub cannot be read.
        HeadFiles files;
        try {
            files = readHeadFiles(repositoryFullName, baseRef, headSha);
        } catch (RuntimeException exception) {
            // Not thrown on: the delivery is answered as handled, so the listeners after this one still run for
            // it. GitHub does not send a failed delivery again on its own, so a 500 would retry nothing; the
            // sweep retries the read.
            recordHeadNotChecked(id.get(), repositoryFullName, number, headSha, exception);
            return false;
        }
        // A failure of the move or of the check runs after it is not thrown on either. The listener that records
        // who pushed handles this delivery after this one, and Spring skips it once a listener throws, which would
        // let the person who pushed approve their own change. A move that failed rolled back whole, so its head
        // is recorded as not checked and the agent's pushes stay closed until a sweep moves it. When only a check
        // run post failed, the move had committed with its records, so the record skips the head it moved to.
        try {
            return movedHead(id.get(), deliveryId, before, headSha, files, null);
        } catch (RuntimeException exception) {
            // A failing record is thrown on: a skipped pusher record is the lesser harm than pushes left open.
            recordHeadNotChecked(id.get(), repositoryFullName, number, headSha, exception);
            return false;
        }
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public boolean closePullRequest(UUID organizationId, String deliveryId, String repositoryFullName, int number,
                                    boolean merged, String baseRef, String defaultBranch) {
        // Record which pull request GitHub reports closed and how, so what follows can be traced to the delivery.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentPullRequestServiceLogConstant.PULL_REQUEST_CLOSING,
                repositoryFullName, number, merged, baseRef, defaultBranch, deliveryId);
        // GitHub reports the close of every pull request in the repository; only one an agent run opened is followed.
        UUID agentPullRequest = agentPullRequestRepository.findIdOf(organizationId, repositoryFullName, number)
                .orElse(null);
        // Close the agent's pull request and follow it up on its ticket; any other pull request is left alone.
        boolean closedNow = closeWhenAnAgentOpenedIt(agentPullRequest, deliveryId, merged, baseRef, defaultBranch);
        // Record whether an agent's pull request closed now, to explain a ticket that did or did not move.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentPullRequestServiceLogConstant.PULL_REQUEST_CLOSED,
                agentPullRequest, repositoryFullName, number, merged, closedNow);
        return closedNow;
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
        AgentPullRequest snapshot = agentPullRequestRepository.findById(pullRequestId).orElse(null);
        // A merged or closed pull request was settled already, and GitHub may be read only for the
        // organization the integration is set up for.
        if (!isOpenAndReadableOnGithub(pullRequestId, snapshot)) {
            return;
        }
        // The record of a head that could not be checked, as it stood before GitHub is read: a read in this pass
        // may clear only that record, not one a delivery writes while GitHub is being read.
        String notCheckedBeforeRead = snapshot.getNotCheckedHeadSha();
        Optional<GithubPullRequestPayload> onGithub =
                githubClient.getPullRequest(snapshot.getRepositoryFullName(), snapshot.getNumber());
        // GitHub has no pull request with this number in the repository any more. The row is left open and
        // the warning tells a person to look; the next sweep reads it again.
        if (onGithub.isEmpty()) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE,
                    AgentPullRequestServiceLogConstant.PULL_REQUEST_GONE_ON_GITHUB, pullRequestId,
                    snapshot.getRepositoryFullName(), snapshot.getNumber());
            return;
        }
        // The pull request ended on GitHub but its webhook never reached Kaya: it ends here the same way the
        // delivery would have ended it, and an ended pull request has no head or CI left to follow.
        GithubPullRequestState state = onGithub.get().state();
        if (state == GithubPullRequestState.MERGED || state == GithubPullRequestState.CLOSED) {
            boolean closedNow = closeAgentPullRequest(pullRequestId, null, state == GithubPullRequestState.MERGED,
                    onGithub.get().baseRef(), onGithub.get().defaultBranch());
            // Record the end the sweep found on GitHub; it did not close it now when a delivery closed it first.
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentPullRequestServiceLogConstant.PULL_REQUEST_ENDED,
                    pullRequestId, snapshot.getNumber(), state, snapshot.getTicketId(), closedNow);
            return;
        }
        // The guards on the head run first, before CI is judged and conflicts are reported, so a GitHub read
        // that fails in those later steps can never keep a head from being checked.
        String headSha = onGithub.get().headSha();
        String baseRef = onGithub.get().baseRef();
        if (headSha != null && !headSha.equalsIgnoreCase(snapshot.getHeadSha())) {
            // A push whose webhook never reached Kaya, or was dropped as out of order: GitHub shows another
            // head than the one recorded. The sweep settles the head GitHub shows, counted as one push however
            // many pushes it took, and checks that head as a webhook push would have been checked. When GitHub
            // cannot be read for that head or the move fails, it is recorded as not checked and this pass ends
            // here, so CI is not judged on a head GitHub has moved past.
            if (!moveToNewerHead(snapshot, baseRef, headSha, notCheckedBeforeRead)) {
                return;
            }
        } else if (headSha != null
                && (snapshot.getAgentConfigHeadSha() == null || notCheckedBeforeRead != null)) {
            // The head did not move. It is still read while no head was found changing agent configuration,
            // because the head recorded when the run finished never went through a move and its check. It is
            // also read while a head GitHub reported earlier could not be checked: GitHub now shows the recorded
            // head again, and this read of it is the retry that lets the agent push again.
            checkAgentConfiguration(snapshot, baseRef, headSha, notCheckedBeforeRead);
        }
        // A finished workflow run's webhook can be missed as well, so each sweep also judges the head; this
        // reads GitHub only while the head still waits for its verdict.
        judgeCi(pullRequestId, null);
        // GitHub sends no event when a push to the base branch puts the pull request in conflict, so this
        // read is where Kaya finds out. GitHub answers null while it still computes mergeable after a push;
        // only a definite false counts, and a null is read again by the next sweep. A head reported before
        // is skipped here, so the sweep does not report it on every pass. The report runs last, so a check
        // run post that fails and is thrown never keeps the head, its guards or the CI verdict from applying.
        if (headSha != null && Boolean.FALSE.equals(onGithub.get().mergeable())
                && !headSha.equalsIgnoreCase(snapshot.getConflictHeadSha())) {
            reportConflict(snapshot, headSha);
        }
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public AgentReviewFolderState applyFolderLimit(UUID organizationId, String repositoryFullName, int number,
                                                   String baseRef, String defaultBranch, String headSha,
                                                   boolean reviewWanted) {
        // Log the start, so a judgement that stops halfway can still be traced to its head.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentPullRequestServiceLogConstant.FOLDER_LIMIT_APPLYING,
                repositoryFullName, number, headSha, reviewWanted);
        // Only an entry with a folder limits anything; every other repository costs no GitHub call.
        boolean limited = agentReviewFolderValidator.isLimitedToFolder(repositoryFullName);
        // Only a pull request an agent run opened is acted on; a person's automatic merge is that person's.
        UUID agentPullRequest = findPullRequestToLimit(limited, organizationId, repositoryFullName, number);
        // Find out whether this very head fits the folder.
        AgentReviewFolderState state = judgeHead(limited, agentPullRequest, reviewWanted, organizationId,
                repositoryFullName, number, baseRef, defaultBranch, headSha);
        // A late delivery for an old head or an old base branch must not undo what holds now.
        GithubPullRequestPayload refused = findRefused(agentPullRequest, state, repositoryFullName, number, baseRef,
                defaultBranch, headSha);
        // A head not known to fit may not merge by itself, also when it was reviewed or reported before.
        boolean autoMergeOff = turnOffAutoMergeWhenRefused(refused, state, repositoryFullName, number, headSha);
        // The ticket hears of a head once, and only after automatic merge is off, so a failure is tried again in full.
        boolean reported = reportRefusedHeadOnce(agentPullRequest, autoMergeOff, state, headSha);
        // The agent can update a head that is only behind, so the head itself says so too.
        postBehindCheckRun(agentPullRequest, reported, state, repositoryFullName, number, headSha);
        // Record the answer, to explain why the agent did or did not review.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentPullRequestServiceLogConstant.FOLDER_LIMIT_APPLIED,
                repositoryFullName, number, headSha, state, reported);
        return state;
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void reportCodeQualityWarning(AgentPullRequest snapshot) {
        // Log the start, so a report that stops halfway can still be traced to its head.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AgentPullRequestServiceLogConstant.CODE_QUALITY_WARNING_REPORTING, snapshot.getId(),
                snapshot.getNumber(), snapshot.getHeadSha());
        // The ticket hears of a head once, before GitHub is asked for anything, so it never waits for the check run.
        boolean reported = reportCodeQualityWarningOnce(snapshot.getId(), snapshot.getHeadSha());
        // The agent's session watches the checks of the pull request, so the head itself says so too.
        postCodeQualityCheckRun(snapshot, reported);
        // Record whether this call reported the head, to explain a warning that was not repeated.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                AgentPullRequestServiceLogConstant.CODE_QUALITY_WARNING_HANDLED, snapshot.getId(),
                snapshot.getHeadSha(), reported);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public AgentMergeRetryStep advanceMergeRetry(UUID pullRequestId, GithubMergeStatePayload mergeState) {
        // Log the start, so a step that stops halfway can still be traced to its head.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentPullRequestServiceLogConstant.MERGE_RETRY_ADVANCING,
                pullRequestId, mergeState.headSha());
        // The step is stored before anything is sent to GitHub, so a crash can never lead to an extra attempt.
        AgentMergeRetryStep step = transactionTemplate.execute((TransactionStatus status) ->
                storeNextMergeRetryStep(pullRequestId, mergeState));
        // Record the step, to explain what the sweep did about the pull request.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentPullRequestServiceLogConstant.MERGE_RETRY_ADVANCED,
                pullRequestId, mergeState.headSha(), step);
        return step;
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void closeMergeRetry(UUID pullRequestId, String headSha) {
        // Log the start, so an attempt that stays open can still be traced.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentPullRequestServiceLogConstant.MERGE_RETRY_CLOSING,
                pullRequestId, headSha);
        // Only the attempt on this head ended; one on a newer head stays open.
        AgentPullRequest closed = transactionTemplate.execute((TransactionStatus status) ->
                closeAttemptOnHead(pullRequestId, headSha));
        // Record whether the head still was the one the attempt belongs to.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentPullRequestServiceLogConstant.MERGE_RETRY_CLOSED,
                pullRequestId, headSha, closed != null);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void leaveMergeToPerson(UUID pullRequestId, String headSha, String commentTemplate) {
        // Log the start, so a report that stops halfway can still be traced to its head.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentPullRequestServiceLogConstant.MERGE_LEAVING,
                pullRequestId, headSha);
        // The ticket hears of a head once, and the head counts as left only when the comment is stored with it.
        Boolean leftNow = transactionTemplate.execute((TransactionStatus status) ->
                leaveHeadToPersonOnce(pullRequestId, headSha, commentTemplate));
        // Record whether this call left the head, to explain a comment that was not repeated.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentPullRequestServiceLogConstant.MERGE_LEAVING_HANDLED,
                pullRequestId, headSha, leftNow);
    }

    private AgentMergeRetryStep storeNextMergeRetryStep(UUID id, GithubMergeStatePayload mergeState) {
        AgentPullRequest pullRequest = lockOpen(id);
        if (pullRequest == null) {
            return AgentMergeRetryStep.NONE;
        }
        // The time is read under the lock, because waiting for another instance can take a while.
        Instant now = clock.instant();
        AgentMergeRetryStep step = agentReviewValidator.selectMergeRetryStep(pullRequest, mergeState, now);
        // An open run may still push, so its head is not helped into the queue; a later sweep tries again.
        if (step == AgentMergeRetryStep.ATTEMPT && hasOpenRun(pullRequest.getTicketId())) {
            return AgentMergeRetryStep.NONE;
        }
        if (step == AgentMergeRetryStep.RECORD_SIGHTING) {
            // What was counted for another head says nothing about this one.
            if (!pullRequest.getHeadSha().equalsIgnoreCase(pullRequest.getMergeStuckHeadSha())) {
                pullRequest.setMergeRetryCount(0);
                pullRequest.setMergeRetryOpen(false);
                pullRequest.setMergeLeftToPerson(false);
            }
            pullRequest.setMergeStuckHeadSha(pullRequest.getHeadSha());
            pullRequest.setMergeStuckSince(now);
        } else if (step == AgentMergeRetryStep.FORGET_SIGHTING) {
            pullRequest.setMergeStuckSince(null);
        } else if (step == AgentMergeRetryStep.ATTEMPT) {
            pullRequest.setMergeRetryCount(pullRequest.getMergeRetryCount() + 1);
            pullRequest.setMergeStuckSince(now);
            pullRequest.setMergeRetryOpen(true);
        }
        return step;
    }

    private AgentPullRequest closeAttemptOnHead(UUID id, String headSha) {
        AgentPullRequest pullRequest = lockOpen(id);
        // The row's own head is not compared: a push during the attempt must not hide how it ended.
        if (pullRequest == null || !headSha.equalsIgnoreCase(pullRequest.getMergeStuckHeadSha())) {
            return null;
        }
        pullRequest.setMergeRetryOpen(false);
        return pullRequest;
    }

    private boolean leaveHeadToPersonOnce(UUID id, String headSha, String commentTemplate) {
        AgentPullRequest pullRequest = closeAttemptOnHead(id, headSha);
        if (pullRequest == null || pullRequest.isMergeLeftToPerson()) {
            return false;
        }
        pullRequest.setMergeLeftToPerson(true);
        String comment = String.format(commentTemplate, pullRequest.getNumber(), headSha);
        // Logged as an error, because the reporter writes no comment when the agent or the ticket is gone.
        loggingService.error(LOG_PREFIX, LogLayer.SERVICE, AgentPullRequestServiceLogConstant.MERGE_LEFT_TO_PERSON, id,
                headSha, comment);
        UUID agentUserId = findAgentWhoOpenedThePullRequest(pullRequest);
        // The comment is written in the agent's name, so without the run's agent there is none.
        if (agentUserId != null) {
            agentRunTicketReporter.comment(pullRequest.getOrganizationId(), agentUserId, pullRequest.getTicketId(),
                    comment);
        }
        return true;
    }

    private boolean reportCodeQualityWarningOnce(UUID id, String headSha) {
        return Boolean.TRUE.equals(transactionTemplate.execute((TransactionStatus status) -> {
            // Since the read without a lock, the pull request may have ended, moved or been reported.
            AgentPullRequest pullRequest = lockOpen(id);
            if (pullRequest == null || headSha == null || !headSha.equalsIgnoreCase(pullRequest.getHeadSha())
                    || headSha.equalsIgnoreCase(pullRequest.getCodeQualityHeadSha())) {
                return false;
            }
            // Recorded even when no comment can be written, so the same head is not reported on every sweep.
            pullRequest.setCodeQualityHeadSha(headSha);
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                    AgentPullRequestServiceLogConstant.CODE_QUALITY_WARNING_REPORTED, id, pullRequest.getNumber(),
                    headSha);
            UUID agentUserId = findAgentWhoOpenedThePullRequest(pullRequest);
            // The comment is written in the agent's name, so without the run's agent there is none.
            if (agentUserId != null) {
                agentRunTicketReporter.comment(pullRequest.getOrganizationId(), agentUserId, pullRequest.getTicketId(),
                        String.format(AgentPullRequestConstant.COMMENT_CODE_QUALITY_WARNING, pullRequest.getNumber(),
                                headSha));
            }
            return true;
        }));
    }

    private void postCodeQualityCheckRun(AgentPullRequest snapshot, boolean reported) {
        // A head that was not reported now gets no check run either.
        if (!reported) {
            return;
        }
        // Without the approvals App, the only App oba posts check runs as, the ticket comment is the whole report.
        if (!githubApprovalsClient.isConfigured()) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                    AgentPullRequestServiceLogConstant.CODE_QUALITY_CHECK_RUN_NOT_CONFIGURED, snapshot.getId(),
                    snapshot.getHeadSha());
            return;
        }
        githubApprovalsClient.createCodeQualityCheckRun(snapshot.getRepositoryFullName(), snapshot.getHeadSha(),
                snapshot.getId().toString());
    }

    private UUID findPullRequestToLimit(boolean limited, UUID organizationId, String repository, int number) {
        // GitHub may be read and changed only for the organization the integration is set up for.
        if (!limited || !githubClient.isEnabledFor(organizationId)) {
            return null;
        }
        // Only the ID is read, in its own transaction, so no copy of the row loaded earlier is used.
        return transactionTemplate.execute((TransactionStatus status) ->
                agentPullRequestRepository.findIdOf(organizationId, repository, number).orElse(null));
    }

    private AgentReviewFolderState judgeHead(boolean limited, UUID agentPullRequest, boolean reviewWanted,
                                             UUID organizationId, String repository, int number, String baseRef,
                                             String defaultBranch, String headSha) {
        // GitHub is not read for another organization, or for a person's pull request nobody wants reviewed.
        if (limited && ((agentPullRequest == null && !reviewWanted) || !githubClient.isEnabledFor(organizationId))) {
            return AgentReviewFolderState.UNREAD;
        }
        return agentReviewFolderValidator.judgePullRequest(repository, number, baseRef, defaultBranch, headSha);
    }

    private GithubPullRequestPayload findRefused(UUID agentPullRequest, AgentReviewFolderState state,
                                                 String repository, int number, String baseRef,
                                                 String defaultBranch, String headSha) {
        // A head that fits, and a pull request no agent opened, are left alone.
        if (agentPullRequest == null || state == AgentReviewFolderState.INSIDE) {
            return null;
        }
        try {
            GithubPullRequestPayload onGithub = githubClient.getPullRequest(repository, number).orElseThrow();
            // An ended pull request merges no more, and a newer head or another base is judged on its own.
            if (onGithub.state() != GithubPullRequestState.MERGED && onGithub.state() != GithubPullRequestState.CLOSED
                    && headSha != null && headSha.equalsIgnoreCase(onGithub.headSha())
                    && Objects.equals(baseRef, onGithub.baseRef())
                    && Objects.equals(defaultBranch, onGithub.defaultBranch())) {
                return onGithub;
            }
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                    AgentPullRequestServiceLogConstant.FOLDER_HEAD_NOT_CURRENT, repository, number, headSha, state);
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged as an error for alerting; nothing is stored, so the next sweep retries.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                    AgentPullRequestServiceLogConstant.FOLDER_NOT_APPLIED, failure, repository, number, headSha, state);
        }
        return null;
    }

    private boolean turnOffAutoMergeWhenRefused(GithubPullRequestPayload refused, AgentReviewFolderState state,
                                                String repository, int number, String headSha) {
        // Nothing was refused, so automatic merge stays as it is.
        if (refused == null) {
            return false;
        }
        try {
            // Without an automatic merge there is nothing to turn off.
            if (!githubReviewerClient.isAutoMergeOn(repository, number)) {
                return true;
            }
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged as an error for alerting; it counts as on, so the turn-off is still sent.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                    AgentPullRequestServiceLogConstant.AUTO_MERGE_UNREAD, failure, repository, number, headSha, state);
        }
        try {
            githubReviewerClient.disableAutoMerge(repository, number, refused.nodeId());
            return true;
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged as an error for alerting; nothing is stored, so the next sweep retries.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                    AgentPullRequestServiceLogConstant.AUTO_MERGE_LEFT_ON, failure, repository, number, headSha, state);
            return false;
        }
    }

    private boolean reportRefusedHeadOnce(UUID agentPullRequest, boolean autoMergeOff, AgentReviewFolderState state,
                                          String headSha) {
        // An unread head may still fit, so it is never stored or reported.
        if (!autoMergeOff || state == AgentReviewFolderState.UNREAD) {
            return false;
        }
        return Boolean.TRUE.equals(transactionTemplate.execute((TransactionStatus status) -> {
            // The row's own head is not compared: a delivery can be handled here before its push is applied.
            AgentPullRequest pullRequest = lockOpen(agentPullRequest);
            if (pullRequest == null || headSha.equalsIgnoreCase(pullRequest.getFolderRefusedHeadSha())) {
                return false;
            }
            pullRequest.setFolderRefusedHeadSha(headSha);
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                    AgentPullRequestServiceLogConstant.FOLDER_REFUSAL_REPORTED, pullRequest.getRepositoryFullName(),
                    pullRequest.getNumber(), headSha, state);
            // Updating the branch helps only a head that is behind; any other one waits for a person.
            String comment = AgentPullRequestConstant.COMMENT_OUTSIDE_FOLDER;
            if (state == AgentReviewFolderState.BEHIND) {
                comment = AgentPullRequestConstant.COMMENT_BEHIND_DEFAULT_BRANCH;
            }
            UUID agentUserId = findAgentWhoOpenedThePullRequest(pullRequest);
            // The comment is written in the agent's name, so without the run's agent there is none.
            if (agentUserId != null) {
                agentRunTicketReporter.comment(pullRequest.getOrganizationId(), agentUserId, pullRequest.getTicketId(),
                        String.format(comment, pullRequest.getNumber(), headSha));
            }
            return true;
        }));
    }

    private void postBehindCheckRun(UUID agentPullRequest, boolean reported, AgentReviewFolderState state,
                                    String repository, int number, String headSha) {
        // The agent cannot act on a head outside; without the approvals App the ticket comment is the whole report.
        if (!reported || state != AgentReviewFolderState.BEHIND || !githubApprovalsClient.isConfigured()) {
            return;
        }
        try {
            githubApprovalsClient.createBehindCheckRun(repository, headSha, agentPullRequest.toString());
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged as an error for alerting; the ticket comment still holds the refusal.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                    AgentPullRequestServiceLogConstant.BEHIND_POST_FAILED, failure, repository, number, headSha, state);
        }
    }

    /**
     * Whether a pass may read the pull request on GitHub: Kaya still has it open, and the integration is set up for
     * its organization. Each reason to leave it is logged at info, because a pass that reads nothing also clears no
     * record of a head that could not be checked, and that record keeps the agent's pushes and an auto-merge closed.
     *
     * @param snapshot the row as read; null when Kaya has no row with that id
     * @return true when the pull request is open and GitHub may be read for it
     */
    private boolean isOpenAndReadableOnGithub(UUID pullRequestId, AgentPullRequest snapshot) {
        // A row that no longer exists has nothing left to settle.
        if (snapshot == null) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                    AgentPullRequestServiceLogConstant.RECONCILE_SKIPPED_NOT_FOUND, pullRequestId);
            return false;
        }
        // A merged or closed pull request was settled already.
        if (snapshot.getState() != AgentPullRequestState.OPEN) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                    AgentPullRequestServiceLogConstant.RECONCILE_SKIPPED_NOT_OPEN, pullRequestId,
                    snapshot.getNumber(), snapshot.getState());
            return false;
        }
        // GitHub may be read only for the organization the integration is set up for.
        if (!githubClient.isEnabledFor(snapshot.getOrganizationId())) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                    AgentPullRequestServiceLogConstant.RECONCILE_SKIPPED_GITHUB_NOT_ENABLED, pullRequestId,
                    snapshot.getNumber(), snapshot.getOrganizationId());
            return false;
        }
        return true;
    }

    /**
     * Moves the recorded head to the head GitHub shows, unless GitHub says that head is not newer. A
     * pull request read on GitHub can show an older head than one a webhook recorded a moment before;
     * moving back to it would count a push twice and judge an old commit.
     *
     * @return false when GitHub could not be read for its head or the move failed, and the head is then recorded
     *         as not checked, or when a check run post failed after the move
     */
    private boolean moveToNewerHead(AgentPullRequest snapshot, String baseRef, String headSha,
                                    String notCheckedBeforeRead) {
        String recordedHeadSha = snapshot.getHeadSha();
        boolean newer;
        HeadFiles files = null;
        try {
            newer = recordedHeadSha == null || isNewer(snapshot, recordedHeadSha, headSha);
            if (newer) {
                files = readHeadFiles(snapshot.getRepositoryFullName(), baseRef, headSha);
            }
        } catch (RuntimeException exception) {
            // Either read failing leaves GitHub's head unchecked. Recording it refuses the agent's pushes until
            // a later sweep reads it; the error is logged with the record, so it is not thrown on to the sweep.
            recordHeadNotChecked(snapshot.getId(), snapshot.getRepositoryFullName(), snapshot.getNumber(), headSha,
                    exception);
            return false;
        }
        if (!newer) {
            // The recorded head stays. While a head GitHub reported earlier could not be checked, the recorded
            // head is read again as an unmoved head is, because a sweep that never reads anything would never
            // let the agent push again.
            if (notCheckedBeforeRead != null) {
                checkAgentConfiguration(snapshot, baseRef, recordedHeadSha, notCheckedBeforeRead);
            }
            return true;
        }
        // The recorded head the comparison started from is passed as the head before the move, so a push a
        // webhook recorded since is never moved back to the head this sweep read.
        try {
            movedHead(snapshot.getId(), null, recordedHeadSha, headSha, files, notCheckedBeforeRead);
        } catch (RuntimeException exception) {
            // A move that failed rolled back whole, as for a delivery: GitHub's head is recorded as not checked,
            // so the agent's pushes stay closed until a later sweep moves it. A failing record is thrown on.
            recordHeadNotChecked(snapshot.getId(), snapshot.getRepositoryFullName(), snapshot.getNumber(), headSha,
                    exception);
            return false;
        }
        return true;
    }

    /**
     * Whether GitHub's head is newer than the recorded one.
     */
    private boolean isNewer(AgentPullRequest snapshot, String recordedHeadSha, String headSha) {
        Optional<GithubComparisonPayload> direction =
                githubApprovalsClient.compareCommits(snapshot.getRepositoryFullName(), recordedHeadSha, headSha);
        // "behind": every commit of GitHub's head is already in the recorded head, so it is older.
        // "identical": the same commit spelled another way. Both leave the head where it is. "ahead" and
        // "diverged" (a force-push) move it, and so does a comparison GitHub cannot make, because the
        // recorded commit is gone and only GitHub's head is left to check.
        if (direction.isPresent() && isNotNewer(direction.get().status())) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentPullRequestServiceLogConstant.HEAD_NOT_NEWER,
                    snapshot.getId(), snapshot.getNumber(), recordedHeadSha, headSha, direction.get().status());
            return false;
        }
        return true;
    }

    // ── Changes, each in its own transaction ────────────────────────────────

    /**
     * Moves the recorded head and runs both guards on the new head in the same transaction, then posts
     * the failing check runs the records call for on that head. A check run post that fails is thrown
     * after the move committed; both callers log it, and it is not tried again for this head: the records
     * already hold, and the ticket comments already tell a person.
     *
     * @param notCheckedBeforeRead the head recorded as not checked when the sweep began to read GitHub; null
     *                             for a delivery
     */
    private boolean movedHead(UUID id, String deliveryId, String before, String headSha, HeadFiles files,
                              String notCheckedBeforeRead) {
        HeadMove move = transactionTemplate.execute((TransactionStatus status) -> {
            AgentPullRequest pullRequest = lockOpen(id);
            // Nothing moved when the pull request is no longer open, GitHub named no head, or the head is the
            // one already recorded (the webhook and a sweep can both report the same push, and it counts once).
            if (pullRequest == null || headSha == null || headSha.equalsIgnoreCase(pullRequest.getHeadSha())) {
                return null;
            }
            // A move applies only on top of the head it was read against: a webhook push names the head before
            // it, and the sweep the recorded head it compared GitHub's head with. A delivery that arrives after
            // a later push, one sent again after the head moved on, an "opened" delivery, which names no earlier
            // head, and a sweep that raced a webhook would otherwise move the head to a commit that is no longer
            // the tip or count a push twice. It is left to the next sweep, which reads the head from GitHub.
            boolean readAgainstRecordedHead = before != null && before.equalsIgnoreCase(pullRequest.getHeadSha());
            if ((deliveryId != null || before != null) && !readAgainstRecordedHead) {
                loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentPullRequestServiceLogConstant.PUSH_OUT_OF_ORDER,
                        id, deliveryId, before, headSha, pullRequest.getHeadSha());
                // A delivery dropped here still reports a head that was on GitHub, and CI may have run on it whether
                // it stays or not. What its files showed is kept: agent configuration on it is recorded for good, as
                // on a moved head. Its push is not counted, so the agent's pushes are refused until a sweep has read
                // the head GitHub shows; otherwise one delivery that arrives late or out of order, as GitHub may
                // send them, would leave the pushes open and every later delivery dropped until that sweep. A
                // sweep that raced another move records nothing: that move checked the head it recorded.
                if (deliveryId != null) {
                    recordAgentConfiguration(pullRequest, headSha, files);
                    pullRequest.setNotCheckedHeadSha(headSha);
                }
                return null;
            }
            // A delivery applied before is dropped even when it fits the recorded head again, as after a
            // force-push back to an earlier commit.
            if (!isFirstDelivery(pullRequest, deliveryId, GithubConstant.EVENT_PULL_REQUEST)) {
                return null;
            }
            // The move before this one is the time the push check compares the last allowance with; it is
            // taken before the new time is set below, which uses that allowance up for the next move.
            Instant previousMoveAt = pushedAt(pullRequest);
            // A new head starts CI over: the verdict on the old commit no longer holds, and the wait for a
            // first workflow run on the new one counts from now.
            pullRequest.setHeadSha(headSha);
            pullRequest.setHeadPushedAt(clock.instant());
            pullRequest.setCiState(AgentPullRequestCiState.PENDING);
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentPullRequestServiceLogConstant.HEAD_MOVED,
                    id, pullRequest.getNumber(), headSha);
            recordAgentConfiguration(pullRequest, headSha, files);
            recordUncheckedPush(pullRequest, headSha, previousMoveAt);
            clearNotCheckedHead(pullRequest, headSha, notCheckedBeforeRead);
            // Every push GitHub reports after the pull request was linked counts once: the delivery check
            // above drops a redelivery, and the count lives here, so a rebuilt cloud VM cannot reset it.
            pullRequest.setFixRunsUsed(pullRequest.getFixRunsUsed() + 1);
            // The ticket moves back to TODO only on the push that reaches the cap, so a push after it does
            // not move the ticket or comment again; a ticket a person moved on meanwhile stays where it is.
            if (pullRequest.getFixRunsUsed() == agentPullRequestProperties.getMaxFixRuns()) {
                loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentPullRequestServiceLogConstant.FIX_CAP_REACHED,
                        id, pullRequest.getNumber(), pullRequest.getFixRunsUsed());
                UUID agentUserId = findAgentWhoOpenedThePullRequest(pullRequest);
                // The ticket is moved and commented in the agent's name, and the owner, who takes over, is told
                // directly; when the run that opened the pull request is gone, there is no name to write in and
                // only the log above records the cap.
                if (agentUserId != null) {
                    String fixRunsUsed = String.format(AgentPullRequestConstant.COMMENT_FIX_RUNS_USED,
                            pullRequest.getNumber(), pullRequest.getFixRunsUsed());
                    agentRunTicketReporter.move(pullRequest.getOrganizationId(), pullRequest.getTicketId(),
                            agentUserId, AgentPullRequestConstant.STATUSES_RESET_TO_TODO, AgentTicketStage.TODO);
                    agentRunTicketReporter.comment(pullRequest.getOrganizationId(), agentUserId,
                            pullRequest.getTicketId(), fixRunsUsed);
                    agentRunTicketReporter.notifyOwner(pullRequest.getOrganizationId(), agentUserId,
                            pullRequest.getTicketId(), AgentWorkPhase.BACK_TO_TODO, fixRunsUsed);
                }
            }
            // A push past the cap still counts, but the ticket went back to TODO on the push that reached it and
            // nothing else reacts: the cap bounds cost and is no security boundary, since the session's hook that
            // refuses such pushes can be bypassed. Each push past it warns, so a person sees which pull request
            // keeps getting pushes after its cap.
            if (pullRequest.getFixRunsUsed() > agentPullRequestProperties.getMaxFixRuns()) {
                loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, AgentPullRequestServiceLogConstant.FIX_CAP_EXCEEDED,
                        id, pullRequest.getNumber(), pullRequest.getFixRunsUsed(),
                        agentPullRequestProperties.getMaxFixRuns(), pullRequest.getTicketId());
            }
            // Both records stay once set, so their checks go on this head whether it set them or an earlier
            // head did: the person who approves sees them on whatever head is current.
            return new HeadMove(pullRequest.getRepositoryFullName(), pullRequest.getAgentConfigHeadSha() != null,
                    pullRequest.getUncheckedPushHeadSha() != null);
        });
        if (move == null) {
            return false;
        }
        postGuardChecks(id, move.repositoryFullName(), headSha, move.agentConfiguration(), move.uncheckedPush());
        return true;
    }

    /**
     * Records that GitHub reported a head Kaya could not check, and logs the failure as an error, the route
     * by which a failing GitHub call reaches a person. The head does not move and the push does not count.
     * The record is committed in its own transaction, so no later failure rolls it back, and it refuses the
     * agent's pushes until a sweep has read the head GitHub shows.
     */
    private void recordHeadNotChecked(UUID id, String repositoryFullName, int number, String headSha,
                                      RuntimeException cause) {
        loggingService.error(LOG_PREFIX, LogLayer.SERVICE, AgentPullRequestServiceLogConstant.HEAD_NOT_CHECKED,
                cause, id, number, repositoryFullName, headSha);
        transactionTemplate.executeWithoutResult((TransactionStatus status) -> {
            AgentPullRequest pullRequest = lockOpen(id);
            // An ended pull request takes no more pushes, and the recorded head is no new head: it was checked
            // when it moved there, or it is the head the run finished on, which the sweep reads.
            if (pullRequest == null || headSha.equalsIgnoreCase(pullRequest.getHeadSha())) {
                return;
            }
            // The latest head that could not be checked is kept: one is enough to refuse the agent's pushes, and
            // the sweep reads whatever head GitHub shows by then.
            pullRequest.setNotCheckedHeadSha(headSha);
        });
    }

    /**
     * Closes the pull request GitHub reported when an agent run opened it; any other pull request in the
     * repository is not Kaya's to follow.
     *
     * @param agentPullRequest the agent's pull request; null when no agent run opened this pull request
     * @return true when the pull request is an agent run's and closed now
     */
    private boolean closeWhenAnAgentOpenedIt(UUID agentPullRequest, String deliveryId, boolean merged, String baseRef,
                                             String defaultBranch) {
        // A pull request no agent run opened has nothing in Kaya to close.
        if (agentPullRequest == null) {
            return false;
        }
        return closeAgentPullRequest(agentPullRequest, deliveryId, merged, baseRef, defaultBranch);
    }

    /**
     * Closes the agent's pull request once, merged or not, and follows it up, in one transaction that locks its
     * row. Nothing in the follow-up throws on a merge that may not close the ticket: the ticket app writes inside
     * this transaction, so a throw would roll back the record of the merge as well. {@link AgentRunValidator}
     * logs such a merge instead, and a person settles it.
     *
     * @param baseRef       the branch the pull request merged into
     * @param defaultBranch the repository's default branch as GitHub named it; null when it named none
     * @return true when the pull request closed now; false when it was closed before or the delivery was
     *         applied before
     */
    private boolean closeAgentPullRequest(UUID id, String deliveryId, boolean merged, String baseRef,
                                          String defaultBranch) {
        Boolean closedNow = transactionTemplate.execute((TransactionStatus status) -> {
            AgentPullRequest pullRequest = lockOpen(id);
            // Nothing to close when the pull request was closed already, by the webhook or an earlier sweep, or
            // when this delivery was applied before.
            if (pullRequest == null
                    || !isFirstDelivery(pullRequest, deliveryId, GithubConstant.EVENT_PULL_REQUEST)) {
                return false;
            }
            // Record how the pull request ended, settle its ticket and its shares, and free the builds that waited
            // on it.
            followUpOnTheClosedPullRequest(pullRequest, merged, baseRef, defaultBranch);
            return true;
        });
        return Boolean.TRUE.equals(closedNow);
    }

    /**
     * Follows up a pull request that closed now, merged or not: records how it ended, settles its ticket and its
     * shares, and lets the build runs that waited on it start.
     */
    private void followUpOnTheClosedPullRequest(AgentPullRequest pullRequest, boolean merged, String baseRef,
                                                String defaultBranch) {
        // Record on the pull request whether it was merged or closed without a merge.
        recordHowThePullRequestEnded(pullRequest, merged);
        // Only a merge into the default branch brings the work in; a merge into another branch, such as the branch
        // of another pull request, has not reached it yet, so it closes no ticket and marks no share.
        boolean mergedIntoTheDefaultBranch = agentRunValidator.isMergedIntoTheDefaultBranch(pullRequest, merged,
                baseRef, defaultBranch);
        // The ticket is moved and commented in the name of the agent whose run opened the pull request; when that
        // run is gone there is no agent, and neither happens.
        UUID agentUserId = findAgentWhoOpenedThePullRequest(pullRequest);
        // A pull request closed without a merge leaves the agent nothing to work on, so its open runs are cancelled.
        cancelOpenRunsAfterACloseWithoutAMerge(pullRequest, merged);
        // Work merged into the default branch is finished, so the ticket goes to DONE while the agent still holds it.
        moveTicketToDoneAfterAMergeIntoTheDefaultBranch(pullRequest, agentUserId, mergedIntoTheDefaultBranch);
        // A pull request closed without a merge sends the ticket back to TODO, so a person picks it up again.
        putTicketBackToTodoAfterACloseWithoutAMerge(pullRequest, agentUserId, merged);
        // Tell the ticket in the agent's name that its pull request was merged or closed.
        commentTheMergeOrCloseOnTheTicket(pullRequest, agentUserId, merged);
        // Work merged into the default branch needs no review any more, so its shares in the channel are marked merged.
        markSharesMergedAfterAMergeIntoTheDefaultBranch(pullRequest, mergedIntoTheDefaultBranch);
        // The pull request no longer changes its files, so build runs that waited on those files may start now.
        releaseBuildRunsWaitingOnTheTicket(pullRequest.getTicketId());
    }

    /**
     * Records on the pull request how it ended: MERGED after a merge, CLOSED after a close without one.
     */
    private static void recordHowThePullRequestEnded(AgentPullRequest pullRequest, boolean merged) {
        // A merge and a close without a merge are told apart, since only a merge brought the work in.
        if (merged) {
            pullRequest.setState(AgentPullRequestState.MERGED);
        } else {
            pullRequest.setState(AgentPullRequestState.CLOSED);
        }
    }

    /**
     * Cancels a run still queued or running on the ticket of a pull request closed without a merge, also when the
     * agent is gone, since the pull request it would work on is closed.
     */
    private void cancelOpenRunsAfterACloseWithoutAMerge(AgentPullRequest pullRequest, boolean merged) {
        // A merged pull request cancels nothing: its work is in.
        if (!merged) {
            agentRunService.cancelOpenRuns(pullRequest.getOrganizationId(), pullRequest.getTicketId(),
                    AgentPullRequestConstant.REASON_PULL_REQUEST_CLOSED);
        }
    }

    /**
     * Moves the ticket of a pull request merged into the default branch to DONE in the agent's name, while the
     * agent is still assigned to the ticket; the ticket app first moves a backlog ticket into its board's running
     * sprint, where a finished ticket is counted. A person may unassign the agent and take the ticket over while
     * the agent's pull request stays linked; the ticket's status is then that person's, and the merge does not
     * overwrite it.
     *
     * @param agentUserId the agent whose run opened the pull request; null when that run is gone
     */
    private void moveTicketToDoneAfterAMergeIntoTheDefaultBranch(AgentPullRequest pullRequest, UUID agentUserId,
                                                                 boolean mergedIntoTheDefaultBranch) {
        // Only work that reached the default branch finishes the ticket, and the move is made in the agent's name;
        // a merge into another branch keeps the ticket's status.
        if (!mergedIntoTheDefaultBranch || agentUserId == null) {
            return;
        }
        boolean agentAssigned = agentTicketReader.isAgentAssigned(pullRequest.getOrganizationId(),
                pullRequest.getTicketId(), agentUserId);
        // The ticket goes to DONE only while it is still the agent's; a person who took it over keeps the status
        // they set.
        if (agentRunValidator.isTicketStillWithTheAgent(agentAssigned, pullRequest, agentUserId)) {
            agentRunTicketReporter.move(pullRequest.getOrganizationId(), pullRequest.getTicketId(), agentUserId,
                    AgentPullRequestConstant.STATUSES_DONE_ON_MERGE, AgentTicketStage.DONE);
            // The agent's daily update card shows that the merge finished the ticket.
            agentRunTicketReporter.reportPhase(pullRequest.getOrganizationId(), pullRequest.getTicketId(),
                    agentUserId, AgentWorkPhase.DONE);
        }
    }

    /**
     * Moves the ticket of a pull request closed without a merge back from IN_PROGRESS or IN_REVIEW to TODO in the
     * agent's name, so a person picks it up again, and tells the agent's owner directly, because a ticket comment
     * alone reaches nobody.
     *
     * @param agentUserId the agent whose run opened the pull request; null when that run is gone
     */
    private void putTicketBackToTodoAfterACloseWithoutAMerge(AgentPullRequest pullRequest, UUID agentUserId,
                                                             boolean merged) {
        // A merge never sends the ticket back, and the move is made in the agent's name.
        if (merged || agentUserId == null) {
            return;
        }
        agentRunTicketReporter.move(pullRequest.getOrganizationId(), pullRequest.getTicketId(), agentUserId,
                AgentPullRequestConstant.STATUSES_RESET_TO_TODO, AgentTicketStage.TODO);
        // The owner picks the ticket up again, so the agent tells the owner that its pull request was closed.
        agentRunTicketReporter.notifyOwner(pullRequest.getOrganizationId(), agentUserId, pullRequest.getTicketId(),
                AgentWorkPhase.BACK_TO_TODO, String.format(AgentPullRequestConstant.COMMENT_CLOSED,
                        pullRequest.getNumber()));
    }

    /**
     * Comments on the ticket in the agent's name that its pull request was merged, or closed without a merge.
     *
     * @param agentUserId the agent whose run opened the pull request; null when that run is gone
     */
    private void commentTheMergeOrCloseOnTheTicket(AgentPullRequest pullRequest, UUID agentUserId, boolean merged) {
        // The comment is written in the agent's name, so without the run's agent there is none.
        if (agentUserId == null) {
            return;
        }
        String comment;
        // A merge and a close without a merge each have their own sentence.
        if (merged) {
            comment = String.format(AgentPullRequestConstant.COMMENT_MERGED, pullRequest.getNumber());
        } else {
            comment = String.format(AgentPullRequestConstant.COMMENT_CLOSED, pullRequest.getNumber());
        }
        agentRunTicketReporter.comment(pullRequest.getOrganizationId(), agentUserId, pullRequest.getTicketId(),
                comment);
    }

    /**
     * Asks the ticket app to mark the pull request's shares in the pull requests channel MERGED once its work
     * reached the default branch. The shares are a person's as much as the agent's, so they are marked also when
     * the agent is gone or no longer assigned.
     */
    private void markSharesMergedAfterAMergeIntoTheDefaultBranch(AgentPullRequest pullRequest,
                                                                 boolean mergedIntoTheDefaultBranch) {
        // A merge into another branch, or a close without a merge, leaves the shares waiting for review.
        if (mergedIntoTheDefaultBranch) {
            applicationEventPublisher.publishEvent(new AgentPullRequestMergedEvent(pullRequest.getOrganizationId(),
                    pullRequest.getRepositoryFullName(), pullRequest.getNumber()));
        }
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
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                    AgentPullRequestServiceLogConstant.MERGE_CONFLICT_REPORTED, pullRequest.getId(),
                    pullRequest.getNumber(), headSha);
            UUID agentUserId = findAgentWhoOpenedThePullRequest(pullRequest);
            // The comment is written in the agent's name, so without the run's agent there is none.
            if (agentUserId != null) {
                agentRunTicketReporter.comment(pullRequest.getOrganizationId(), agentUserId,
                        pullRequest.getTicketId(), String.format(AgentPullRequestConstant.COMMENT_MERGE_CONFLICT,
                                pullRequest.getNumber(), headSha));
            }
            return true;
        });
        if (!Boolean.TRUE.equals(reported)) {
            return;
        }
        // Without the approvals App, the only App oba posts check runs as, the ticket comment is the whole
        // report.
        if (!githubApprovalsClient.isConfigured()) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                    AgentPullRequestServiceLogConstant.CONFLICT_CHECK_RUN_NOT_CONFIGURED, snapshot.getId(), headSha);
            return;
        }
        githubApprovalsClient.createConflictCheckRun(snapshot.getRepositoryFullName(), headSha,
                snapshot.getId().toString());
    }

    /**
     * Checks a head that did not move for agent configuration: the files that steer the next agent
     * working in the repository, such as its instructions, hooks and workflows. An agent that could change
     * them could widen what the next run of any agent may do, so a person reviews such a change.
     *
     * As with the conflict report, the files are read without a lock, the head is recorded and the ticket
     * commented in one transaction, and the check run is posted after the commit. A post that fails is
     * thrown to the sweep, which logs it as an error, and is not tried again for this head: the record
     * already refuses the pushes and the comment already tells a person. A read that succeeds also clears
     * the record of a head that could not be checked, and a read that fails is thrown and leaves it.
     */
    private void checkAgentConfiguration(AgentPullRequest snapshot, String baseRef, String headSha,
                                         String notCheckedBeforeRead) {
        HeadFiles files = readHeadFiles(snapshot.getRepositoryFullName(), baseRef, headSha);
        Boolean found = transactionTemplate.execute((TransactionStatus status) -> {
            // The files were read without a lock. A push that came in since moved the head, and that move ran
            // the check on its own head. The drop is logged, since it also leaves a record of a head that could
            // not be checked in place.
            AgentPullRequest pullRequest = lockOpen(snapshot.getId());
            if (pullRequest == null || !headSha.equalsIgnoreCase(pullRequest.getHeadSha())) {
                loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                        AgentPullRequestServiceLogConstant.AGENT_CONFIGURATION_CHECK_DROPPED, snapshot.getId(),
                        snapshot.getNumber(), headSha);
                return false;
            }
            clearNotCheckedHead(pullRequest, headSha, notCheckedBeforeRead);
            return recordAgentConfiguration(pullRequest, headSha, files);
        });
        if (Boolean.TRUE.equals(found)) {
            postGuardChecks(snapshot.getId(), snapshot.getRepositoryFullName(), headSha, true, false);
        }
    }

    /**
     * Posts the failing check runs of the guards on one head. The two posts are independent: when the
     * first one fails, the second is still made, and the first failure, already logged by the client, is
     * thrown after it.
     */
    private void postGuardChecks(UUID id, String repositoryFullName, String headSha, boolean agentConfiguration,
                                 boolean uncheckedPush) {
        // Without the approvals App, the only App oba posts check runs as, the records and the ticket comments
        // are the whole report.
        if (!githubApprovalsClient.isConfigured()) {
            if (agentConfiguration) {
                loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                        AgentPullRequestServiceLogConstant.AGENT_CONFIGURATION_CHECK_RUN_NOT_CONFIGURED, id, headSha);
            }
            if (uncheckedPush) {
                loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                        AgentPullRequestServiceLogConstant.PUSH_CHECK_RUN_NOT_CONFIGURED, id, headSha);
            }
            return;
        }
        try {
            if (agentConfiguration) {
                githubApprovalsClient.createAgentConfigurationCheckRun(repositoryFullName, headSha, id.toString());
            }
        } finally {
            if (uncheckedPush) {
                githubApprovalsClient.createPushCheckRun(repositoryFullName, headSha, id.toString());
            }
        }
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
            loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentPullRequestServiceLogConstant.CI_DEFERRED_RUN_OPEN,
                    id, snapshot.getTicketId());
            return;
        }
        // Only a head that still waits for its verdict is read: GREEN, NONE and RED were reported on this
        // head already, and reading GitHub again would only repeat the ticket comment.
        if (snapshot.getCiState() != AgentPullRequestCiState.PENDING) {
            return;
        }
        String headSha = snapshot.getHeadSha();
        CiVerdictInternal verdict = CiVerdictInternal.of(githubClient.listWorkflowRuns(snapshot.getRepositoryFullName(), headSha),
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
            UUID agentUserId = findAgentWhoOpenedThePullRequest(pullRequest);
            // The verdict moves and comments the ticket in the agent's name. Without the run's agent it is not
            // stored, so the head stays PENDING; the validator has logged the missing run.
            if (agentUserId == null) {
                return;
            }
            applyVerdict(pullRequest, verdict.state(), agentUserId);
        });
    }

    // ── Steps inside a transaction ──────────────────────────────────────────

    /**
     * Records the first head found changing agent configuration, and reports it once: a warning, and a
     * comment on the ticket in the agent's name. The record is never cleared, because a later head that
     * undoes the change does not undo what CI already ran with it; from then on the agent's pushes to the
     * pull request are refused and every later head gets the failing check.
     *
     * @return true when this call set the record
     */
    private boolean recordAgentConfiguration(AgentPullRequest pullRequest, String headSha, HeadFiles files) {
        // A clean head, or a pull request already recorded: nothing new to report.
        if (!files.changesAgentConfiguration() || pullRequest.getAgentConfigHeadSha() != null) {
            return false;
        }
        // Recorded even when the agent is gone and no comment can be written, because the refusal of the
        // agent's pushes rests on this record and not on the comment.
        pullRequest.setAgentConfigHeadSha(headSha);
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, AgentPullRequestServiceLogConstant.AGENT_CONFIGURATION_FOUND,
                pullRequest.getId(), pullRequest.getNumber(), headSha, files.complete(), files.paths());
        UUID agentUserId = findAgentWhoOpenedThePullRequest(pullRequest);
        // The comment is written in the agent's name, so without the run's agent there is none.
        if (agentUserId != null) {
            agentRunTicketReporter.comment(pullRequest.getOrganizationId(), agentUserId, pullRequest.getTicketId(),
                    String.format(AgentPullRequestConstant.COMMENT_AGENT_CONFIGURATION, pullRequest.getNumber(),
                            headSha));
        }
        return true;
    }

    /**
     * Notices a head move that no push allowance came before. The agent's session asks Kaya before each
     * push, and each allowance stamps the pull request; a move with no stamp since the move before it
     * came past that check, from a session whose check was bypassed or from a person. Kaya refuses no push
     * for it, since a person may push to the agent's branch; it warns on every such move and records the
     * first one, which gets one ticket comment and the failing check on it and on every later head.
     */
    private void recordUncheckedPush(AgentPullRequest pullRequest, String headSha, Instant previousMoveAt) {
        Instant pushAllowedAt = pullRequest.getPushAllowedAt();
        // An allowance given at or after the move before this one covers this move.
        if (pushAllowedAt != null && !pushAllowedAt.isBefore(previousMoveAt)) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, AgentPullRequestServiceLogConstant.UNCHECKED_PUSH,
                pullRequest.getId(), pullRequest.getNumber(), headSha, previousMoveAt, pushAllowedAt);
        // Only the first such head is recorded and commented; a later one keeps the record and only warns.
        if (pullRequest.getUncheckedPushHeadSha() != null) {
            return;
        }
        pullRequest.setUncheckedPushHeadSha(headSha);
        UUID agentUserId = findAgentWhoOpenedThePullRequest(pullRequest);
        // The comment is written in the agent's name, so without the run's agent there is none.
        if (agentUserId != null) {
            agentRunTicketReporter.comment(pullRequest.getOrganizationId(), agentUserId, pullRequest.getTicketId(),
                    String.format(AgentPullRequestConstant.COMMENT_UNCHECKED_PUSH, pullRequest.getNumber(), headSha));
        }
    }

    /**
     * Clears the record of a head that could not be checked, now that a head was read whole on GitHub. The
     * record goes when it names the head just read, or when it was already set before GitHub was read, since
     * the head GitHub showed then has now been checked. A record a delivery wrote for another head while
     * GitHub was being read stays, so a push GitHub reported during the read is never let through unchecked;
     * the next sweep reads it.
     */
    private static void clearNotCheckedHead(AgentPullRequest pullRequest, String checkedHeadSha,
                                            String notCheckedBeforeRead) {
        String notCheckedHeadSha = pullRequest.getNotCheckedHeadSha();
        if (notCheckedHeadSha != null && (notCheckedHeadSha.equalsIgnoreCase(checkedHeadSha)
                || notCheckedHeadSha.equalsIgnoreCase(notCheckedBeforeRead))) {
            pullRequest.setNotCheckedHeadSha(null);
        }
    }

    private void applyVerdict(AgentPullRequest pullRequest, AgentPullRequestCiState verdict, UUID agentUserId) {
        // Every verdict is stored, RED included, so this head is not judged again until a push moves it back
        // to PENDING.
        pullRequest.setCiState(verdict);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentPullRequestServiceLogConstant.CI_VERDICT,
                pullRequest.getId(), pullRequest.getNumber(), pullRequest.getHeadSha(), verdict);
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
        // The agent's daily update card shows that the pull request waits for a person's review.
        agentRunTicketReporter.reportPhase(pullRequest.getOrganizationId(), pullRequest.getTicketId(), agentUserId,
                AgentWorkPhase.IN_REVIEW);
        agentRunTicketReporter.comment(pullRequest.getOrganizationId(), agentUserId, pullRequest.getTicketId(),
                comment);
    }

    /**
     * Ends the wait of the build runs that waited for this ticket's pull request because they
     * share files with it, and fires them after the commit.
     */
    private void releaseBuildRunsWaitingOnTheTicket(UUID ticketId) {
        Instant now = clock.instant();
        // Look at every build run still queued behind this ticket.
        for (AgentRun run : agentRunRepository.findAllByWaitingForTicketIdAndState(ticketId, AgentRunState.QUEUED)) {
            // Fire a run only when this call ended its wait; a run another call freed or cancelled meanwhile stays.
            if (agentRunRepository.endWait(run.getId(), ticketId, AgentRunState.QUEUED, now) == 1) {
                loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentPullRequestServiceLogConstant.WAIT_ENDED,
                        run.getId(), ticketId);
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
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                    AgentPullRequestServiceLogConstant.DELIVERY_ALREADY_APPLIED, pullRequest.getId(), deliveryId,
                    event);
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
     * The agent of the run that opened the pull request: the agent whose name the loop writes in; null when that
     * run is gone, which {@link AgentRunValidator#isRunOfThePullRequestFound} logs.
     */
    private UUID findAgentWhoOpenedThePullRequest(AgentPullRequest pullRequest) {
        AgentRun openingRun = agentRunRepository.findById(pullRequest.getAgentRunId()).orElse(null);
        // Without the run that opened the pull request there is no agent to write in the name of.
        if (!agentRunValidator.isRunOfThePullRequestFound(openingRun, pullRequest)) {
            return null;
        }
        return openingRun.getAgentUserId();
    }

    private boolean hasOpenRun(UUID ticketId) {
        return agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES);
    }

    private static Instant pushedAt(AgentPullRequest pullRequest) {
        return pullRequest.getHeadPushedAt() != null ? pullRequest.getHeadPushedAt() : pullRequest.getCreatedAt();
    }

    /**
     * Reads the files one head changes against the pull request's base branch, as the pull request shows
     * them for that head, and picks out the agent configuration among them. The pull request's own file
     * list is not used: it belongs to whatever head is current when it is read, which may be a later one.
     */
    private HeadFiles readHeadFiles(String repositoryFullName, String baseRef, String headSha) {
        Optional<GithubComparisonPayload> comparison =
                githubApprovalsClient.compareCommits(repositoryFullName, baseRef, headSha);
        // GitHub cannot compare the head with the base, so its files are unknown: they count as changing agent
        // configuration, and a person looks.
        if (comparison.isEmpty()) {
            return new HeadFiles(List.of(), false);
        }
        return new HeadFiles(agentConfigPathMatcher.findAgentConfigPaths(comparison.get().files()),
                comparison.get().complete());
    }

    private static boolean isNotNewer(String status) {
        return GithubConstant.COMPARE_STATUS_BEHIND.equalsIgnoreCase(status)
                || GithubConstant.COMPARE_STATUS_IDENTICAL.equalsIgnoreCase(status);
    }

    /**
     * The agent configuration paths one head changes, and whether its file list was read whole.
     */
    private record HeadFiles(List<String> paths, boolean complete) {

        /**
         * GitHub lists at most 300 files of a comparison. A longer list may hide agent configuration past
         * its end, so it counts as changing it, and a person looks.
         */
        boolean changesAgentConfiguration() {
            return !paths.isEmpty() || !complete;
        }
    }

    /**
     * What a committed head move asks for on the new head: the check run of each guard whose record is set.
     */
    private record HeadMove(String repositoryFullName, boolean agentConfiguration, boolean uncheckedPush) {
    }
}
