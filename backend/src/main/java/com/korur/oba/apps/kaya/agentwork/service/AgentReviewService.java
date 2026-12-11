package com.korur.oba.apps.kaya.agentwork.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentReviewPostRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentReviewResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Command service for the reviews the reviewer agent posts on pull requests. GitHub holds the review; after an
 * approval of an agent's pull request that Kaya has cleared, GitHub's auto-merge is turned on as well.
 */
public interface AgentReviewService {

    /**
     * Posts the reviewer agent's review of a pull request through
     * {@link com.korur.oba.connect.github.client.GithubReviewerClient}, in the name of the reviewer account. The
     * checks of {@link com.korur.oba.apps.kaya.agentwork.validator.AgentReviewValidator} run in this order: the
     * reviewer agent, the reviewer account's token, the review list, the GitHub integration of the agent's
     * organization, the pull request and that it is open, the author's membership, the head.
     * Nothing is posted unless every check passes.
     *
     * After GitHub accepted an approval, GitHub's auto-merge is turned on for the approved head when the pull
     * request is an agent's pull request that Kaya has cleared, as
     * {@link com.korur.oba.apps.kaya.agentwork.validator.AgentReviewValidator#isClearedForAutoMerge} decides: Kaya
     * knows the run that opened it and that run is not the reviewer agent's own, Kaya read the approved head, none of
     * its guards flagged the pull request, it merges into the default branch, and it is small enough to merge without
     * a person.
     * Its outcome is part of the answer and never fails the post.
     *
     * @param user    the caller, the reviewer agent through its machine token
     * @param request the repository, the pull request number, the head the review was written on, the event and
     *                the text
     * @return the review GitHub stored, with what became of auto-merge
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException
     *         AGW_REVIEW_NOT_REVIEWER_AGENT for any caller but the reviewer agent; AGW_REVIEW_AUTHOR_NOT_MEMBER for
     *         a pull request whose author is no active member of the agent's organization
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException
     *         AGW_REVIEW_REPOSITORY_NOT_ALLOWED naming the repository when it is not in the review list
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException
     *         AGW_GITHUB_NOT_CONFIGURED for an organization without the GitHub integration;
     *         AGW_GITHUB_PULL_REQUEST_NOT_FOUND when GitHub has no such pull request
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException
     *         AGW_REVIEW_PULL_REQUEST_NOT_OPEN naming the state; AGW_REVIEW_HEAD_MOVED naming both commits
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException
     *         INT_GITHUB_NOT_CONFIGURED when the reviewer account's token is blank
     * @throws com.korur.oba.connect.github.exception.GithubOutcomeUnknownException
     *         when GitHub may have stored the review without saying so
     */
    AgentReviewResponse post(User user, AgentReviewPostRequest request);
}
