package com.korur.oba.apps.kazan.pullrequestapproval.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.dto.PullRequestApprovalReview;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.request.PullRequestApprovalQueryRequest;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.response.PullRequestApprovalViewResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Query service for pull request approvals.
 */
public interface PullRequestApprovalQueryService {

    /**
     * Reads the approval view of a pull request at its current head: its
     * author, pushers and commit authors, the agent configuration it changes,
     * the approval of this head, and whether the reader may approve it, with
     * the reason when not. GitHub is read without a database transaction open.
     *
     * @param user           the reader, a person
     * @param organizationId the request's organization, the one that owns the GitHub integration
     * @param request        the repository and the pull request number
     * @return the view for this reader
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException
     *         SEC_AGENT_ACTION_REFUSED for an agent caller
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException
     *         NOT_GITHUB_NOT_CONFIGURED for another organization, NOT_GITHUB_PULL_REQUEST_FOUND when GitHub has no
     *         such pull request
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException
     *         VALIDATION naming the repository when it is not in the approval list
     */
    PullRequestApprovalViewResponse getApprovalView(User user, UUID organizationId,
                                                    PullRequestApprovalQueryRequest request);

    /**
     * Reads what an approval decision needs about a pull request: GitHub's
     * pull request, commits and changed files, the pushers Kazan recorded, the
     * agent run that opened it and the approval of its head. Performs no
     * access check; the caller has checked the organization and the
     * repository.
     *
     * @param organizationId     the organization that owns the GitHub integration
     * @param repositoryFullName the repository as the approval list spells it
     * @param number             the pull request number
     * @return the facts read now
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException
     *         NOT_GITHUB_PULL_REQUEST_FOUND when GitHub has no such pull request
     */
    PullRequestApprovalReview reviewPullRequest(UUID organizationId, String repositoryFullName, int number);
}
