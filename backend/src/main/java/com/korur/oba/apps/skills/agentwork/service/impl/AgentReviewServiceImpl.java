package com.korur.oba.apps.skills.agentwork.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentPullRequestConstant;
import com.korur.oba.apps.skills.agentwork.constant.AgentReviewConstant;
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.skills.agentwork.constant.service.AgentReviewServiceLogConstant;
import com.korur.oba.apps.skills.agentwork.dto.AgentPullRequestReviewFireText;
import com.korur.oba.apps.skills.agentwork.dto.request.AgentReviewPostRequest;
import com.korur.oba.apps.skills.agentwork.dto.response.AgentReviewResponse;
import com.korur.oba.apps.skills.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.skills.agentwork.entity.AgentRun;
import com.korur.oba.apps.skills.agentwork.enums.AgentMergeRetryStep;
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestClearance;
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestSizeCheckState;
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.skills.agentwork.enums.AgentReviewAutoMerge;
import com.korur.oba.apps.skills.agentwork.enums.AgentReviewEvent;
import com.korur.oba.apps.skills.agentwork.enums.AgentReviewFolderState;
import com.korur.oba.apps.skills.agentwork.mapper.AgentRunMapper;
import com.korur.oba.apps.skills.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.skills.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.skills.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.skills.agentwork.service.AgentPullRequestService;
import com.korur.oba.apps.skills.agentwork.service.AgentReviewService;
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewFolderValidator;
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidator;
import com.korur.oba.connect.github.client.GithubReviewerClient;
import com.korur.oba.connect.github.dto.GithubMergeStatePayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.dto.GithubReviewPayload;
import com.korur.oba.connect.routine.core.dto.RoutineFireResult;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.JsonUtil;
import com.korur.oba.shrine.agent.routine.service.AgentRoutineService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Posts the reviewer agent's reviews through {@link GithubReviewerClient} after
 * {@link AgentReviewValidator} passed every check, and turns on GitHub's auto-merge after an approval of a pull
 * request an agent run opened and Skills cleared. The head is judged before the approval is posted, and when it is
 * not cleared, an auto-merge left on by an earlier approval is turned off first, so the new approval does not merge
 * a head that must wait for a person. An approval waits for the end of the ticket's open run, and it never merges a
 * head against a request for changes or a run that crossed it: the row is read again before the approval, before
 * auto-merge is turned on and after. It runs outside a transaction, so that none is held while GitHub
 * or the routine vendor answers; what it stores, the head check {@link AgentPullRequestService#reconcile} records
 * before an approval, the head a posted review gave its verdict on and the asks for a review, is written in short
 * transactions of its own.
 *
 * Where the review list limits the reviewer agent to a folder, {@link AgentPullRequestService#applyFolderLimit} runs
 * before every post and in every sweep, only a head inside the folder is reviewed, and auto-merge is turned on only
 * where the rules of the default branch are sufficient too.
 *
 * The reviewer agent is asked for a review by a fire of its routine through {@link AgentRoutineService#fire}, which
 * logs a routine it cannot fire and a fire the vendor did not accept, so the asks here do not log either again.
 * Before an ask, {@link #removeHostedCredit} takes the credit line of the agents' hosted environment off the end of
 * the pull request's description, so the reviewer agent does not request changes for a line the agent cannot remove.
 */
@Service
@RequiredArgsConstructor
public class AgentReviewServiceImpl implements AgentReviewService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentReviewServiceImpl.class);

    private final AgentReviewValidator agentReviewValidator;
    private final AgentReviewFolderValidator agentReviewFolderValidator;
    private final GithubReviewerClient githubReviewerClient;
    private final AgentPullRequestRepository agentPullRequestRepository;
    private final AgentRunRepository agentRunRepository;
    private final AgentPullRequestService agentPullRequestService;
    private final AgentRunMapper agentRunMapper;
    private final AgentReviewProperties agentReviewProperties;
    private final AgentRoutineService agentRoutineService;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final LoggingService loggingService;

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public AgentReviewResponse post(User user, AgentReviewPostRequest request) {
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.REVIEW_POSTING, user.getId(),
                request.repository(), request.number(), request.event(), request.headSha());

        // Only the configured reviewer agent speaks for the reviewer account.
        agentReviewValidator.ensureReviewerAgent(user);
        // Without the reviewer account's token nothing can be posted, so nothing is read either.
        agentReviewValidator.ensureReviewerTokenConfigured(request.repository(), request.number());
        // The reviewer agent reviews only the repositories on the review list.
        String repository = agentReviewValidator.ensureRepositoryOrFolderListed(request.repository());
        // GitHub is read for the agent's own organization only.
        UUID organizationId = user.getAgentDetail().getOrganizationId();
        agentReviewValidator.ensureGithubEnabled(organizationId);
        // The pull request is read from GitHub, never taken from the agent, and must still be open.
        GithubPullRequestPayload pullRequest = agentReviewValidator.ensurePullRequestExists(repository,
                request.number());
        agentReviewValidator.ensurePullRequestOpen(pullRequest, repository);
        // A review is public text in the reviewer account's name, so it goes only on a pull request of an active
        // member.
        agentReviewValidator.ensureAuthorIsMember(pullRequest, organizationId, repository);
        // The review is about the commit the agent read; a newer head gets its own review.
        agentReviewValidator.ensureHeadCurrent(pullRequest, request.headSha(), repository);
        // A head that does not fit the folder may not merge by itself either, so the limit is applied before refusing.
        AgentReviewFolderState folderState = agentPullRequestService.applyFolderLimit(organizationId, repository,
                request.number(), pullRequest.baseRef(), pullRequest.defaultBranch(), pullRequest.headSha(), true);
        // A person reviews what is not inside the folder, so neither an approval nor a request for changes is posted.
        agentReviewFolderValidator.ensurePullRequestInsideFolder(folderState, repository, request.number(),
                pullRequest.headSha());

        // Find the agent run's pull request the review is about; a failed lookup ends here, with nothing posted.
        Optional<AgentPullRequest> agentPullRequest = findAgentPullRequestToJudge(organizationId, repository, request);
        // An open run can still push commits nobody reviewed, so an approval waits for its end.
        boolean approvalDuringOpenRun = isApprovalDuringOpenRun(agentPullRequest, request);
        // An older auto-merge could merge those commits, so it goes off before the refusal, which stands either way.
        turnOffOlderAutoMerge(selectClearanceToTurnOff(approvalDuringOpenRun), false, true, repository, pullRequest,
                request);
        agentReviewValidator.ensureNoOpenRunForApproval(approvalDuringOpenRun, agentPullRequest.orElse(null));
        // Judge whether the head may merge without a person, before the approval can merge it.
        AgentPullRequestClearance clearance = judgeClearance(agentPullRequest, organizationId, repository, pullRequest,
                request);
        // The approval can be the last missing requirement, so GitHub may merge or queue the pull request before a
        // later turn-off arrives; an older auto-merge is therefore turned off before the approval.
        boolean olderAutoMergeOff = turnOffOlderAutoMerge(clearance, false, false, repository, pullRequest,
                request);
        // The approval may clear only a request for changes that was on record before it was posted, so this read is
        // the last step before the post; when it fails, nothing is posted.
        String earlierLink = findEarlierChangesRequestedLink(agentPullRequest, organizationId, repository, request);
        // Post the review once in the reviewer account's name, on the commit the agent read.
        GithubReviewPayload review = githubReviewerClient.createReview(repository, request.number(),
                request.headSha(), request.event().name(), request.body());
        // Try an unconfirmed turn-off once more. Its answer is not used: GitHub may have queued the pull request in
        // between, and "off" then proves nothing.
        turnOffOlderAutoMerge(clearance, olderAutoMergeOff, true, repository, pullRequest, request);
        // Remember the verdict and its head: the sweep never asks for a review of that head again, and a crossing
        // approval sees a request for changes.
        boolean verdictStored = recordTheVerdict(agentPullRequest, organizationId, repository, pullRequest, request,
                review, earlierLink);
        // A request for changes ends an older auto-merge, also when its record failed. It comes after the record, so
        // an approval that turns auto-merge on meanwhile either sees the request or is undone here.
        boolean changesRequested = isRequestForChangesToAgentPullRequest(agentPullRequest, request);
        boolean offAfterRequest = turnOffOlderAutoMerge(selectClearanceToTurnOff(changesRequested), false, true,
                repository, pullRequest, request);
        // A cleared head loses its clearance when a request for changes or a run crossed the approval; an older
        // auto-merge then goes off.
        AgentPullRequestClearance clearanceBeforeMerge = judgeClearanceAgain(clearance, verdictStored, organizationId,
                repository, request);
        turnOffOlderAutoMerge(clearanceBeforeMerge, false, true, repository, pullRequest, request);
        // An approved pull request of an agent run that Skills has cleared is handed to GitHub's auto-merge, so it
        // merges without a person.
        AgentReviewAutoMerge autoMergeAsked = autoMergeAfterApproval(clearance, clearanceBeforeMerge,
                olderAutoMergeOff, repository, pullRequest, request);
        // A request or a run can cross that step too, and GitHub may have acted without answering, so the row is read
        // once more, whatever GitHub answered, and auto-merge goes off again when the head may no longer merge.
        AgentPullRequestClearance clearanceAfterMerge = judgeClearanceAgain(clearanceBeforeMerge, verdictStored,
                organizationId, repository, request);
        turnOffOlderAutoMerge(clearanceAfterMerge, false, true, repository, pullRequest, request);
        // Tell the reviewer agent when a person must check the pull request.
        AgentReviewAutoMerge autoMerge = selectAutoMergeAnswer(autoMergeAsked, clearanceAfterMerge, changesRequested,
                verdictStored, offAfterRequest);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.REVIEW_POSTED, user.getId(),
                repository, request.number(), request.event(), review.id(), review.state(), autoMerge);
        return agentRunMapper.toReviewResponse(review, autoMerge);
    }

    @Override
    @Transactional
    public void recordReviewAsk(UUID organizationId, String repositoryFullName, int number, String headSha) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.REVIEW_ASK_RECORDING,
                organizationId, repositoryFullName, number, headSha);

        // A person's pull request has no row, and an agent run's has none until Skills links it; both record nothing.
        int recorded = agentPullRequestRepository.recordReviewAsk(organizationId, repositoryFullName, number, headSha,
                clock.instant());

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.REVIEW_ASK_RECORDED,
                repositoryFullName, number, headSha, recorded);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isReviewHeldByOpenRun(UUID organizationId, String repositoryFullName, int number) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.REVIEW_HOLD_CHECKING,
                organizationId, repositoryFullName, number);

        // A person's pull request has no row, so no run can hold its review.
        Optional<AgentPullRequest> agentPullRequest =
                agentPullRequestRepository.findByRepositoryAndNumber(organizationId, repositoryFullName, number);
        // An open run of the ticket may still change the head, so its review waits for the end of that run.
        boolean held = isTicketInAnOpenRun(agentPullRequest);

        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.REVIEW_HOLD_CHECKED,
                repositoryFullName, number, held);
        return held;
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public boolean askForMissingReview(AgentPullRequest agentPullRequest) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.REVIEW_ASK_CHECKING,
                agentPullRequest.getId(), agentPullRequest.getHeadSha());

        // The reviewer agent whose routine is asked; unset, nobody reviews.
        UUID reviewerAgentUserId = agentReviewProperties.getAgentUserId();

        // The moment of the ask, which the wait since the last ask, or since Skills recorded the head, is measured to.
        Instant now = clock.instant();
        // Only a repository listed with a folder has its pull request read before it is known to be due.
        GithubPullRequestPayload pullRequestToLimit = findPullRequestToLimit(agentPullRequest);
        // The folder limit holds for every head, also a reviewed or refused one, so it comes before the due check.
        boolean insideFolder = applyFolderLimitWhenLimited(agentPullRequest, pullRequestToLimit);

        // A head without a verdict is due once the wait since its last ask, or else since Skills recorded it, has
        // passed, up to the allowed asks, and while its ticket has no open run. Only Skills' record is read, so a whole
        // repository costs no GitHub read here.
        boolean askDue = isReviewAskDueWithoutOpenRun(agentPullRequest, reviewerAgentUserId, now);
        // A due head is asked for by the rules of a GitHub delivery, applied to the pull request as GitHub shows it.
        boolean reviewWanted = isReviewWantedOnGithubWhenDue(agentPullRequest, pullRequestToLimit,
                reviewerAgentUserId, insideFolder, askDue);
        // Claim the ask and fire the reviewer's routine with the head to review.
        boolean asked = askTheReviewerWhenWanted(agentPullRequest, reviewerAgentUserId, now, reviewWanted);

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.REVIEW_ASK_CHECKED,
                agentPullRequest.getId(), asked);
        return asked;
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void followUpOnMerge(UUID pullRequestId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.MERGE_FOLLOWING_UP,
                pullRequestId);

        // The sweep's loop shares one persistence context, so only a read in its own transaction sees the head check.
        AgentPullRequest agentPullRequest = transactionTemplate.execute((TransactionStatus status) ->
                agentPullRequestRepository.findById(pullRequestId).orElse(null));
        // Read the review threads only of a pull request that Skills follows and that GitHub shows ready at its head.
        GithubPullRequestPayload pullRequest = findPullRequestWhenFollowed(agentPullRequest);
        // Its review threads and merge state tell what keeps it from merging.
        GithubMergeStatePayload mergeState = findMergeStateWhenFollowed(agentPullRequest, pullRequest);
        // The building agent does not see a warning in a review thread by itself, so it is told once per head.
        boolean warningDue = reportCodeQualityWarningWhenDue(agentPullRequest, mergeState);
        // What to do about a pull request stuck outside the merge queue is stored before anything is sent.
        AgentMergeRetryStep mergeRetryStep = advanceMergeRetryWhenFollowed(pullRequestId, mergeState);
        // Try the merge again, or settle or report an earlier attempt.
        applyMergeRetryStep(agentPullRequest, pullRequest, mergeRetryStep);

        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.MERGE_FOLLOWED_UP,
                pullRequestId, warningDue);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void retryStuckMerge(AgentPullRequest snapshot, GithubPullRequestPayload pullRequest) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.MERGE_RETRYING,
                snapshot.getId(), pullRequest.headSha());

        // The row may have changed since the sweep read it, so the checks see what was stored last.
        Optional<AgentPullRequest> agentPullRequest = transactionTemplate.execute((TransactionStatus status) ->
                agentPullRequestRepository.findById(snapshot.getId()));
        // The head is judged the way a new approval of it would be.
        String repository = snapshot.getRepositoryFullName();
        AgentPullRequestClearance clearance = judgeClearance(agentPullRequest, snapshot.getOrganizationId(),
                repository, pullRequest, new AgentReviewPostRequest(repository, pullRequest.number(),
                        pullRequest.headSha(), AgentReviewEvent.APPROVE, null));
        boolean cleared = clearance == AgentPullRequestClearance.CLEARED;
        // Ask GitHub whether auto-merge is still on; without an answer a person may have turned it off.
        Optional<Boolean> autoMergeOn = findWhetherAutoMergeIsOn(repository, pullRequest);
        // Without an answer a head that may merge is left as it is, and a later sweep settles the open attempt.
        boolean leftOpen = cleared && autoMergeOn.isEmpty() && isMergeStillAllowed(snapshot, pullRequest);
        // GitHub looks at the merge queue again when auto-merge is turned off and on anew.
        boolean offDue = !leftOpen && autoMergeOn.orElse(true);
        boolean firstOff = offDue && switchAutoMerge(false, repository, pullRequest);
        // An unconfirmed turn-off may have worked, so it does not stop the turn-on. A request for changes or a run
        // can cross the attempt, so the row is read right before the turn-on.
        boolean onDue = cleared && autoMergeOn.orElse(false) && isMergeStillAllowed(snapshot, pullRequest);
        boolean turnedOn = onDue && switchAutoMerge(true, repository, pullRequest);
        // They can cross the turn-on too, and GitHub may have acted without answering, so the row is read once more,
        // and auto-merge goes off again when the head may no longer merge.
        boolean stillAllowed = onDue && isMergeStillAllowed(snapshot, pullRequest);
        boolean secondOff = onDue && !stillAllowed && switchAutoMerge(false, repository, pullRequest);
        // Close an attempt that ended well, and leave any other head to a person. The last turn-off sent counts.
        boolean allowedOrOff = stillAllowed || secondOff || !onDue && firstOff;
        settleMergeRetry(snapshot.getId(), pullRequest.headSha(), leftOpen, !offDue || turnedOn && stillAllowed,
                onDue && !turnedOn, allowedOrOff);

        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.MERGE_RETRIED,
                snapshot.getId(), pullRequest.headSha(), clearance);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void removeHostedCredit(UUID organizationId, String repositoryFullName, int number) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.HOSTED_CREDIT_CHECKING,
                repositoryFullName, number);

        // Read the description of a pull request an agent run opened; a person's pull request is not read.
        String description = findAgentPullRequestDescription(organizationId, repositoryFullName, number);
        // Cut the hosted credit off the end; a description that does not end with it is left as it is.
        String descriptionWithoutCredit = selectDescriptionWithoutHostedCredit(description);
        // Send the shorter description only when there was a credit to remove.
        boolean removed = updateDescriptionWhenCreditFound(repositoryFullName, number, descriptionWithoutCredit);

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.HOSTED_CREDIT_CHECKED,
                repositoryFullName, number, removed);
    }

    /** Reads what GitHub shows on a followed pull request; null when Skills does not follow it. */
    private GithubPullRequestPayload findPullRequestWhenFollowed(AgentPullRequest agentPullRequest) {
        // Skills' own facts come first, so these cost no read; a missing token is no error on every sweep.
        if (agentPullRequest == null || agentPullRequest.getState() != AgentPullRequestState.OPEN
                || !agentReviewValidator.isRepositoryListed(agentPullRequest.getRepositoryFullName())
                || !githubReviewerClient.isTokenSet()) {
            return null;
        }
        GithubPullRequestPayload pullRequest = agentReviewValidator.ensurePullRequestExists(
                agentPullRequest.getRepositoryFullName(), agentPullRequest.getNumber());
        // A draft, a moved head or an outsider's pull request is not read any further.
        if (!agentReviewValidator.isMergeFollowed(agentPullRequest, pullRequest)) {
            return null;
        }
        return pullRequest;
    }

    private GithubMergeStatePayload findMergeStateWhenFollowed(AgentPullRequest agentPullRequest,
                                                               GithubPullRequestPayload pullRequest) {
        // A pull request that is not followed costs no read of its review threads.
        if (pullRequest == null) {
            return null;
        }
        return githubReviewerClient.readMergeState(agentPullRequest.getRepositoryFullName(),
                agentPullRequest.getNumber(), pullRequest.nodeId());
    }

    private boolean reportCodeQualityWarningWhenDue(AgentPullRequest agentPullRequest,
                                                    GithubMergeStatePayload mergeState) {
        // A pull request that is not followed was not read, and a warning that is not due is left for a later sweep.
        if (mergeState == null
                || !agentReviewValidator.isCodeQualityWarningDue(agentPullRequest, mergeState, clock.instant())) {
            return false;
        }
        agentPullRequestService.reportCodeQualityWarning(agentPullRequest);
        return true;
    }

    private AgentMergeRetryStep advanceMergeRetryWhenFollowed(UUID pullRequestId, GithubMergeStatePayload mergeState) {
        // Nothing is known about the merge of a pull request that is not followed.
        if (mergeState == null) {
            return AgentMergeRetryStep.NONE;
        }
        return agentPullRequestService.advanceMergeRetry(pullRequestId, mergeState);
    }

    private void applyMergeRetryStep(AgentPullRequest snapshot, GithubPullRequestPayload pullRequest,
                                     AgentMergeRetryStep step) {
        switch (step) {
            case ATTEMPT -> retryStuckMerge(snapshot, pullRequest);
            case CLOSE_ATTEMPT -> agentPullRequestService.closeMergeRetry(snapshot.getId(), pullRequest.headSha());
            case REPORT_LOST_ATTEMPT -> agentPullRequestService.leaveMergeToPerson(snapshot.getId(),
                    pullRequest.headSha(), AgentPullRequestConstant.COMMENT_MERGE_TURN_ON_LOST);
            case REPORT_LIMIT -> agentPullRequestService.leaveMergeToPerson(snapshot.getId(), pullRequest.headSha(),
                    AgentPullRequestConstant.COMMENT_MERGE_RETRY_LIMIT);
            // Storing the step was all there was to do.
            case NONE, RECORD_SIGHTING, FORGET_SIGHTING -> { }
        }
    }

    // Whether auto-merge is on; empty when GitHub did not answer.
    private Optional<Boolean> findWhetherAutoMergeIsOn(String repository, GithubPullRequestPayload pullRequest) {
        try {
            return Optional.of(githubReviewerClient.isAutoMergeOn(repository, pullRequest.number()));
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged as an error; a later sweep settles a cleared head, any other goes off.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.AUTO_MERGE_READ_FAILED,
                    failure, repository, pullRequest.number(), pullRequest.headSha());
            return Optional.empty();
        }
    }

    // Turns auto-merge on for the judged head, or off, and tells whether GitHub confirmed it.
    private boolean switchAutoMerge(boolean turnOn, String repository, GithubPullRequestPayload pullRequest) {
        String failureMessage = AgentReviewServiceLogConstant.AUTO_MERGE_TURN_OFF_FAILED;
        try {
            if (turnOn) {
                failureMessage = AgentReviewServiceLogConstant.AUTO_MERGE_FAILED;
                githubReviewerClient.enableAutoMerge(repository, pullRequest.number(), pullRequest.nodeId(),
                        pullRequest.headSha());
            } else {
                githubReviewerClient.disableAutoMerge(repository, pullRequest.number(), pullRequest.nodeId());
            }
            return true;
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged as an error, and settling the attempt tells a person when it matters.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, failureMessage, failure, repository,
                    pullRequest.number(), pullRequest.headSha());
            return false;
        }
    }

    // Tells from a new read of the row whether a cleared head may still merge by itself.
    private boolean isMergeStillAllowed(AgentPullRequest snapshot, GithubPullRequestPayload pullRequest) {
        try {
            return transactionTemplate.execute((TransactionStatus status) -> {
                AgentPullRequest row = agentPullRequestRepository.findById(snapshot.getId()).orElse(null);
                boolean openRun = row != null && agentRunRepository.existsByTicketIdAndStateIn(row.getTicketId(),
                        AgentRunConstant.OPEN_STATES);
                return agentReviewValidator.isMergeStillAllowed(row, snapshot, pullRequest.headSha(), openRun);
            });
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged as an error; the head counts as not allowed, so auto-merge goes off.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.AUTO_MERGE_RECHECK_FAILED,
                    failure, snapshot.getRepositoryFullName(), pullRequest.number(), pullRequest.headSha());
            return false;
        }
    }

    private void settleMergeRetry(UUID id, String headSha, boolean leftOpen, boolean endedWell, boolean turnOnFailed,
                                  boolean allowedOrOff) {
        if (leftOpen) {
            return;
        }
        // A person turned auto-merge off meanwhile, so it stays off; or it is on again for a head that may merge.
        if (endedWell) {
            agentPullRequestService.closeMergeRetry(id, headSha);
            return;
        }
        String comment = AgentPullRequestConstant.COMMENT_MERGE_NOT_CLEARED;
        // Auto-merge may be on for a head that may not merge, which matters more than a failed turn-on.
        if (!allowedOrOff) {
            comment = AgentPullRequestConstant.COMMENT_MERGE_NOT_CLEARED_STILL_ON;
        } else if (turnOnFailed) {
            comment = AgentPullRequestConstant.COMMENT_MERGE_TURN_ON_LOST;
        }
        agentPullRequestService.leaveMergeToPerson(id, headSha, comment);
    }

    /**
     * Reads the description of a pull request an agent run opened, with the reviewer account's token. A pull request
     * no agent run opened is not read, and a failed lookup or read is logged at error and answered as no description,
     * so the review is still asked for.
     *
     * @return the description, or null when no agent run opened the pull request, it has no description, or it was
     *         not read
     */
    private String findAgentPullRequestDescription(UUID organizationId, String repositoryFullName, int number) {
        try {
            Optional<UUID> agentPullRequestId = agentPullRequestRepository.findIdOf(organizationId,
                    repositoryFullName, number);
            // Only an agent run's description carries the hosted credit; a person's description is left alone.
            if (agentPullRequestId.isEmpty()) {
                return null;
            }
            return githubReviewerClient.findPullRequestDescription(repositoryFullName, number);
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; the review is still asked
            // for, because a credit left in the description stays visible and the reviewer agent flags it.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.HOSTED_CREDIT_READ_FAILED,
                    failure, repositoryFullName, number);
            return null;
        }
    }

    /**
     * Cuts the hosted credit off the end of a description: the {@link AgentReviewConstant#HOSTED_CREDIT_SEPARATOR}
     * line, {@link AgentReviewConstant#HOSTED_CREDIT_LINE} as the very last characters, and the blank lines before
     * the separator, reading "\r\n" as one line break like "\n". Everything before stays as it was. It walks back
     * over the description once, without a regular expression, so a description of many blank lines costs one pass
     * and cannot exhaust the stack.
     *
     * @return the description without the credit, or null when it does not end with the credit
     */
    private String selectDescriptionWithoutHostedCredit(String description) {
        // A pull request without a description, or one that was not read, or one without the credit line at its very
        // end, has no credit to remove.
        if (description == null || !description.endsWith(AgentReviewConstant.HOSTED_CREDIT_LINE)) {
            return null;
        }
        int separatorEnd = description.length() - AgentReviewConstant.HOSTED_CREDIT_LINE.length() - 1;
        // The credit line must start a line of its own.
        if (separatorEnd < 0 || description.charAt(separatorEnd) != '\n') {
            return null;
        }
        // A "\r\n" line break counts as one, so its "\r" is not part of the separator line.
        if (separatorEnd > 0 && description.charAt(separatorEnd - 1) == '\r') {
            separatorEnd = separatorEnd - 1;
        }
        int cut = separatorEnd - AgentReviewConstant.HOSTED_CREDIT_SEPARATOR.length();
        // The line above the credit must be exactly the separator, from the start of its line.
        if (cut < 0 || !description.startsWith(AgentReviewConstant.HOSTED_CREDIT_SEPARATOR, cut)
                || (cut > 0 && description.charAt(cut - 1) != '\n')) {
            return null;
        }
        // Walk back one line at a time over the blank lines above the separator.
        while (cut > 0) {
            int lineEnd = cut - 1;
            // A "\r\n" line break counts as one, so its "\r" is not part of the line above.
            if (lineEnd > 0 && description.charAt(lineEnd - 1) == '\r') {
                lineEnd = lineEnd - 1;
            }
            int lineStart = description.lastIndexOf('\n', lineEnd - 1) + 1;
            // The last line of the description's own text ends the walk; it is kept, without its line break.
            if (!description.substring(lineStart, lineEnd).isBlank()) {
                return description.substring(0, lineEnd);
            }
            cut = lineStart;
        }
        // Only blank lines stood above the separator, so nothing of the description is left.
        return "";
    }

    /**
     * Replaces the description with the one without the credit. A failed edit is logged at error and answered as not
     * removed, so the review is still asked for.
     *
     * @return true when GitHub took the new description
     */
    private boolean updateDescriptionWhenCreditFound(String repositoryFullName, int number,
                                                     String descriptionWithoutCredit) {
        // Without a credit to remove nothing is sent.
        if (descriptionWithoutCredit == null) {
            return false;
        }
        try {
            githubReviewerClient.updatePullRequestDescription(repositoryFullName, number, descriptionWithoutCredit);
            return true;
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; the review is still asked
            // for, because a credit left in the description stays visible and the reviewer agent flags it.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                    AgentReviewServiceLogConstant.HOSTED_CREDIT_REMOVE_FAILED, failure, repositoryFullName, number);
            return false;
        }
    }

    /**
     * Reads the pull request on GitHub when the review list limits the reviewer agent to a folder of its repository.
     *
     * @return the pull request, or null for a repository without a folder
     */
    private GithubPullRequestPayload findPullRequestToLimit(AgentPullRequest agentPullRequest) {
        // A whole repository has no limit to apply, so nothing is read for it.
        if (!agentReviewFolderValidator.isLimitedToFolder(agentPullRequest.getRepositoryFullName())) {
            return null;
        }
        return agentReviewValidator.ensurePullRequestExists(agentPullRequest.getRepositoryFullName(),
                agentPullRequest.getNumber());
    }

    /**
     * Applies the folder limit to the head GitHub shows and tells whether the reviewer agent may review it.
     *
     * @return true when the head is inside the folder, or when there is no limit to apply
     */
    private boolean applyFolderLimitWhenLimited(AgentPullRequest agentPullRequest,
                                                GithubPullRequestPayload pullRequestToLimit) {
        // Without a folder every file may be reviewed.
        if (pullRequestToLimit == null) {
            return true;
        }
        return agentPullRequestService.applyFolderLimit(agentPullRequest.getOrganizationId(),
                agentPullRequest.getRepositoryFullName(), agentPullRequest.getNumber(), pullRequestToLimit.baseRef(),
                pullRequestToLimit.defaultBranch(), pullRequestToLimit.headSha(), true)
                == AgentReviewFolderState.INSIDE;
    }

    /**
     * Tells whether a review ask is due for the row's head and no open run of its ticket holds it, because Skills would
     * refuse an approval during that run.
     */
    private boolean isReviewAskDueWithoutOpenRun(AgentPullRequest agentPullRequest, UUID reviewerAgentUserId,
                                                 Instant now) {
        // A head that is not due needs no look at the runs.
        if (!agentReviewValidator.isReviewAskDue(agentPullRequest, reviewerAgentUserId, now)) {
            return false;
        }
        // Nothing is claimed for a held head, so a sweep after the run still has every ask left.
        if (agentRunRepository.existsByTicketIdAndStateIn(agentPullRequest.getTicketId(),
                AgentRunConstant.OPEN_STATES)) {
            loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.REVIEW_ASK_HELD,
                    agentPullRequest.getId(), agentPullRequest.getHeadSha());
            return false;
        }
        return true;
    }

    /**
     * Tells whether the rules of a delivery ask for the review of a due pull request as GitHub shows it. A pull
     * request read for the folder limit is not read again, so the head asked for is the head that was judged.
     *
     * @return true when the head is inside, due and {@link AgentReviewValidator#isOpenPullRequestReviewWanted} holds
     */
    private boolean isReviewWantedOnGithubWhenDue(AgentPullRequest agentPullRequest,
                                                  GithubPullRequestPayload pullRequestToLimit,
                                                  UUID reviewerAgentUserId, boolean insideFolder,
                                                  boolean askDue) {
        // A person reviews a head that is not inside the folder, and a head that is not due is not read on GitHub.
        if (!insideFolder || !askDue) {
            return false;
        }
        GithubPullRequestPayload pullRequest = pullRequestToLimit;
        // A pull request of a whole repository was not read yet.
        if (pullRequest == null) {
            pullRequest = agentReviewValidator.ensurePullRequestExists(agentPullRequest.getRepositoryFullName(),
                    agentPullRequest.getNumber());
        }
        return agentReviewValidator.isOpenPullRequestReviewWanted(agentPullRequest, pullRequest, reviewerAgentUserId);
    }

    /**
     * Claims the ask on the row as the sweep read it: a row never asked about by its first-ask claim, any other
     * by the moment of its last ask.
     *
     * @return 1 when the ask is claimed, 0 when the row changed meanwhile or the head has a verdict
     */
    private int claimTheAsk(AgentPullRequest agentPullRequest, Instant now) {
        // A row never asked about has no moment to compare, and PostgreSQL cannot type a null bound to one.
        if (agentPullRequest.getReviewFiredAt() == null) {
            return agentPullRequestRepository.claimFirstReviewAsk(agentPullRequest.getId(),
                    agentPullRequest.getHeadSha(), now);
        }
        return agentPullRequestRepository.claimReviewAsk(agentPullRequest.getId(), agentPullRequest.getHeadSha(),
                agentPullRequest.getReviewFiredAt(), now);
    }

    /**
     * Claims the ask for the row's head and fires the reviewer's routine with the text a delivery's ask carries.
     * The claim names the ask the sweep read and commits before the fire, so a delivery or another instance's sweep
     * that asked meanwhile is not repeated, and a fire that fails is asked again only after the wait. The last ask
     * a head may get is logged at warn: if it brings no verdict either, a person reviews the pull request.
     *
     * @return true when the ask was claimed and the routine asked
     */
    private boolean askTheReviewerWhenWanted(AgentPullRequest agentPullRequest, UUID reviewerAgentUserId,
                                             Instant now, boolean reviewWanted) {
        // A pull request the rules ask no review for is left alone.
        if (!reviewWanted) {
            return false;
        }
        Boolean claimed = transactionTemplate.execute((TransactionStatus status) ->
                claimTheAsk(agentPullRequest, now) == 1);
        // A delivery or another instance's sweep asked first, or the head moved, so this sweep does not ask.
        if (!Boolean.TRUE.equals(claimed)) {
            loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.REVIEW_ASK_CLAIM_LOST,
                    agentPullRequest.getId(), agentPullRequest.getHeadSha());
            return false;
        }
        // Take the hosted credit off the description before the reviewer reads it; a failure still asks.
        removeHostedCredit(agentPullRequest.getOrganizationId(), agentPullRequest.getRepositoryFullName(),
                agentPullRequest.getNumber());
        String fireText = JsonUtil.toJson(new AgentPullRequestReviewFireText(
                AgentReviewConstant.PULL_REQUEST_REVIEW_FIRE_TEXT_VERSION,
                AgentReviewConstant.PULL_REQUEST_REVIEW_FIRE_KIND, agentPullRequest.getRepositoryFullName(),
                agentPullRequest.getNumber(), agentPullRequest.getHeadSha()));
        Optional<RoutineFireResult> fire = agentRoutineService.fire(agentPullRequest.getOrganizationId(),
                reviewerAgentUserId, fireText);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.REVIEW_ASKED,
                agentPullRequest.getId(), reviewerAgentUserId, agentPullRequest.getRepositoryFullName(),
                agentPullRequest.getNumber(), agentPullRequest.getHeadSha(), fire.isPresent());
        // After its last ask a head without a verdict waits for a person, who learns it from this warning.
        if (agentReviewValidator.isLastReviewAsk(agentPullRequest)) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.REVIEW_LAST_ASK,
                    agentPullRequest.getId(), agentPullRequest.getRepositoryFullName(), agentPullRequest.getNumber(),
                    agentPullRequest.getHeadSha(), agentReviewProperties.getMaxFiresPerHead());
        }
        return true;
    }

    /** Tells whether the ticket of an agent run's pull request has an open run. */
    private boolean isTicketInAnOpenRun(Optional<AgentPullRequest> agentPullRequest) {
        // A pull request no agent run opened has no ticket, so no run is looked up.
        if (agentPullRequest.isEmpty()) {
            return false;
        }
        return agentRunRepository.existsByTicketIdAndStateIn(agentPullRequest.get().getTicketId(),
                AgentRunConstant.OPEN_STATES);
    }

    /** Tells whether the review approves an agent run's pull request whose ticket has an open run. */
    private boolean isApprovalDuringOpenRun(Optional<AgentPullRequest> agentPullRequest,
                                            AgentReviewPostRequest request) {
        // A request for changes merges nothing, and a pull request no agent run opened has no ticket to look at.
        if (request.event() != AgentReviewEvent.APPROVE || agentPullRequest.isEmpty()) {
            return false;
        }
        return agentRunRepository.existsByTicketIdAndStateIn(agentPullRequest.get().getTicketId(),
                AgentRunConstant.OPEN_STATES);
    }

    /** Tells whether the review asks for changes to a pull request an agent run opened. */
    private boolean isRequestForChangesToAgentPullRequest(Optional<AgentPullRequest> agentPullRequest,
                                                          AgentReviewPostRequest request) {
        return request.event() == AgentReviewEvent.REQUEST_CHANGES && agentPullRequest.isPresent();
    }

    /** Selects the clearance that has an older auto-merge turned off when it must go, and left alone when not. */
    private AgentPullRequestClearance selectClearanceToTurnOff(boolean autoMergeMustGo) {
        // A head that may not merge without a person is not cleared, whatever an earlier approval said.
        if (autoMergeMustGo) {
            return AgentPullRequestClearance.NOT_CLEARED;
        }
        return AgentPullRequestClearance.NOT_ASKED;
    }

    /**
     * Reads the link of the request for changes that an approval answers, in a transaction of its own, because the
     * whole call otherwise keeps the copy of the row its first read answered. A failed read is thrown on, and so is
     * a recorded head that moved past the reviewed one: the approval would clear a request for changes on a newer
     * head.
     *
     * @return the link, or an empty string when there is none or the review does not approve an agent's pull request
     */
    private String findEarlierChangesRequestedLink(Optional<AgentPullRequest> agentPullRequest, UUID organizationId,
                                                   String repository, AgentReviewPostRequest request) {
        // Only an approval clears a request for changes, and only an agent run's pull request keeps one.
        if (request.event() != AgentReviewEvent.APPROVE || agentPullRequest.isEmpty()) {
            return "";
        }
        Optional<AgentPullRequest> rowBeforePost = transactionTemplate.execute((TransactionStatus status) ->
                agentPullRequestRepository.findByRepositoryAndNumber(organizationId, repository, request.number()));
        // Without its row the approval has nothing to clear, and its record then counts as not stored.
        if (rowBeforePost.isEmpty()) {
            return "";
        }
        agentReviewValidator.ensureRecordedHeadNotMoved(agentPullRequest.get().getHeadSha(),
                rowBeforePost.get().getHeadSha(), request.headSha(), repository);
        // The record compares with an empty string when no request for changes stands.
        if (rowBeforePost.get().getChangesRequestedUrl() == null) {
            return "";
        }
        return rowBeforePost.get().getChangesRequestedUrl();
    }

    /**
     * Records the posted verdict on the row of an agent run's pull request, so the sweep never asks for a review of
     * that head again; a person's pull request has no row and records nothing. A request for changes keeps its link,
     * and an approval clears only the link it read before it was posted, so it never clears a request that crossed it.
     * The review is already posted, so a failure never fails the post: it is logged at error, and the sweep may then
     * ask once more for a head GitHub already shows a verdict on.
     *
     * @return false when the record failed, or when the row of an approval no longer held the earlier link
     */
    private boolean recordTheVerdict(Optional<AgentPullRequest> agentPullRequest, UUID organizationId,
                                     String repository, GithubPullRequestPayload pullRequest,
                                     AgentReviewPostRequest request, GithubReviewPayload review, String earlierLink) {
        try {
            // A request for changes always writes its head and link.
            if (request.event() == AgentReviewEvent.REQUEST_CHANGES) {
                // GitHub may leave the link out; one built from the review's id is no other review's link.
                String builtLink = pullRequest.url() + AgentReviewConstant.REVIEW_LINK_FRAGMENT + review.id();
                transactionTemplate.executeWithoutResult((TransactionStatus status) ->
                        agentPullRequestRepository.recordChangesRequest(organizationId, repository, request.number(),
                                request.headSha(), Objects.requireNonNullElse(review.htmlUrl(), builtLink),
                                clock.instant()));
                return true;
            }
            Boolean approvalRecorded = transactionTemplate.execute((TransactionStatus status) ->
                    agentPullRequestRepository.recordReviewVerdict(organizationId, repository, request.number(),
                            request.headSha(), earlierLink, clock.instant()) == 1);
            // A pull request without a row has nothing to record; any other that recorded nothing got a new link.
            if (agentPullRequest.isPresent() && !Boolean.TRUE.equals(approvalRecorded)) {
                loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.APPROVAL_LINK_CHANGED,
                        repository, request.number(), request.headSha());
                return false;
            }
            return true;
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; the review stands on
            // GitHub, so failing the post would tell the reviewer agent it was not posted. No auto-merge is turned on
            // without the record, and a request for changes answers FAILED, so a person checks the pull request.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.VERDICT_RECORD_FAILED,
                    failure, repository, request.number(), request.headSha());
            return false;
        }
    }

    /**
     * Judges once more whether a head cleared for auto-merge may still merge without a person. The row and the
     * ticket's open run are read in one transaction of their own, because the whole call otherwise keeps the copy of
     * the row its first read answered. A failed read never fails the post: the head then counts as not cleared.
     *
     * @return {@link AgentPullRequestClearance#NOT_ASKED} for a head that was not cleared before,
     *         {@link AgentPullRequestClearance#CLEARED} when the approval is on record, the row is there and neither a
     *         request for changes nor an open run stands, else {@link AgentPullRequestClearance#NOT_CLEARED}
     */
    private AgentPullRequestClearance judgeClearanceAgain(AgentPullRequestClearance earlierClearance,
                                                          boolean verdictStored, UUID organizationId,
                                                          String repository, AgentReviewPostRequest request) {
        // Any other head is not handed to auto-merge, and an older one was already turned off for it.
        if (earlierClearance != AgentPullRequestClearance.CLEARED) {
            return AgentPullRequestClearance.NOT_ASKED;
        }
        // An approval that is not on record may have crossed a request for changes.
        if (!verdictStored) {
            return AgentPullRequestClearance.NOT_CLEARED;
        }
        try {
            return transactionTemplate.execute((TransactionStatus status) -> {
                Optional<AgentPullRequest> rowNow = agentPullRequestRepository.findByRepositoryAndNumber(
                        organizationId, repository, request.number());
                boolean changesRequested = rowNow.isPresent() && rowNow.get().getChangesRequestedUrl() != null;
                boolean openRun = rowNow.isPresent() && agentRunRepository.existsByTicketIdAndStateIn(
                        rowNow.get().getTicketId(), AgentRunConstant.OPEN_STATES);
                // Nothing crossed the approval, so the head may still merge.
                if (rowNow.isPresent() && !changesRequested && !openRun) {
                    return AgentPullRequestClearance.CLEARED;
                }
                loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.AUTO_MERGE_WITHHELD,
                        repository, request.number(), request.headSha(), rowNow.isPresent(), changesRequested,
                        openRun);
                return AgentPullRequestClearance.NOT_CLEARED;
            });
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; NOT_CLEARED has auto-merge
            // turned off and answers FAILED, which tells the reviewer agent that a person must check.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                    AgentReviewServiceLogConstant.AUTO_MERGE_RECHECK_FAILED, failure, repository, request.number(),
                    request.headSha());
            return AgentPullRequestClearance.NOT_CLEARED;
        }
    }

    /**
     * Selects what the reviewer agent hears about auto-merge.
     *
     * @return {@link AgentReviewAutoMerge#FAILED} when the head lost its clearance after auto-merge was asked for, or
     *         when a request for changes was not recorded or its turn-off not confirmed, else the answer so far
     */
    private AgentReviewAutoMerge selectAutoMergeAnswer(AgentReviewAutoMerge autoMergeAsked,
                                                       AgentPullRequestClearance clearanceAfterMerge,
                                                       boolean changesRequested, boolean verdictStored,
                                                       boolean offAfterRequest) {
        // GitHub may have merged or queued the pull request before the turn-off arrived.
        if (clearanceAfterMerge == AgentPullRequestClearance.NOT_CLEARED) {
            return AgentReviewAutoMerge.FAILED;
        }
        // Without its record a later step does not see the request for changes, and an older auto-merge may be on.
        if (changesRequested && (!verdictStored || !offAfterRequest)) {
            return AgentReviewAutoMerge.FAILED;
        }
        return autoMergeAsked;
    }

    /**
     * Purpose:
     * Finds the agent run's pull request that the review is about.
     *
     * Bigger picture:
     * A failed lookup is thrown on, so nothing is posted: Skills then does not know whether the pull request is an
     * agent's, an approval could merge a head nobody judged, and a request for changes would leave an older
     * auto-merge on.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-23
     * @updated 2026-12-28
     * @return the pull request's row, or empty when no agent run opened it
     */
    private Optional<AgentPullRequest> findAgentPullRequestToJudge(UUID organizationId, String repository,
                                                                   AgentReviewPostRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.ROW_FINDING,
                repository, request.number(), request.event());
        Optional<AgentPullRequest> agentPullRequest =
                agentPullRequestRepository.findByRepositoryAndNumber(organizationId, repository, request.number());
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.ROW_FOUND,
                repository, request.number(), agentPullRequest.isPresent());
        return agentPullRequest;
    }

    /**
     * Purpose:
     * Judges, before the approval is posted, whether the head may merge without a person.
     * The sweep has a head judged the same way before it tries a stuck merge again.
     *
     * Bigger picture:
     * GitHub may merge the head as soon as it is approved, so this comes first. Only a pull request an agent run
     * opened, which {@link AgentPullRequestRepository} holds, is merged this way: the reviewer agent's approval may
     * then be the last step before the merge, while a person's own pull request stays theirs to merge.
     *
     * Skills' agent configuration and push guards only post check runs that the branch rules do not require, so
     * GitHub would merge past them, through the merge queue where the branch has one. An approval therefore hands
     * GitHub only a head that Skills has read and none of its guards flagged, only a pull request into the default
     * branch, the only merge that ships, and only a pull request small enough to merge without a person, judged by
     * the repository's own size check where it has one, see {@link AgentReviewValidator#findSizeCheckState}. The
     * reviewer agent's approval stands in for a second person, so it never hands over the work of the reviewer
     * agent's own run, nor of a run Skills cannot find; {@link AgentReviewValidator#isClearedForAutoMerge} decides all
     * of that. In a repository listed with a folder,
     * {@link AgentReviewValidator#areBranchRulesSufficientForAutoMerge} must agree as well. Any other pull request
     * waits for a person.
     * A head Skills has not checked yet is read on GitHub first through {@link AgentPullRequestService#reconcile},
     * the pass the sweep runs, so an approval that comes before the sweep is not withheld for good. The row is then
     * read again in a short transaction, so the decision sees what that pass stored and not the copy read before it.
     *
     * A failure never stops the approval: it is logged at error and answered as
     * {@link AgentPullRequestClearance#NOT_JUDGED}, which counts as not cleared.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-23
     * @updated 2026-12-28
     * @return the clearance; {@link AgentPullRequestClearance#NOT_ASKED} for a request for changes or when there is no
     *         row to judge
     */
    private AgentPullRequestClearance judgeClearance(Optional<AgentPullRequest> agentPullRequest, UUID organizationId,
                                                     String repository, GithubPullRequestPayload pullRequest,
                                                     AgentReviewPostRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.CLEARANCE_JUDGING,
                repository, request.number(), request.headSha());
        // A request for changes asks for no merge, so its head is not read.
        if (request.event() != AgentReviewEvent.APPROVE) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.CLEARANCE_JUDGED,
                    repository, request.number(), AgentPullRequestClearance.NOT_ASKED);
            return AgentPullRequestClearance.NOT_ASKED;
        }
        try {
            // The sweep may not have read the head the run finished on yet, so the approval reads it now through
            // the same guards instead of waiting, and judges the row as that read left it. The row is read again
            // in a transaction of its own: outside a transaction, Spring keeps one persistence context for this
            // whole call, and a plain read would answer the copy the first read put there, with the head still
            // on record as not checked, instead of what the head check stored.
            if (agentPullRequest.isPresent() && agentPullRequest.get().getNotCheckedHeadSha() != null) {
                agentPullRequestService.reconcile(agentPullRequest.get().getId());
                agentPullRequest = transactionTemplate.execute((TransactionStatus status) ->
                        agentPullRequestRepository.findByRepositoryAndNumber(organizationId, repository,
                                request.number()));
            }
            // A pull request no agent run opened has no merge to judge.
            if (agentPullRequest.isEmpty()) {
                loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.CLEARANCE_JUDGED,
                        repository, request.number(), AgentPullRequestClearance.NOT_ASKED);
                return AgentPullRequestClearance.NOT_ASKED;
            }
            // The agent whose run opened the pull request is read, so the reviewer agent never clears its own run's
            // work; a row that names no run names no agent.
            UUID openingRunAgentUserId = null;
            if (agentPullRequest.get().getAgentRunId() != null) {
                AgentRun openingRun = agentRunRepository.findById(agentPullRequest.get().getAgentRunId()).orElse(null);
                // A run Skills cannot find names no agent either.
                if (openingRun != null) {
                    openingRunAgentUserId = openingRun.getAgentUserId();
                }
            }
            // The repository's own size check on the approved head counts what the team counts, so it is read before
            // the clearance and decides the size where the repository has one.
            AgentPullRequestSizeCheckState sizeCheck = agentReviewValidator.findSizeCheckState(repository,
                    request.number(), request.headSha());
            loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.SIZE_CHECK_READ,
                    repository, request.number(), request.headSha(), sizeCheck);
            // A pull request of the reviewer agent's own run or of a run Skills cannot find, a head Skills flagged or has
            // not read yet, a pull request into another branch, or a pull request too large to merge without a person,
            // waits for a person. In a folder the branch rules must also stop a head that falls behind or that nobody
            // reviewed; they are read last, because only a cleared head proves that GitHub named the default branch.
            if (!agentReviewValidator.isClearedForAutoMerge(agentPullRequest.get(), pullRequest, request.headSha(),
                    repository, openingRunAgentUserId, sizeCheck)
                    || (agentReviewFolderValidator.isLimitedToFolder(repository)
                    && !agentReviewValidator.areBranchRulesSufficientForAutoMerge(repository, request.number(),
                            pullRequest.defaultBranch()))) {
                loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.CLEARANCE_JUDGED,
                        repository, request.number(), AgentPullRequestClearance.NOT_CLEARED);
                return AgentPullRequestClearance.NOT_CLEARED;
            }
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.CLEARANCE_JUDGED,
                    repository, request.number(), AgentPullRequestClearance.CLEARED);
            return AgentPullRequestClearance.CLEARED;
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; NOT_JUDGED has an older
            // auto-merge turned off and tells the reviewer agent that a person must check the pull request.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                    AgentReviewServiceLogConstant.AUTO_MERGE_JUDGEMENT_FAILED, failure, repository, request.number(),
                    request.headSha());
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.CLEARANCE_JUDGED,
                    repository, request.number(), AgentPullRequestClearance.NOT_JUDGED);
            return AgentPullRequestClearance.NOT_JUDGED;
        }
    }

    /**
     * Purpose:
     * Makes one attempt to turn off an auto-merge that an earlier approval left on.
     *
     * Bigger picture:
     * Auto-merge stays on when a newer commit is pushed, so the approval could merge a head Skills did not clear, and
     * it does not end by itself when changes are requested. A failure never stops the review: it is answered as not
     * confirmed, and only the last attempt logs it at error.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-23
     * @updated 2026-12-28
     * @param alreadyOff  whether an earlier attempt confirmed that auto-merge is off
     * @param lastAttempt whether no attempt follows this one
     * @return true when auto-merge is confirmed off or may stay as it is, false when it may still be on
     */
    private boolean turnOffOlderAutoMerge(AgentPullRequestClearance clearance, boolean alreadyOff, boolean lastAttempt,
                                          String repository, GithubPullRequestPayload pullRequest,
                                          AgentReviewPostRequest request) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.AUTO_MERGE_CHECKING,
                repository, request.number(), clearance, alreadyOff);
        // A cleared head may merge, a pull request that was not judged for a merge is left alone, and a confirmed
        // turn-off needs no second one.
        if (alreadyOff || clearance == AgentPullRequestClearance.CLEARED
                || clearance == AgentPullRequestClearance.NOT_ASKED) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.AUTO_MERGE_CHECKED,
                    repository, request.number(), clearance, true);
            return true;
        }
        try {
            // Without an auto-merge there is nothing to turn off.
            if (!githubReviewerClient.isAutoMergeOn(repository, request.number())) {
                loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.AUTO_MERGE_CHECKED,
                        repository, request.number(), clearance, true);
                return true;
            }
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged as a warning, and the client logged the cause at error; an auto-merge
            // that could not be read counts as on, so the turn-off below is sent anyway.
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.AUTO_MERGE_READ_FAILED,
                    repository, request.number(), request.headSha());
        }
        try {
            githubReviewerClient.disableAutoMerge(repository, request.number(), pullRequest.nodeId());
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.AUTO_MERGE_CHECKED,
                    repository, request.number(), clearance, true);
            return true;
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged below; a failure before the approval leads to a second attempt and to
            // FAILED, which tells the reviewer agent that a person must check.
            if (lastAttempt) {
                loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                        AgentReviewServiceLogConstant.AUTO_MERGE_TURN_OFF_FAILED, failure, repository,
                        request.number(), request.headSha());
            } else {
                loggingService.warn(LOG_PREFIX, LogLayer.SERVICE,
                        AgentReviewServiceLogConstant.AUTO_MERGE_TURN_OFF_FAILED, repository, request.number(),
                        request.headSha());
            }
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.AUTO_MERGE_CHECKED,
                    repository, request.number(), clearance, false);
            return false;
        }
    }

    /**
     * Turns on GitHub's auto-merge for a cleared pull request after GitHub accepted the approval, so GitHub merges it
     * once the branch rules pass, through the merge queue where the branch has one, and answers whether it was turned
     * on. A head Skills could not judge, an older auto-merge not confirmed off before the approval, and a cleared head
     * that lost its clearance since, answer
     * {@link AgentReviewAutoMerge#FAILED}, so a person checks the pull request.
     *
     * The review is already posted when this runs, so a failure to turn auto-merge on never fails the post: it is
     * logged at error and answered as {@link AgentReviewAutoMerge#FAILED}, and a person merges. In a repository listed
     * with a folder one turn-off follows that failure, because a cleared head kept an older auto-merge on.
     */
    private AgentReviewAutoMerge autoMergeAfterApproval(AgentPullRequestClearance clearance,
                                                        AgentPullRequestClearance clearanceBeforeMerge,
                                                        boolean olderAutoMergeOff, String repository,
                                                        GithubPullRequestPayload pullRequest,
                                                        AgentReviewPostRequest request) {
        // The approval may have merged or queued a head Skills did not clear, so a person must look.
        if (!olderAutoMergeOff) {
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.AUTO_MERGE_MAY_BE_ON,
                    repository, request.number(), request.headSha());
            return AgentReviewAutoMerge.FAILED;
        }
        // Skills could not decide, or the head lost its clearance after the approval, which the reviewer agent must not
        // read as a decision against the merge.
        if (clearance == AgentPullRequestClearance.NOT_JUDGED
                || clearanceBeforeMerge == AgentPullRequestClearance.NOT_CLEARED) {
            return AgentReviewAutoMerge.FAILED;
        }
        // Only a cleared head is handed to GitHub; any other pull request waits for a person.
        if (clearance != AgentPullRequestClearance.CLEARED) {
            return AgentReviewAutoMerge.NOT_REQUESTED;
        }
        try {
            githubReviewerClient.enableAutoMerge(repository, request.number(), pullRequest.nodeId(),
                    request.headSha());
            return AgentReviewAutoMerge.ENABLED;
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; the posted review stays,
            // and FAILED tells the reviewer agent that a person must merge.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.AUTO_MERGE_FAILED,
                    failure, repository, request.number(), request.headSha());
        }
        // In a whole repository an older auto-merge stays as it is.
        if (!agentReviewFolderValidator.isLimitedToFolder(repository)) {
            return AgentReviewAutoMerge.FAILED;
        }
        try {
            // The older auto-merge is not read first, so that a failed read cannot leave it on.
            githubReviewerClient.disableAutoMerge(repository, request.number(), pullRequest.nodeId());
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; the posted review stays,
            // and FAILED tells the reviewer agent that a person must check.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                    AgentReviewServiceLogConstant.AUTO_MERGE_TURN_OFF_FAILED, failure, repository, request.number(),
                    request.headSha());
        }
        return AgentReviewAutoMerge.FAILED;
    }
}
