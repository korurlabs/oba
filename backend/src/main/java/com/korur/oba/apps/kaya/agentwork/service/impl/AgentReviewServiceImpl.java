package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.service.AgentReviewServiceLogConstant;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentReviewPostRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentReviewResponse;
import com.korur.oba.apps.kaya.agentwork.mapper.AgentRunMapper;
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
 * {@link AgentReviewValidator} passed every check. It runs outside a transaction, because it stores nothing and
 * only calls GitHub.
 */
@Service
@RequiredArgsConstructor
public class AgentReviewServiceImpl implements AgentReviewService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentReviewServiceImpl.class);

    private final AgentReviewValidator agentReviewValidator;
    private final GithubReviewerClient githubReviewerClient;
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
        // An approval counts toward the merge rule, so it goes only to a pull request of an active member.
        agentReviewValidator.ensureAuthorIsMemberForApproval(request.event(), pullRequest, organizationId,
                repository);
        // The review is about the commit the agent read; a newer head gets its own review.
        agentReviewValidator.ensureHeadCurrent(pullRequest, request.headSha(), repository);

        // Post the review once in the reviewer account's name, on the commit the agent read.
        GithubReviewPayload review = githubReviewerClient.createReview(repository, request.number(),
                request.headSha(), request.event().name(), request.body());

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentReviewServiceLogConstant.REVIEW_POSTED, user.getId(),
                repository, request.number(), request.event(), review.id(), review.state());
        return agentRunMapper.toReviewResponse(review);
    }
}
