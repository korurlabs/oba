package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.service.AgentReviewServiceLogConstant;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentReviewPostRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentReviewResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentReviewAutoMerge;
import com.korur.oba.apps.kaya.agentwork.enums.AgentReviewEvent;
import com.korur.oba.apps.kaya.agentwork.mapper.AgentRunMapper;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentPullRequestService;
import com.korur.oba.apps.kaya.agentwork.service.AgentReviewService;
import com.korur.oba.apps.kaya.agentwork.validator.AgentReviewValidator;
import com.korur.oba.connect.github.client.GithubReviewerClient;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.dto.GithubReviewPayload;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Posts the reviewer agent's reviews through {@link GithubReviewerClient} after
 * {@link AgentReviewValidator} passed every check, and turns on GitHub's auto-merge after an approval of a pull
 * request an agent run opened and Kaya cleared. It runs outside a transaction, so that none is held while GitHub
 * answers; the only thing it stores, the head check {@link AgentPullRequestService#reconcile} records before an
 * auto-merge, is written in that method's own short transactions.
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
        // An approved pull request of an agent run that Kaya has cleared is handed to GitHub's auto-merge, so it
        // merges without a person.
        AgentReviewAutoMerge autoMerge = autoMergeAfterApproval(organizationId, repository, pullRequest, request);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.REVIEW_POSTED, user.getId(),
                repository, request.number(), request.event(), review.id(), review.state(), autoMerge);
        return agentRunMapper.toReviewResponse(review, autoMerge);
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
     * only a pull request small enough to merge without a person. The reviewer agent's approval stands in for a
     * second person, so it never hands over the work of the reviewer agent's own run, nor of a run Kaya cannot find;
     * {@link AgentReviewValidator#isClearedForAutoMerge} decides all of that. Any other pull request waits for a
     * person.
     * A head Kaya has not checked yet is read on GitHub first through {@link AgentPullRequestService#reconcile},
     * the pass the sweep runs, so an approval that comes before the sweep is not withheld for good.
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
            // the same guards instead of waiting, and judges the row as that read left it.
            if (agentPullRequest.isPresent() && agentPullRequest.get().getNotCheckedHeadSha() != null) {
                agentPullRequestService.reconcile(agentPullRequest.get().getId());
                agentPullRequest = agentPullRequestRepository.findByRepositoryAndNumber(organizationId, repository,
                        request.number());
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
            // A pull request of the reviewer agent's own run or of a run Kaya cannot find, a head Kaya flagged or has
            // not read yet, a pull request into another branch, or a pull request too large to merge without a
            // person, waits for a person.
            if (!agentReviewValidator.isClearedForAutoMerge(agentPullRequest.get(), pullRequest, request.headSha(),
                    repository, openingRunAgentUserId)) {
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
}
