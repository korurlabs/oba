package com.korur.oba.apps.kaya.agentwork.service.impl;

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
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentReviewConstant;
import com.korur.oba.apps.kaya.agentwork.constant.service.AgentReviewServiceLogConstant;
import com.korur.oba.apps.kaya.agentwork.dto.AgentPullRequestReviewFireText;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentReviewPostRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentReviewResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestSizeCheckState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentReviewAutoMerge;
import com.korur.oba.apps.kaya.agentwork.enums.AgentReviewEvent;
import com.korur.oba.apps.kaya.agentwork.mapper.AgentRunMapper;
import com.korur.oba.apps.kaya.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentPullRequestService;
import com.korur.oba.apps.kaya.agentwork.service.AgentReviewService;
import com.korur.oba.apps.kaya.agentwork.validator.AgentReviewValidator;
import com.korur.oba.connect.github.client.GithubReviewerClient;
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.dto.GithubCheckRunListPayload;
import com.korur.oba.connect.github.dto.GithubCheckRunPayload;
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
 * request an agent run opened and Kaya cleared. It runs outside a transaction, so that none is held while GitHub
 * or the routine vendor answers; what it stores, the head check {@link AgentPullRequestService#reconcile} records
 * before an auto-merge, the head a posted review gave its verdict on and the asks for a review, is written in short
 * transactions of its own.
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
        String repository = agentReviewValidator.ensureRepositoryListed(request.repository());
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

        // Post the review once in the reviewer account's name, on the commit the agent read.
        GithubReviewPayload review = githubReviewerClient.createReview(repository, request.number(),
                request.headSha(), request.event().name(), request.body());
        // Remember the head that got the verdict, so the sweep never asks for a review of it again.
        recordTheVerdict(organizationId, repository, request);
        // An approved pull request of an agent run that Kaya has cleared is handed to GitHub's auto-merge, so it
        // merges without a person.
        AgentReviewAutoMerge autoMerge = autoMergeAfterApproval(organizationId, repository, pullRequest, request);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.REVIEW_POSTED, user.getId(),
                repository, request.number(), request.event(), review.id(), review.state(), autoMerge);
        return agentRunMapper.toReviewResponse(review, autoMerge);
    }

    @Override
    @Transactional
    public void recordReviewAsk(UUID organizationId, String repositoryFullName, int number, String headSha) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.REVIEW_ASK_RECORDING,
                organizationId, repositoryFullName, number, headSha);

        // Only a pull request an agent run opened has a row; a person's pull request records nothing.
        int recorded = agentPullRequestRepository.recordReviewAsk(organizationId, repositoryFullName, number, headSha,
                clock.instant());

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.REVIEW_ASK_RECORDED,
                repositoryFullName, number, headSha, recorded);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public boolean askForMissingReview(AgentPullRequest agentPullRequest) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.REVIEW_ASK_CHECKING,
                agentPullRequest.getId(), agentPullRequest.getHeadSha());

        // The reviewer agent whose routine is asked; unset, nobody reviews.
        UUID reviewerAgentUserId = agentReviewProperties.getAgentUserId();
        // The moment of the ask, which the wait since the last ask is measured to.
        Instant now = clock.instant();
        // Only a head without a verdict, not asked for within the wait nor as often as allowed, is due; Kaya's own
        // record decides, so a pull request that is not due costs no GitHub read.
        boolean askDue = agentReviewValidator.isReviewAskDue(agentPullRequest, reviewerAgentUserId, now);
        // A due head is asked for by the rules of a GitHub delivery, applied to the pull request as GitHub shows it.
        boolean reviewWanted = isReviewWantedOnGithubWhenDue(agentPullRequest, reviewerAgentUserId, askDue);
        // Claim the ask and fire the reviewer's routine with the head to review.
        boolean asked = askTheReviewerWhenWanted(agentPullRequest, reviewerAgentUserId, now, reviewWanted);

        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.REVIEW_ASK_CHECKED,
                agentPullRequest.getId(), asked);
        return asked;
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
     * Reads a due pull request on GitHub and tells whether the rules of a delivery ask for its review.
     *
     * @return true when the head is due and {@link AgentReviewValidator#isOpenPullRequestReviewWanted} holds
     */
    private boolean isReviewWantedOnGithubWhenDue(AgentPullRequest agentPullRequest, UUID reviewerAgentUserId,
                                                  boolean askDue) {
        // A head that is not due is not read on GitHub.
        if (!askDue) {
            return false;
        }
        GithubPullRequestPayload pullRequest = agentReviewValidator.ensurePullRequestExists(
                agentPullRequest.getRepositoryFullName(), agentPullRequest.getNumber());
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

    /**
     * Records the head the posted review gave its verdict on, on the row of an agent run's pull request, so the
     * sweep never asks for a review of that head again; a person's pull request has no row and records nothing.
     * The review is already posted, so a failure never fails the post: it is logged at error, and the sweep may then
     * ask once more for a head GitHub already shows a verdict on.
     */
    private void recordTheVerdict(UUID organizationId, String repository, AgentReviewPostRequest request) {
        try {
            transactionTemplate.executeWithoutResult((TransactionStatus status) ->
                    agentPullRequestRepository.recordReviewVerdict(organizationId, repository, request.number(),
                            request.headSha(), clock.instant()));
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; the review stands on
            // GitHub, so failing the post would tell the reviewer agent it was not posted, and the missing record
            // costs at most the few asks a head may get.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.VERDICT_RECORD_FAILED,
                    failure, repository, request.number(), request.headSha());
        }
    }

    /**
     * Turns on GitHub's auto-merge for the pull request after GitHub accepted the approval, so the merge queue
     * merges it once the branch rules pass, and answers whether it was turned on. Only a pull request an agent run
     * opened, which {@link AgentPullRequestRepository} holds, is merged this way: the reviewer agent's approval may
     * then be the last step before the merge, while a person's own pull request stays theirs to merge. A request for
     * changes asks for no merge.
     *
     * Kaya's agent configuration and push guards only post check runs that the branch rules do not require, so the
     * merge queue would merge past them. An approval therefore hands the merge queue only a head that Kaya has read
     * and none of its guards flagged, only a pull request into the default branch, the only merge that ships, and
     * only a pull request small enough to merge without a person, judged by the repository's own size check where
     * it has one, see {@link #findSizeCheckState}. The reviewer agent's approval stands in for a
     * second person, so it never hands over the work of the reviewer agent's own run, nor of a run Kaya cannot find;
     * {@link AgentReviewValidator#isClearedForAutoMerge} decides all of that. Any other pull request waits for a
     * person.
     * A head Kaya has not checked yet is read on GitHub first through {@link AgentPullRequestService#reconcile},
     * the pass the sweep runs, so an approval that comes before the sweep is not withheld for good. The row is then
     * read again in a short transaction, so the decision sees what that pass stored and not the copy read before it.
     *
     * The review is already posted when this runs, so a failure, also of the lookup, never fails the post: it is
     * logged at error and answered as {@link AgentReviewAutoMerge#FAILED}, and a person merges as before.
     */
    private AgentReviewAutoMerge autoMergeAfterApproval(UUID organizationId, String repository,
                                                        GithubPullRequestPayload pullRequest,
                                                        AgentReviewPostRequest request) {
        // A request for changes asks for no merge.
        if (request.event() != AgentReviewEvent.APPROVE) {
            return AgentReviewAutoMerge.NOT_REQUESTED;
        }
        try {
            Optional<AgentPullRequest> agentPullRequest = agentPullRequestRepository.findByRepositoryAndNumber(
                    organizationId, repository, request.number());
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
            // A pull request no agent run opened stays for a person to merge.
            if (agentPullRequest.isEmpty()) {
                return AgentReviewAutoMerge.NOT_REQUESTED;
            }
            // The agent whose run opened the pull request is read, so the reviewer agent never clears its own run's
            // work; a row that names no run names no agent.
            UUID openingRunAgentUserId = null;
            if (agentPullRequest.get().getAgentRunId() != null) {
                AgentRun openingRun = agentRunRepository.findById(agentPullRequest.get().getAgentRunId()).orElse(null);
                // A run Kaya cannot find names no agent either.
                if (openingRun != null) {
                    openingRunAgentUserId = openingRun.getAgentUserId();
                }
            }
            // The repository's own size check on the approved head counts what the team counts, so it is read before
            // the clearance and decides the size where the repository has one.
            AgentPullRequestSizeCheckState sizeCheck = findSizeCheckState(repository, request.number(),
                    request.headSha());
            loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.SIZE_CHECK_READ,
                    repository, request.number(), request.headSha(), sizeCheck);
            // A pull request of the reviewer agent's own run or of a run Kaya cannot find, a head Kaya flagged or has
            // not read yet, a pull request into another branch, or a pull request too large to merge without a
            // person, waits for a person.
            if (!agentReviewValidator.isClearedForAutoMerge(agentPullRequest.get(), pullRequest, request.headSha(),
                    repository, openingRunAgentUserId, sizeCheck)) {
                return AgentReviewAutoMerge.NOT_REQUESTED;
            }
            githubReviewerClient.enableAutoMerge(repository, request.number(), pullRequest.nodeId(),
                    request.headSha());
            return AgentReviewAutoMerge.ENABLED;
        } catch (RuntimeException failure) {
            // The posted review stays; FAILED tells the reviewer agent that a person must merge.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.AUTO_MERGE_FAILED,
                    failure, repository, request.number(), request.headSha());
            return AgentReviewAutoMerge.FAILED;
        }
    }

    /**
     * Reads the runs of the repository's own size check, {@link AgentReviewConstant#AUTO_MERGE_SIZE_CHECK_NAME}, on
     * the approved head and tells what they say about the pull request's size.
     *
     * Every pull request event starts a run of the size check, and a newer run cancels one still running, so a head
     * can carry several runs. The check passed only when every run that judged the head concluded success and none
     * is still queued or running; a cancelled run judged nothing and is left out. A head without any run of the
     * check belongs to a repository without it. A failed read, a list longer than one read, or a head whose runs
     * were all cancelled cannot show that the check passed, so each counts as not passed: an outage never lets a
     * larger pull request merge without a person. The failed read is logged at error.
     *
     * @return {@link AgentPullRequestSizeCheckState#PASSED}, {@link AgentPullRequestSizeCheckState#NOT_PASSED} or
     *         {@link AgentPullRequestSizeCheckState#ABSENT} by the rules above
     */
    private AgentPullRequestSizeCheckState findSizeCheckState(String repository, int number, String approvedHeadSha) {
        GithubCheckRunListPayload sizeCheckRuns;
        try {
            sizeCheckRuns = githubReviewerClient.listCheckRuns(repository, number, approvedHeadSha,
                    AgentReviewConstant.AUTO_MERGE_SIZE_CHECK_NAME);
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; the review is already
            // posted, and a size check that could not be read counts as not passed, so a person merges the pull
            // request instead of the merge queue.
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.SIZE_CHECK_READ_FAILED,
                    failure, repository, number, approvedHeadSha, AgentReviewConstant.AUTO_MERGE_SIZE_CHECK_NAME);
            return AgentPullRequestSizeCheckState.NOT_PASSED;
        }
        // A list cut off after one read may hide a run that did not pass.
        if (!sizeCheckRuns.complete()) {
            return AgentPullRequestSizeCheckState.NOT_PASSED;
        }
        // A head without any run of the size check belongs to a repository without that check.
        if (sizeCheckRuns.checkRuns().isEmpty()) {
            return AgentPullRequestSizeCheckState.ABSENT;
        }
        boolean anyRunJudgedTheHead = false;
        // Look at every run of the size check on the head.
        for (GithubCheckRunPayload checkRun : sizeCheckRuns.checkRuns()) {
            // A cancelled run stopped before it judged the head, so it says nothing about the size.
            if (GithubConstant.CHECK_RUN_CONCLUSION_CANCELLED.equals(checkRun.conclusion())) {
                continue;
            }
            // A run still queued or running, or one that concluded anything but success, has not let the head pass.
            if (!GithubConstant.CHECK_RUN_CONCLUSION_SUCCESS.equals(checkRun.conclusion())) {
                return AgentPullRequestSizeCheckState.NOT_PASSED;
            }
            anyRunJudgedTheHead = true;
        }
        // Runs that were all cancelled never judged the head, so the check has not passed on it.
        if (!anyRunJudgedTheHead) {
            return AgentPullRequestSizeCheckState.NOT_PASSED;
        }
        return AgentPullRequestSizeCheckState.PASSED;
    }
}
