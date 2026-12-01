package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentPullRequestConstant;
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.dto.embedded.AgentReviewComment;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentReviewSendCommentRequest;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentReviewSendRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentReviewSendResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.entity.AgentTicket;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestCiState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentReviewCommentKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.event.AgentRunFireRequestedEvent;
import com.korur.oba.apps.kaya.agentwork.helper.AgentPlanReader;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunSessionLinker;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunTicketReporter;
import com.korur.oba.apps.kaya.agentwork.helper.AgentTicketLock;
import com.korur.oba.apps.kaya.agentwork.helper.CiVerdict;
import com.korur.oba.apps.kaya.agentwork.helper.CountingReviewComments;
import com.korur.oba.apps.kaya.agentwork.helper.ReviewEventFilter;
import com.korur.oba.apps.kaya.agentwork.helper.RunAgentReader;
import com.korur.oba.apps.kaya.agentwork.mapper.AgentRunMapper;
import com.korur.oba.apps.kaya.agentwork.properties.AgentPullRequestProperties;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestDeliveryRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentPullRequestService;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunService;
import com.korur.oba.apps.kaya.agentwork.service.AgentTicketQueryService;
import com.korur.oba.apps.kaya.agentwork.validator.AgentPullRequestValidator;
import com.korur.oba.apps.kaya.agentwork.validator.AgentRunValidator;
import com.korur.oba.apps.kaya.identity.helper.UserAccessHelper;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.dto.GithubIssueCommentPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestFileListPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestFilePayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.dto.GithubReviewCommentPayload;
import com.korur.oba.connect.github.dto.GithubReviewPayload;
import com.korur.oba.connect.github.enums.GithubPullRequestState;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.event.AgentRunCreatedEvent;
import com.korur.oba.shrine.agent.helper.AgentConfigPathMatcher;
import com.korur.oba.shrine.agent.routine.service.AgentRoutineService;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;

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
 * when a later read fails. {@link #applyPush}, {@link #applyClose} and {@link #applyCountingEvent}
 * read nothing from GitHub, but their change step must commit when it returns: the
 * {@link TransactionTemplate} joins a transaction that is already open, so inside a caller's
 * transaction the change and the delivery ID recorded with it would wait for the caller's commit,
 * and a waiting run the change frees would be fired only then.
 *
 * CI is judged only while no run is open on the ticket, so a run's own pushes never move the
 * ticket to review in the middle of the run, and a red head never queues a CI_FIX run that the
 * one-open-run rule would refuse. The sweeper judges the head once the run has ended.
 */
@Service
@RequiredArgsConstructor
public class AgentPullRequestServiceImpl implements AgentPullRequestService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentPullRequestServiceImpl.class);

    private final AgentPullRequestRepository agentPullRequestRepository;
    private final AgentTicketQueryService agentTicketQueryService;
    private final AgentPullRequestDeliveryRepository agentPullRequestDeliveryRepository;
    private final AgentRunRepository agentRunRepository;
    private final AgentPlanReader agentPlanReader;
    private final AgentRunService agentRunService;
    private final AgentPullRequestValidator agentPullRequestValidator;
    private final AgentRunValidator agentRunValidator;
    private final AgentValidator agentValidator;
    private final AgentPullRequestProperties agentPullRequestProperties;
    private final AgentConfigPathMatcher agentConfigPathMatcher;
    private final ReviewEventFilter reviewEventFilter;
    private final AgentRunTicketReporter agentRunTicketReporter;
    private final AgentRoutineService agentRoutineService;
    private final AgentTicketLock agentTicketLock;
    private final GithubClient githubClient;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final LoggingService loggingService;
    private final EntityManager entityManager;
    private final UserAccessHelper userAccessHelper;
    private final CountingReviewComments countingReviewComments;
    private final AgentRunMapper agentRunMapper;
    private final AgentRunSessionLinker agentRunSessionLinker;
    private final RunAgentReader runAgentReader;

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public boolean applyPush(UUID organizationId, String deliveryId, String repositoryFullName, int number,
                             String headSha) {
        Optional<UUID> id = agentPullRequestRepository.findIdOf(organizationId, repositoryFullName, number);
        return id.isPresent() && movedHead(id.get(), deliveryId, headSha);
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
    public boolean applyCountingEvent(UUID organizationId, String deliveryId, String event, String repositoryFullName,
                                      int number, Instant at) {
        Optional<UUID> id = agentPullRequestRepository.findIdOf(organizationId, repositoryFullName, number);
        return id.isPresent() && recordedCountingEvent(id.get(), deliveryId, event, at);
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
        if (found.isEmpty() || found.get().getState() != AgentPullRequestState.OPEN
                || !githubClient.isEnabledFor(found.get().getOrganizationId())) {
            return;
        }
        AgentPullRequest snapshot = found.get();
        Optional<GithubPullRequestPayload> onGithub =
                githubClient.getPullRequest(snapshot.getRepositoryFullName(), snapshot.getNumber());
        if (onGithub.isEmpty()) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, PULL_REQUEST_GONE_ON_GITHUB, pullRequestId,
                    snapshot.getRepositoryFullName(), snapshot.getNumber());
            return;
        }
        GithubPullRequestState state = onGithub.get().state();
        if (state == GithubPullRequestState.MERGED || state == GithubPullRequestState.CLOSED) {
            ended(pullRequestId, null, state == GithubPullRequestState.MERGED);
            return;
        }
        String headSha = onGithub.get().headSha();
        if (headSha != null && !headSha.equalsIgnoreCase(snapshot.getHeadSha())) {
            movedHead(pullRequestId, null, headSha);
        }
        Instant latest = latestCountingEvent(snapshot);
        if (latest != null) {
            recordedCountingEvent(pullRequestId, null, null, latest);
        }
        judgeCi(pullRequestId, null);
        queuePendingFix(pullRequestId);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void queuePendingFix(UUID pullRequestId) {
        Optional<AgentPullRequest> found = agentPullRequestRepository.findById(pullRequestId);
        if (found.isEmpty() || !isPendingFixDue(found.get())
                || !githubClient.isEnabledFor(found.get().getOrganizationId())) {
            return;
        }
        AgentPullRequest snapshot = found.get();
        boolean capReached = snapshot.getFixRunsUsed() >= agentPullRequestProperties.getMaxFixRuns();
        Classification classification = capReached ? Classification.NOT_READ : classifyHead(snapshot, null);
        transactionTemplate.executeWithoutResult((TransactionStatus status) -> {
            AgentPullRequest pullRequest = lockOpen(pullRequestId);
            if (pullRequest == null || !isPendingFixDue(pullRequest)) {
                return;
            }
            Optional<UUID> agentUserId = agentOf(pullRequest);
            if (agentUserId.isEmpty()) {
                return;
            }
            if (pullRequest.getFixRunsUsed() >= agentPullRequestProperties.getMaxFixRuns()) {
                clearPendingFix(pullRequest);
                loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, FIX_CAP_REACHED, pullRequestId,
                        pullRequest.getNumber(), pullRequest.getFixRunsUsed());
                agentRunTicketReporter.move(pullRequest.getOrganizationId(), pullRequest.getTicketId(),
                        agentUserId.get(), AgentPullRequestConstant.STATUSES_RESET_TO_TODO, AgentTicketStage.TODO);
                agentRunTicketReporter.comment(pullRequest.getOrganizationId(), agentUserId.get(),
                        pullRequest.getTicketId(), String.format(AgentPullRequestConstant.COMMENT_FIX_RUNS_USED,
                                pullRequest.getNumber(), pullRequest.getFixRunsUsed()));
                return;
            }
            if (classification.hold().held()) {
                holdRun(pullRequest, AgentRunKind.FIX, classification.hold(), agentUserId.get(),
                        classification.headSha());
                return;
            }
            if (queueRun(pullRequest, AgentRunKind.FIX, agentUserId.get(), pullRequest.getPendingReviewComments(),
                    pullRequest.getPendingSentByUserId(), classification.headSha()).isPresent()) {
                clearPendingFix(pullRequest);
            }
        });
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void queuePendingFixes(UUID organizationId) {
        for (AgentPullRequest pullRequest :
                agentPullRequestRepository.findAllByStateOrderByCreatedAtAsc(AgentPullRequestState.OPEN)) {
            if (!organizationId.equals(pullRequest.getOrganizationId()) || !pullRequest.isFixPending()) {
                continue;
            }
            try {
                queuePendingFix(pullRequest.getId());
            } catch (RuntimeException e) {
                // rule-10-no-op -- reason: logged as an error for the alerting on error logs; the
                // other pull requests must still be served, and the sweeper queues this one later.
                loggingService.error(LOG_PREFIX, LogLayer.SERVICE, PENDING_FIX_FAILED, e, pullRequest.getId());
            }
        }
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public AgentRun releaseHeldRun(User caller, UUID organizationId, UUID ticketId) {
        agentValidator.ensureCallerIsNotAgent(caller, AgentPullRequestConstant.ACTION_AGENT_RUN_RELEASE);
        AgentPullRequest snapshot = agentPullRequestRepository
                .findFirstByTicketIdAndState(ticketId, AgentPullRequestState.OPEN)
                .filter((AgentPullRequest candidate) -> organizationId.equals(candidate.getOrganizationId()))
                .orElseThrow(() -> agentPullRequestValidator.pullRequestNotFound(ticketId, organizationId));
        // The held run is queued for the agent that opened the pull request, on its owner's session usage.
        userAccessHelper.requireAdminOrAgentOwner(caller, organizationId, agentOf(snapshot).stream().toList());
        // The person read the files of the head the run was held on. A head pushed since may change agent
        // configuration again, so its files are read once more, before any row is locked.
        Classification recheck = snapshot.getHeldRunKind() == null
                || sameHead(snapshot.getHeldHeadSha(), snapshot.getHeadSha()) ? null : classifyHead(snapshot, null);
        Release release = transactionTemplate.execute((TransactionStatus status) ->
                releaseLocked(caller, organizationId, ticketId, snapshot, recheck));
        if (release == null || release.run().isEmpty()) {
            throw agentPullRequestValidator.runHeldAgain(release == null ? snapshot : release.pullRequest());
        }
        return release.run().get();
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public AgentReviewSendResponse sendReview(User caller, UUID organizationId, UUID boardId, UUID ticketId,
                                              AgentReviewSendRequest request) {
        // A send spends the agent owner's session usage, so only a person sends one.
        agentValidator.ensureCallerIsNotAgent(caller, AgentConstant.ACTION_AGENT_RUN_CONTROL);
        AgentTicket ticket = agentTicketQueryService.findLiveOnBoard(organizationId, boardId, ticketId)
                .orElseThrow(() -> agentRunValidator.ticketNotInBoard(boardId, ticketId));
        AgentPullRequest snapshot = agentPullRequestRepository
                .findFirstByTicketIdAndState(ticketId, AgentPullRequestState.OPEN)
                .filter((AgentPullRequest candidate) -> organizationId.equals(candidate.getOrganizationId()))
                .orElseThrow(() -> agentPullRequestValidator.pullRequestNotFound(ticketId, organizationId));
        // The FIX run is queued for the agent that opened the pull request, on its owner's session usage.
        userAccessHelper.requireAdminOrAgentOwner(caller, organizationId, agentOf(snapshot).stream().toList());
        if (!githubClient.isEnabledFor(organizationId)) {
            throw agentPullRequestValidator.githubNotConfigured(ticketId, organizationId);
        }
        ensureFixRunPossible(ticketId, ticket.getStage(), snapshot.getFixRunsUsed());
        // The newest FIX run that took comments bounds the list of comments still to send. It is read before
        // the comments, so a FIX run another send queues while they are read shows as a moved boundary
        // under the locks.
        Instant servedBefore = latestServedFixAt(ticketId);
        // The comments are read on GitHub before any row is locked, and stored as read, so what the agent
        // is asked to fix is what the person saw, whatever is edited on GitHub afterwards.
        List<AgentReviewComment> sent = selectSent(ticketId, countingReviewComments.read(snapshot),
                request.comments());
        AgentReviewSendResponse response = transactionTemplate.execute((TransactionStatus status) ->
                sendLocked(caller, organizationId, ticketId, snapshot.getId(), sent, servedBefore,
                        request.heldHeadSha()));
        if (response == null) {
            throw agentPullRequestValidator.pullRequestNotFound(ticketId, organizationId);
        }
        return response;
    }

    /**
     * Stores the send under the pull request's row lock, then the ticket's, the order the hold before a
     * fire and a close keep. The ticket and the fix runs left are checked again, since a run may have
     * ended, been queued or pushed while GitHub was read.
     *
     * @param servedBefore     when the newest FIX run that took comments was created as the comments were
     *                         read, or null when there was none
     * @param namedHeldHeadSha the held head the send dialog showed, or null when it showed no hold
     */
    private AgentReviewSendResponse sendLocked(User caller, UUID organizationId, UUID ticketId, UUID pullRequestId,
                                               List<AgentReviewComment> sent, Instant servedBefore,
                                               String namedHeldHeadSha) {
        AgentPullRequest pullRequest = lockOpen(pullRequestId);
        if (pullRequest == null) {
            throw agentPullRequestValidator.pullRequestNotFound(ticketId, organizationId);
        }
        agentTicketLock.lock(organizationId, ticketId);
        AgentTicketStage status = agentTicketQueryService.findLive(ticketId).map(AgentTicket::getStage)
                .orElse(AgentTicketStage.DONE);
        ensureFixRunPossible(ticketId, status, pullRequest.getFixRunsUsed());
        // Sends and the pending fix queue FIX runs only under the pull request's row lock, which this send
        // holds, so through them the boundary cannot move from here to the commit. A boundary that moved
        // since the read means one of them queued a FIX run that may serve some of these comments. It is
        // checked before a send waits on an open run too, which would otherwise queue the same comments a
        // second time once that run ends.
        Instant servedNow = latestServedFixAt(ticketId);
        if (!Objects.equals(servedBefore, servedNow)) {
            throw agentPullRequestValidator.reviewSentMeanwhile(ticketId, servedBefore, servedNow);
        }
        UUID agentUserId = agentOf(pullRequest)
                .orElseThrow(() -> agentPullRequestValidator.pullRequestNotFound(ticketId, organizationId));
        if (hasOpenRun(ticketId)) {
            pullRequest.setFixPending(true);
            pullRequest.setPendingReviewComments(sent);
            pullRequest.setPendingSentByUserId(caller.getId());
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, REVIEW_PENDING, pullRequest.getId(), ticketId,
                    sent.size(), caller.getId());
            return new AgentReviewSendResponse(true, null, sent.size());
        }
        // A send releases a held run only on the head whose agent configuration paths its dialog showed. A
        // run held after the runs page loaded, or held again on another head, keeps its hold until a person has
        // seen its paths. A hold on an unread head names no head and no path, and its run reads the files
        // again before it fires.
        if (pullRequest.getHeldRunKind() != null && !sameHead(namedHeldHeadSha, pullRequest.getHeldHeadSha())) {
            throw agentPullRequestValidator.heldOnOtherHead(pullRequest, namedHeldHeadSha);
        }
        // A held run was held on the head whose agent configuration paths the send dialog showed, so the
        // send releases it on that head; a head pushed since is read again before the run fires. Without a
        // hold nobody read the changed files of any head, and a pull request whose CI is green was never
        // checked for agent configuration, so the run is queued on no head and the check before the fire
        // reads the files and holds the run on a match.
        String classifiedHeadSha = pullRequest.getHeldRunKind() != null ? pullRequest.getHeldHeadSha() : null;
        pullRequest.setHeldRunKind(null);
        pullRequest.setHeldPaths(null);
        pullRequest.setHeldHeadSha(null);
        AgentRun run = queueRun(pullRequest, AgentRunKind.FIX, agentUserId, sent, caller.getId(), classifiedHeadSha)
                .orElseThrow(() -> agentPullRequestValidator.agentNotFireable(ticketId, agentUserId));
        clearPendingFix(pullRequest);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, REVIEW_SENT, pullRequest.getId(), ticketId, run.getId(),
                sent.size(), caller.getId());
        return new AgentReviewSendResponse(false,
                agentRunMapper.toResponse(run, runAgentReader.agentOf(run), agentRunSessionLinker.kayaSessionIdOf(run)),
                sent.size());
    }

    /**
     * Refuses a send that can never become a FIX run: the ticket is done, or the pull request used every
     * FIX run.
     */
    private void ensureFixRunPossible(UUID ticketId, AgentTicketStage status, int fixRunsUsed) {
        if (status == AgentTicketStage.DONE) {
            throw agentRunValidator.ticketDone(ticketId);
        }
        int maxFixRuns = agentPullRequestProperties.getMaxFixRuns();
        if (fixRunsUsed >= maxFixRuns) {
            throw agentRunValidator.fixRunsUsed(ticketId, maxFixRuns);
        }
    }

    /**
     * Picks the selected comments from the counting ones, oldest first, so the agent reads the review in
     * the order it was written. A comment is matched by its kind and ID together, since reviews, diff
     * comments and conversation comments are GitHub lists with IDs of their own. A repeated comment is sent
     * once.
     *
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException for a kind and ID that name
     *         no counting comment still to send
     */
    private List<AgentReviewComment> selectSent(UUID ticketId, List<AgentReviewComment> counting,
                                                List<AgentReviewSendCommentRequest> named) {
        Set<CommentKey> selected = new LinkedHashSet<>();
        for (AgentReviewSendCommentRequest comment : named) {
            selected.add(new CommentKey(comment.kind(), comment.id()));
        }
        Set<CommentKey> countingKeys = new LinkedHashSet<>();
        for (AgentReviewComment comment : counting) {
            countingKeys.add(new CommentKey(comment.kind(), comment.id()));
        }
        for (CommentKey key : selected) {
            if (!countingKeys.contains(key)) {
                throw agentRunValidator.commentNotCounting(ticketId, key.kind(), key.id());
            }
        }
        return counting.stream()
                .filter((AgentReviewComment comment) -> selected.contains(new CommentKey(comment.kind(), comment.id())))
                .toList();
    }

    /**
     * Releases the held run under the pull request's row lock. A head that moved since the hold
     * releases only on the files read for it, and only when they are clean: agent configuration or
     * an unreadable list holds the run again on that head, and a head that moved again after the
     * read keeps the hold for the next release to read.
     *
     * @param recheck the head read on GitHub for this release and its files, or null when the snapshot's
     *                head was the held one
     * @return the queued run, or none when the run stays held, with the pull request as the release left it
     */
    private Release releaseLocked(User caller, UUID organizationId, UUID ticketId,
                                  AgentPullRequest snapshot, Classification recheck) {
        AgentPullRequest pullRequest = lockOpen(snapshot.getId());
        if (pullRequest == null) {
            throw agentPullRequestValidator.pullRequestNotFound(ticketId, organizationId);
        }
        agentPullRequestValidator.ensureRunHeld(pullRequest);
        agentRunValidator.ensureNoOpenRun(
                agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES),
                ticketId, caller.getId());
        // A held run builds on the plan a person approved, never on one that lost its approval.
        if (pullRequest.getPlanId() == null
                || agentPlanReader.findApproved(pullRequest.getPlanId()).isEmpty()) {
            throw agentRunValidator.nothingToRetry(ticketId);
        }
        UUID agentUserId = agentOf(pullRequest)
                .orElseThrow(() -> agentPullRequestValidator.pullRequestNotFound(ticketId, organizationId));

        AgentRunKind kind = pullRequest.getHeldRunKind();
        // The files read, by the person at the hold or by this release, must be those of the current head.
        boolean filesOfCurrentHead = recheck == null
                ? sameHead(pullRequest.getHeldHeadSha(), pullRequest.getHeadSha())
                : sameHead(snapshot.getHeadSha(), pullRequest.getHeadSha());
        if (!filesOfCurrentHead) {
            return new Release(Optional.empty(), pullRequest);
        }
        if (recheck != null && recheck.hold().held()) {
            holdRun(pullRequest, kind, recheck.hold(), agentUserId, recheck.headSha());
            return new Release(Optional.empty(), pullRequest);
        }
        // Without a recheck the held head is the recorded head, and the person read the files of that commit.
        String classifiedHeadSha = recheck == null ? pullRequest.getHeadSha() : recheck.headSha();
        pullRequest.setHeldRunKind(null);
        pullRequest.setHeldPaths(null);
        pullRequest.setHeldHeadSha(null);
        Optional<AgentRun> run = kind == AgentRunKind.FIX
                ? queueRun(pullRequest, kind, agentUserId, pullRequest.getPendingReviewComments(),
                        pullRequest.getPendingSentByUserId(), classifiedHeadSha)
                : queueRun(pullRequest, kind, agentUserId, null, null, classifiedHeadSha);
        if (run.isEmpty()) {
            throw agentPullRequestValidator.agentNotFireable(ticketId, agentUserId);
        }
        if (kind == AgentRunKind.FIX) {
            clearPendingFix(pullRequest);
        }
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, HELD_RUN_RELEASED, pullRequest.getId(), ticketId, kind,
                caller.getId(), run.get().getId());
        return new Release(run, pullRequest);
    }

    @Override
    @Transactional
    public boolean holdBeforeFire(AgentRun run) {
        if (run.getKind() != AgentRunKind.FIX && run.getKind() != AgentRunKind.CI_FIX) {
            return false;
        }
        Optional<AgentPullRequest> found = agentPullRequestRepository
                .findFirstByTicketIdAndState(run.getTicketId(), AgentPullRequestState.OPEN);
        if (found.isEmpty()) {
            return endWithoutOpenPullRequest(run);
        }
        AgentPullRequest snapshot = found.get();
        Classification classification = classifyHead(snapshot, run.getClassifiedHeadSha());
        if (classification.hold().held()) {
            return holdInsteadOfFire(run, snapshot.getId(), classification);
        }
        if (!sameHead(classification.headSha(), run.getClassifiedHeadSha())) {
            agentRunRepository.recordClassifiedHead(run.getId(), classification.headSha(), AgentRunState.QUEUED);
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, HEAD_CLASSIFIED_BEFORE_FIRE, run.getId(),
                    snapshot.getId(), run.getClassifiedHeadSha(), classification.headSha());
        }
        return false;
    }

    /**
     * Holds a queued fix run on the pull request instead of firing it. The run never ran, so its round
     * is given back, and a FIX run's review comments become the pull request's pending fix again, which
     * the release queues.
     *
     * The hold starts from the row as the lock found it, so a push, a merge or review comments that a
     * webhook recorded while GitHub was read are kept. A head recorded meanwhile still holds the run:
     * the hold names the head whose files were read, and a release reads the files of any other head
     * before it queues a run.
     *
     * @return true: the run is held, or it or the pull request ended meanwhile
     */
    private boolean holdInsteadOfFire(AgentRun run, UUID pullRequestId, Classification classification) {
        String headSha = classification.headSha();
        AgentPullRequest pullRequest = lockOpen(pullRequestId);
        agentTicketLock.lock(run.getOrganizationId(), run.getTicketId());
        // A close cancels the ticket's open runs itself. A merge leaves no open pull request to hold the run
        // on, and a run left queued would fire later on the head these files held.
        String reason = pullRequest == null
                ? AgentPullRequestConstant.REASON_PULL_REQUEST_ENDED
                : AgentPullRequestConstant.REASON_HELD_BEFORE_FIRE;
        if (agentRunRepository.end(run.getId(), AgentRunState.CANCELLED, reason, null, AgentRunConstant.QUEUED_STATES,
                clock.instant()) == 0) {
            return true;
        }
        if (pullRequest == null) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, RUN_ENDED_PULL_REQUEST_ENDED, run.getId(),
                    run.getTicketId(), headSha);
            return true;
        }
        if (run.getKind() == AgentRunKind.CI_FIX) {
            pullRequest.setCiRoundsUsed(Math.max(0, pullRequest.getCiRoundsUsed() - 1));
        } else {
            pullRequest.setFixRunsUsed(Math.max(0, pullRequest.getFixRunsUsed() - 1));
            if (!pullRequest.isFixPending()) {
                pullRequest.setFixPending(true);
                pullRequest.setPendingReviewComments(run.getReviewComments());
                pullRequest.setPendingSentByUserId(run.getSentByUserId());
            }
        }
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, RUN_HELD_BEFORE_FIRE, run.getId(), pullRequestId, headSha);
        holdRun(pullRequest, run.getKind(), classification.hold(), run.getAgentUserId(), headSha);
        return true;
    }

    /**
     * Ends a queued fix run whose ticket has no open pull request left: it merged or closed while the run
     * waited for its fire. A close cancels the ticket's open runs itself and a merge does not, and a fix
     * run fired without an open pull request would build on a head nobody checked.
     *
     * Locks the ticket before the run, the order every run end on a ticket keeps.
     *
     * @return true: the run is not fired, whether this ended it or it ended meanwhile
     */
    private boolean endWithoutOpenPullRequest(AgentRun run) {
        agentTicketLock.lock(run.getOrganizationId(), run.getTicketId());
        if (agentRunRepository.end(run.getId(), AgentRunState.CANCELLED,
                AgentPullRequestConstant.REASON_PULL_REQUEST_ENDED, null, AgentRunConstant.QUEUED_STATES,
                clock.instant()) > 0) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, RUN_ENDED_PULL_REQUEST_ENDED, run.getId(),
                    run.getTicketId(), run.getClassifiedHeadSha());
        }
        return true;
    }

    // ── Changes, each in its own transaction ────────────────────────────────

    private boolean movedHead(UUID id, String deliveryId, String headSha) {
        Boolean moved = transactionTemplate.execute((TransactionStatus status) -> {
            AgentPullRequest pullRequest = lockOpen(id);
            if (pullRequest == null || !isFirstDelivery(pullRequest, deliveryId, GithubConstant.EVENT_PULL_REQUEST)
                    || headSha == null || headSha.equalsIgnoreCase(pullRequest.getHeadSha())) {
                return false;
            }
            pullRequest.setHeadSha(headSha);
            pullRequest.setHeadPushedAt(clock.instant());
            pullRequest.setCiState(AgentPullRequestCiState.PENDING);
            pullRequest.setCiFailures(null);
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, HEAD_MOVED, id, pullRequest.getNumber(), headSha);
            return true;
        });
        return Boolean.TRUE.equals(moved);
    }

    private boolean ended(UUID id, String deliveryId, boolean merged) {
        Boolean ended = transactionTemplate.execute((TransactionStatus status) -> {
            AgentPullRequest pullRequest = lockOpen(id);
            if (pullRequest == null
                    || !isFirstDelivery(pullRequest, deliveryId, GithubConstant.EVENT_PULL_REQUEST)) {
                return false;
            }
            pullRequest.setState(merged ? AgentPullRequestState.MERGED : AgentPullRequestState.CLOSED);
            pullRequest.setHeldRunKind(null);
            pullRequest.setHeldPaths(null);
            pullRequest.setHeldHeadSha(null);
            clearPendingFix(pullRequest);
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PULL_REQUEST_ENDED, id, pullRequest.getNumber(),
                    pullRequest.getState(), pullRequest.getTicketId());

            Optional<UUID> agentUserId = agentOf(pullRequest);
            if (!merged) {
                agentRunService.cancelOpenRuns(pullRequest.getOrganizationId(), pullRequest.getTicketId(),
                        AgentPullRequestConstant.REASON_PULL_REQUEST_CLOSED);
            }
            if (agentUserId.isPresent()) {
                if (!merged) {
                    agentRunTicketReporter.move(pullRequest.getOrganizationId(), pullRequest.getTicketId(),
                            agentUserId.get(), AgentPullRequestConstant.STATUSES_RESET_TO_TODO, AgentTicketStage.TODO);
                }
                agentRunTicketReporter.comment(pullRequest.getOrganizationId(), agentUserId.get(),
                        pullRequest.getTicketId(), String.format(merged ? AgentPullRequestConstant.COMMENT_MERGED
                                : AgentPullRequestConstant.COMMENT_CLOSED, pullRequest.getNumber()));
            }
            endWaitsFor(pullRequest.getTicketId());
            return true;
        });
        return Boolean.TRUE.equals(ended);
    }

    private boolean recordedCountingEvent(UUID id, String deliveryId, String event, Instant at) {
        Boolean recorded = transactionTemplate.execute((TransactionStatus status) -> {
            AgentPullRequest pullRequest = lockOpen(id);
            if (pullRequest == null || !isFirstDelivery(pullRequest, deliveryId, event)) {
                return false;
            }
            if (pullRequest.getLastCountingEventAt() != null && !at.isAfter(pullRequest.getLastCountingEventAt())) {
                return false;
            }
            pullRequest.setLastCountingEventAt(at);
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, COUNTING_EVENT_RECORDED, id, pullRequest.getNumber(), at);
            return true;
        });
        return Boolean.TRUE.equals(recorded);
    }

    /**
     * Judges the head of an open pull request once and acts on a red verdict: a PENDING head is read
     * on GitHub, a RED head whose CI_FIX run is due is fixed or held.
     */
    private void judgeCi(UUID id, String deliveryId) {
        Optional<AgentPullRequest> found = agentPullRequestRepository.findById(id);
        if (found.isEmpty() || found.get().getState() != AgentPullRequestState.OPEN
                || found.get().getHeadSha() == null) {
            return;
        }
        AgentPullRequest snapshot = found.get();
        if (hasOpenRun(snapshot.getTicketId())) {
            loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, CI_DEFERRED_RUN_OPEN, id, snapshot.getTicketId());
            return;
        }
        AgentPullRequestCiState observed = snapshot.getCiState();
        String headSha = snapshot.getHeadSha();
        CiVerdict verdict;
        if (observed == AgentPullRequestCiState.PENDING) {
            verdict = CiVerdict.of(githubClient.listWorkflowRuns(snapshot.getRepositoryFullName(), headSha), snapshot,
                    pushedAt(snapshot), clock.instant(), agentPullRequestProperties.getCiMissingAfter());
            if (verdict.state() == AgentPullRequestCiState.PENDING) {
                return;
            }
        } else if (observed == AgentPullRequestCiState.RED && isCiFixDue(snapshot)) {
            verdict = new CiVerdict(AgentPullRequestCiState.RED, List.of());
        } else {
            return;
        }
        Classification classification = verdict.state() == AgentPullRequestCiState.RED && isCiFixDue(snapshot)
                ? classifyHead(snapshot, null) : Classification.NOT_READ;
        transactionTemplate.executeWithoutResult((TransactionStatus status) -> {
            AgentPullRequest pullRequest = lockOpen(id);
            if (pullRequest == null || pullRequest.getCiState() != observed
                    || !headSha.equalsIgnoreCase(pullRequest.getHeadSha()) || hasOpenRun(pullRequest.getTicketId())
                    || !isFirstDelivery(pullRequest, deliveryId, GithubConstant.EVENT_WORKFLOW_RUN)) {
                return;
            }
            Optional<UUID> agentUserId = agentOf(pullRequest);
            if (agentUserId.isEmpty()) {
                return;
            }
            if (observed == AgentPullRequestCiState.PENDING) {
                pullRequest.setCiFailures(verdict.state() == AgentPullRequestCiState.RED ? verdict.failures() : null);
                applyVerdict(pullRequest, verdict.state(), agentUserId.get());
            }
            if (verdict.state() == AgentPullRequestCiState.RED && isCiFixDue(pullRequest)) {
                if (classification.hold().held()) {
                    holdRun(pullRequest, AgentRunKind.CI_FIX, classification.hold(), agentUserId.get(),
                            classification.headSha());
                } else {
                    queueRun(pullRequest, AgentRunKind.CI_FIX, agentUserId.get(), null, null,
                            classification.headSha());
                }
            }
        });
    }

    // ── Steps inside a transaction ──────────────────────────────────────────

    private void applyVerdict(AgentPullRequest pullRequest, AgentPullRequestCiState verdict, UUID agentUserId) {
        pullRequest.setCiState(verdict);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CI_VERDICT, pullRequest.getId(), pullRequest.getNumber(),
                pullRequest.getHeadSha(), verdict, pullRequest.getCiRoundsUsed());
        String comment;
        if (verdict == AgentPullRequestCiState.GREEN) {
            comment = String.format(AgentPullRequestConstant.COMMENT_CI_GREEN, pullRequest.getNumber());
        } else if (verdict == AgentPullRequestCiState.NONE) {
            comment = String.format(AgentPullRequestConstant.COMMENT_CI_NOT_RUN, pullRequest.getNumber(),
                    agentPullRequestProperties.getCiMissingAfter().toMinutes());
        } else if (!CiVerdict.hasFixRoundLeft(pullRequest.getCiRoundsUsed(), agentPullRequestProperties.getMaxCiRounds())) {
            agentRunTicketReporter.move(pullRequest.getOrganizationId(), pullRequest.getTicketId(), agentUserId,
                    AgentPullRequestConstant.STATUSES_RESET_TO_TODO, AgentTicketStage.TODO);
            agentRunTicketReporter.comment(pullRequest.getOrganizationId(), agentUserId, pullRequest.getTicketId(),
                    String.format(AgentPullRequestConstant.COMMENT_CI_ROUNDS_USED, pullRequest.getCiRoundsUsed(),
                            pullRequest.getNumber()));
            return;
        } else {
            return;
        }
        agentRunTicketReporter.move(pullRequest.getOrganizationId(), pullRequest.getTicketId(), agentUserId,
                AgentPullRequestConstant.STATUSES_LEFT_FOR_REVIEW, AgentTicketStage.IN_REVIEW);
        agentRunTicketReporter.comment(pullRequest.getOrganizationId(), agentUserId, pullRequest.getTicketId(),
                comment);
    }

    /**
     * Holds a FIX or CI_FIX run on the head whose changed files were read, and names that head and the
     * agent configuration paths, or the unreadable list, in a ticket comment.
     *
     * @param headSha the head whose changed files the hold read
     */
    private void holdRun(AgentPullRequest pullRequest, AgentRunKind kind, Hold hold, UUID agentUserId,
                         String headSha) {
        pullRequest.setHeldRunKind(kind);
        pullRequest.setHeldPaths(hold.paths().toArray(new String[0]));
        pullRequest.setHeldHeadSha(headSha);
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, RUN_HELD, pullRequest.getId(), pullRequest.getNumber(),
                kind, hold.unreadable(), hold.paths());
        String heldOn = headSha == null ? AgentPullRequestConstant.HELD_ON_UNREAD_HEAD
                : String.format(AgentPullRequestConstant.HELD_ON_COMMIT, headSha);
        String comment = hold.unreadable()
                ? String.format(AgentPullRequestConstant.COMMENT_HELD_FILES_UNREADABLE, kind, pullRequest.getNumber(),
                        heldOn)
                : String.format(AgentPullRequestConstant.COMMENT_HELD_AGENT_CONFIG, kind, pullRequest.getNumber(), heldOn,
                        String.join(AgentPullRequestConstant.PATH_LIST_SEPARATOR, hold.paths()));
        agentRunTicketReporter.comment(pullRequest.getOrganizationId(), agentUserId, pullRequest.getTicketId(), comment);
    }

    /**
     * Stores a QUEUED run for the pull request and fires it after the commit. The caller checked
     * under the row lock that no run is open on the ticket; a run another path queued meanwhile
     * makes the one-open-run index refuse this one, which rolls the whole change back.
     *
     * @param classifiedHeadSha the head whose changed files were read for agent configuration before
     *                          the run was queued, which the check before the fire compares with GitHub;
     *                          null when no files were read, so that check reads them
     * @return the run, or empty when the ticket is gone or DONE or the agent cannot be fired
     */
    private Optional<AgentRun> queueRun(AgentPullRequest pullRequest, AgentRunKind kind, UUID agentUserId,
                                        List<AgentReviewComment> reviewComments, UUID sentByUserId,
                                        String classifiedHeadSha) {
        Optional<AgentTicket> ticket = agentTicketQueryService.findLive(pullRequest.getTicketId());
        if (ticket.isEmpty() || ticket.get().getStage() == AgentTicketStage.DONE) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RUN_NOT_QUEUED_TICKET_CLOSED, pullRequest.getId(),
                    pullRequest.getTicketId(), kind);
            return Optional.empty();
        }
        Optional<UUID> ownerUserId = agentRoutineService.findFiringOwner(pullRequest.getOrganizationId(), agentUserId);
        if (ownerUserId.isEmpty()) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, RUN_NOT_QUEUED_NOT_FIREABLE, pullRequest.getId(),
                    pullRequest.getTicketId(), agentUserId, kind);
            return Optional.empty();
        }
        AgentRun run;
        try {
            run = agentRunRepository.saveAndFlush(AgentRun.builder()
                    .organizationId(pullRequest.getOrganizationId())
                    .ticketId(pullRequest.getTicketId())
                    .agentUserId(agentUserId)
                    .agentOwnerUserId(ownerUserId.get())
                    .kind(kind)
                    .planId(pullRequest.getPlanId())
                    .reviewComments(reviewComments)
                    .sentByUserId(sentByUserId)
                    .classifiedHeadSha(classifiedHeadSha)
                    .build());
        } catch (DataIntegrityViolationException exception) {
            agentRunValidator.ensureNoParallelRun(exception, pullRequest.getTicketId(), agentUserId);
            throw exception;
        }
        // Announced inside the transaction, so pull request approval refuses the owner of this run's agent
        // as soon as the run commits.
        applicationEventPublisher.publishEvent(new AgentRunCreatedEvent(run.getOrganizationId(), run.getTicketId(),
                run.getId(), run.getAgentUserId(), run.getAgentOwnerUserId()));
        if (kind == AgentRunKind.CI_FIX) {
            pullRequest.setCiRoundsUsed(pullRequest.getCiRoundsUsed() + 1);
        } else {
            pullRequest.setFixRunsUsed(pullRequest.getFixRunsUsed() + 1);
        }
        applicationEventPublisher.publishEvent(new AgentRunFireRequestedEvent(pullRequest.getOrganizationId(),
                agentUserId));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RUN_QUEUED, pullRequest.getId(), pullRequest.getTicketId(),
                run.getId(), kind);
        return Optional.of(run);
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

    private static void clearPendingFix(AgentPullRequest pullRequest) {
        pullRequest.setFixPending(false);
        pullRequest.setPendingReviewComments(null);
        pullRequest.setPendingSentByUserId(null);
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
     * The agent of the run that opened the pull request: the agent whose name the loop writes in and
     * whose routine fires its fix runs.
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

    /**
     * When the ticket's newest FIX run that took review comments was created, the boundary of the
     * comments still to send; null when no FIX run took any.
     */
    private Instant latestServedFixAt(UUID ticketId) {
        return agentRunRepository.findLatestServedCreatedAt(ticketId, AgentRunKind.FIX, AgentRunState.QUEUED)
                .orElse(null);
    }

    private boolean hasOpenRun(UUID ticketId) {
        return agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES);
    }

    private boolean isPendingFixDue(AgentPullRequest pullRequest) {
        return pullRequest.getState() == AgentPullRequestState.OPEN
                && pullRequest.isFixPending()
                && pullRequest.getHeldRunKind() == null
                && !hasOpenRun(pullRequest.getTicketId());
    }

    /**
     * A CI_FIX run is due on a red head while rounds are left, nothing is held and no CI_FIX run
     * was queued since the head was pushed: a fix run that failed without a push, or that a person
     * cancelled, is retried by a person, not again by Kaya.
     */
    private boolean isCiFixDue(AgentPullRequest pullRequest) {
        return pullRequest.getHeldRunKind() == null
                && CiVerdict.hasFixRoundLeft(pullRequest.getCiRoundsUsed(), agentPullRequestProperties.getMaxCiRounds())
                && !agentRunRepository.existsByTicketIdAndKindAndCreatedAtAfter(pullRequest.getTicketId(),
                        AgentRunKind.CI_FIX, pushedAt(pullRequest));
    }

    /**
     * Whether two head SHAs name the same commit, compared without regard to case as the rest of the
     * loop compares them; two unknown heads count as the same.
     */
    private static boolean sameHead(String first, String second) {
        return first == null ? second == null : first.equalsIgnoreCase(second);
    }

    private static Instant pushedAt(AgentPullRequest pullRequest) {
        return pullRequest.getHeadPushedAt() != null ? pullRequest.getHeadPushedAt() : pullRequest.getCreatedAt();
    }

    /**
     * Reads the pull request's head on GitHub and the files it changes, and says whether a run on that
     * head must wait for a person. Runs are queued and held on the head this returns, never on the head
     * oba recorded, which a webhook may not have moved yet.
     *
     * GitHub's list of a pull request's files is read in pages, one request each, while the head may move
     * (https://docs.github.com/en/rest/pulls/pulls#list-pull-requests-files). So the head is read before
     * and after the files, and the list must show that it was read on the head read first, as
     * {@link #readHold} checks. A head that cannot be read or moved in between holds the run as an
     * unreadable list does: a list read while the head moved away and back again may describe the other
     * head.
     *
     * @param classifiedHeadSha a head whose files were read before, which is not read again; null to read
     *                          the files of whatever head GitHub names
     */
    private Classification classifyHead(AgentPullRequest pullRequest, String classifiedHeadSha) {
        GithubPullRequestPayload head = readHead(pullRequest);
        if (head == null) {
            return new Classification(null, Hold.UNREADABLE);
        }
        String headSha = head.headSha();
        if (sameHead(headSha, classifiedHeadSha)) {
            return new Classification(headSha, Hold.NONE);
        }
        Hold hold = readHold(pullRequest, head);
        if (hold.unreadable()) {
            return new Classification(headSha, hold);
        }
        GithubPullRequestPayload headAfterRead = readHead(pullRequest);
        String headShaAfterRead = headAfterRead == null ? null : headAfterRead.headSha();
        if (!sameHead(headSha, headShaAfterRead)) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, HEAD_MOVED_DURING_READ,
                    pullRequest.getRepositoryFullName(), pullRequest.getNumber(), headSha, headShaAfterRead);
            return new Classification(headSha, Hold.UNREADABLE);
        }
        return new Classification(headSha, hold);
    }

    /**
     * Reads the changed files of the pull request on the head read right before them. A failed or partial
     * read holds the run, and so does a list that does not show it was read on that head, so a file list
     * Kaya could not see in full on that head never lets agent configuration through.
     *
     * Each entry names the commit GitHub read it from: the head for a file the pull request adds or
     * changes, the base for a file it removes. Whoever pushes can move the head away and back while the
     * pages are read, to a commit whose own changes only remove files, so that a page read on it names
     * nothing but the base. The list is therefore held when the number of entries differs from the number
     * of files GitHub counts on the head, which a page cut short or left empty changes, and when a page
     * holds no entry naming the head, as {@link #pageReadOnHead} checks. A clean pull request is held the
     * same way when any page of its list holds only removals: one that only removes files, one with a full
     * page of removals, and one whose shorter last page holds only removals, such as 101 files whose last
     * in GitHub's order is a removal. Removals in a row that cross a page boundary do not hold the run as
     * long as each page keeps an entry that is not a removal. Such a run waits for a person who reads the
     * diff and releases it: holding a rare clean pull request costs less than firing on files read from
     * another commit. A removed agent configuration path is still found from its path.
     *
     * @param head the pull request as read on GitHub right before the files: the head the entries must
     *             name and the number of files GitHub counts on it
     */
    private Hold readHold(AgentPullRequest pullRequest, GithubPullRequestPayload head) {
        GithubPullRequestFileListPayload files;
        try {
            files = githubClient.listPullRequestFiles(pullRequest.getRepositoryFullName(), pullRequest.getNumber());
        } catch (RuntimeException e) {
            // rule-10-no-op -- reason: logged as an error, and the failure is surfaced as a held
            // run with a comment on the ticket naming the unreadable file list; a person reads the
            // diff and releases it.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, FILES_UNREADABLE, e,
                    pullRequest.getRepositoryFullName(), pullRequest.getNumber());
            return Hold.UNREADABLE;
        }
        if (!files.complete()) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, FILES_UNREADABLE, pullRequest.getRepositoryFullName(),
                    pullRequest.getNumber());
            return Hold.UNREADABLE;
        }
        List<GithubPullRequestFilePayload> entries = files.files();
        if (head.changedFiles() == null || head.changedFiles().intValue() != entries.size()) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, FILES_COUNT_DIFFERS, pullRequest.getRepositoryFullName(),
                    pullRequest.getNumber(), head.headSha(), entries.size(), head.changedFiles());
            return Hold.UNREADABLE;
        }
        // Every page GitHub served but the last is full, so these chunks are the pages as they were read.
        for (int start = 0; start < entries.size(); start += GithubConstant.ACTIVITY_PER_PAGE) {
            List<GithubPullRequestFilePayload> page = entries.subList(start,
                    Math.min(entries.size(), start + GithubConstant.ACTIVITY_PER_PAGE));
            int pageNumber = GithubConstant.FIRST_PAGE + start / GithubConstant.ACTIVITY_PER_PAGE;
            if (!pageReadOnHead(pullRequest, head.headSha(), page, pageNumber)) {
                return Hold.UNREADABLE;
            }
        }
        List<String> paths = agentConfigPathMatcher.findAgentConfigPaths(entries);
        return paths.isEmpty() ? Hold.NONE : new Hold(true, false, List.copyOf(paths));
    }

    /**
     * Whether one page of the files list shows it was read on the head: every entry but a removal names the
     * head, and at least one entry does, because a removal names the base on whatever head it was read.
     *
     * @param pageNumber the page as GitHub numbers it, for the log
     */
    private boolean pageReadOnHead(AgentPullRequest pullRequest, String headSha,
                                   List<GithubPullRequestFilePayload> page, int pageNumber) {
        boolean namesTheHead = false;
        for (GithubPullRequestFilePayload file : page) {
            if (GithubConstant.FILE_STATUS_REMOVED.equals(file.status())) {
                continue;
            }
            if (!sameHead(headSha, file.commitSha())) {
                loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, FILES_OF_ANOTHER_COMMIT,
                        pullRequest.getRepositoryFullName(), pullRequest.getNumber(), headSha, file.filename(),
                        file.commitSha());
                return false;
            }
            namesTheHead = true;
        }
        if (!namesTheHead) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, FILES_PAGE_WITHOUT_HEAD,
                    pullRequest.getRepositoryFullName(), pullRequest.getNumber(), headSha, pageNumber);
        }
        return namesTheHead;
    }

    /**
     * The pull request as GitHub holds it now, with its head; null when GitHub cannot be read or names no
     * head, which holds the run, as an unreadable file list does.
     */
    private GithubPullRequestPayload readHead(AgentPullRequest pullRequest) {
        Optional<GithubPullRequestPayload> onGithub;
        try {
            onGithub = githubClient.getPullRequest(pullRequest.getRepositoryFullName(), pullRequest.getNumber());
        } catch (RuntimeException e) {
            // rule-10-no-op -- reason: logged as an error, and the failure is surfaced as a held run with
            // a comment on the ticket naming the unreadable file list; a person reads the diff and
            // releases it.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, HEAD_UNREADABLE, e,
                    pullRequest.getRepositoryFullName(), pullRequest.getNumber());
            return null;
        }
        GithubPullRequestPayload head = onGithub
                .filter((GithubPullRequestPayload found) -> found.headSha() != null)
                .orElse(null);
        if (head == null) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, HEAD_UNREADABLE, pullRequest.getRepositoryFullName(),
                    pullRequest.getNumber());
        }
        return head;
    }

    /**
     * The newest review or comment on the pull request that counts for the agent, read on GitHub
     * for the deliveries the webhook may have lost.
     */
    private Instant latestCountingEvent(AgentPullRequest pullRequest) {
        String repository = pullRequest.getRepositoryFullName();
        int number = pullRequest.getNumber();
        Instant latest = null;
        for (GithubReviewPayload review : githubClient.listReviews(repository, number)) {
            if (reviewEventFilter.countsReview(review)) {
                latest = later(latest, review.submittedAt());
            }
        }
        for (GithubReviewCommentPayload comment : githubClient.listReviewComments(repository, number)) {
            if (reviewEventFilter.countsReviewComment(comment)) {
                latest = later(latest, comment.createdAt());
            }
        }
        for (GithubIssueCommentPayload comment : githubClient.listIssueComments(repository, number)) {
            if (reviewEventFilter.countsIssueComment(comment)) {
                latest = later(latest, comment.createdAt());
            }
        }
        return latest;
    }

    private static Instant later(Instant current, Instant candidate) {
        if (candidate == null) {
            return current;
        }
        return current == null || candidate.isAfter(current) ? candidate : current;
    }

    /**
     * Whether a run must wait for a person, and why: the file list could not be read in full, or
     * it names agent configuration paths.
     */
    private record Hold(boolean held, boolean unreadable, List<String> paths) {

        private static final Hold NONE = new Hold(false, false, List.of());
        private static final Hold UNREADABLE = new Hold(true, true, List.of());
    }

    /**
     * A head read on GitHub and the hold its changed files call for.
     *
     * @param headSha the head whose files were read, which a run is queued or held on; null when no head
     *                was read
     * @param hold    whether a run on that head waits for a person
     */
    private record Classification(String headSha, Hold hold) {

        // Nothing was read; a run queued on no head reads the files right before it fires.
        private static final Classification NOT_READ = new Classification(null, Hold.NONE);
    }

    /**
     * The outcome of a release under the row lock: the queued run, or none when the run stays held,
     * and the pull request as the release left it, whose hold a refusal names.
     */
    private record Release(Optional<AgentRun> run, AgentPullRequest pullRequest) {
    }

    /**
     * What names one review comment on a pull request: the GitHub list it comes from and its ID in that
     * list.
     */
    private record CommentKey(AgentReviewCommentKind kind, Long id) {
    }
}
