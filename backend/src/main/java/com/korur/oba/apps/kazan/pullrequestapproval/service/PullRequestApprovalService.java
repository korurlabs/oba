package com.korur.oba.apps.kazan.pullrequestapproval.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.dto.request.PullRequestApprovalRequest;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.response.PullRequestApprovalResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Command service for pull request approvals.
 */
public interface PullRequestApprovalService {

    /**
     * Approves a pull request at the head commit the approver saw: stores the
     * approval and posts the "Kazan human approval" check run with conclusion
     * success on that commit through the approvals App. The checks run in
     * this order: an agent caller, the organization of the GitHub
     * integration, the GitHub login on the approver's membership of that
     * organization, the approval list, the approvals App, the head, the
     * commits, the four-eyes rule.
     *
     * When the head already holds an approval whose check GitHub has not
     * confirmed, a pending one, the request completes that approval instead
     * of storing a second: the check an earlier attempt posted for it is
     * adopted, or the check is posted now. The stored approver stays the
     * approver, and the caller must pass every check above before anything
     * is looked up or posted, so a person who may not approve the head can
     * never complete another person's approval of it. Two people completing
     * the same pending approval at once may each post a check; both carry
     * the approval's ID as their external ID, so both point at the stored
     * approval.
     *
     * @param user           the approver, a person
     * @param organizationId the request's organization, the one that owns the GitHub integration
     * @param request        the repository, the pull request number and the head commit
     * @return the stored approval with its check run, which for a completed pending approval names its first
     *         approver
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException
     *         SEC_AGENT_ACTION_REFUSED for an agent caller; SEC_PULL_REQUEST_APPROVAL_REFUSED naming the reason when
     *         the membership holds no GitHub login, or the approver opened, pushed to or wrote a commit of the pull
     *         request, or owns the agent whose run opened it or owned it when that run was created
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException
     *         NOT_GITHUB_NOT_CONFIGURED for another organization, NOT_GITHUB_PULL_REQUEST_FOUND when GitHub has no
     *         such pull request
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException
     *         VALIDATION naming the repository when it is not in the approval list, the commit whose author has no
     *         GitHub login, or the commit limit when GitHub lists only part of the commits
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException
     *         CONFLICT naming the current head when the head moved since the approver looked; CONFLICT naming only
     *         the head when another approval of it was stored at the same time and is not complete, so the request
     *         can be repeated; DUPLICATE_ENTITY when the head is approved already and GitHub holds its check
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException
     *         INT_GITHUB_NOT_CONFIGURED when a key of the approvals App is blank
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException
     *         a GHB error when GitHub refused the check post or gave no clear answer to it (a rate limit answers
     *         503 instead); after an unclear answer without a check found, UPS_GITHUB_UNREACHABLE, and the approval
     *         stays pending so the same request can be repeated. A refused post is answered with the approval
     *         instead when another person completed it with an accepted check meanwhile
     */
    PullRequestApprovalResponse approve(User user, UUID organizationId, PullRequestApprovalRequest request);
}
