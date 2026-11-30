package com.korur.oba.apps.kazan.pullrequestapproval.validator;

// 1. Framework-level
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.pullrequestapproval.constant.PullRequestApprovalConstant;
import com.korur.oba.apps.kazan.pullrequestapproval.constant.PullRequestApprovalExceptionLogConstant;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.PullRequestApprovalReview;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.PullRequestRunLink;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.projection.PullRequestApprovalCheckProjection;
import com.korur.oba.apps.kazan.pullrequestapproval.enums.PullRequestApprovalRefusal;
import com.korur.oba.apps.kazan.pullrequestapproval.properties.PullRequestApprovalProperties;
import com.korur.oba.apps.kazan.pullrequestapproval.repository.PullRequestApprovalRepository;
import com.korur.oba.connect.github.client.GithubApprovalsClient;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.dto.GithubCommitListPayload;
import com.korur.oba.connect.github.dto.GithubCommitPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.dojo.exception.enums.ExceptionStateError;
import com.korur.oba.dojo.exception.enums.ExceptionValidationError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Validator for pull request approvals: the GitHub integration, the
 * approver's GitHub login, the approval list, the pull request and its head,
 * and the four-eyes rule.
 *
 * A person approves only when they never opened the pull request, never
 * pushed to it, never authored a commit of it and do not own the agent whose
 * run opened it. The author and the pushers come from GitHub, which an agent
 * acting as its person cannot forge; commit authors and the run are facts an
 * agent controls, so they only add refusals. The approver is compared by the
 * login on their membership of the organization that owns the GitHub
 * integration, which only an administrator of that organization sets, never
 * by a login stated in another organization.
 *
 * Every refusal here answers a request the approver may not make, an
 * expected 4xx and no server fault, so it is logged at warn. A blank key of
 * the approvals App is a server fault and is logged at error, as GitHub's own
 * failures are by the GitHub clients.
 */
@Component
@RequiredArgsConstructor
public class PullRequestApprovalValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(PullRequestApprovalValidator.class);

    private final GithubClient githubClient;
    private final GithubApprovalsClient githubApprovalsClient;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final PullRequestApprovalRepository pullRequestApprovalRepository;
    private final PullRequestApprovalProperties pullRequestApprovalProperties;
    private final LoggingService loggingService;

    /**
     * Ensures the organization may use the GitHub integration: every key is
     * set and the organization is the configured one. A request from any other
     * organization is answered as if GitHub were not connected.
     *
     * @param organizationId the request's organization
     * @throws NotFoundException NOT_GITHUB_NOT_CONFIGURED otherwise
     */
    public void ensureGithubEnabled(UUID organizationId) {
        if (!githubClient.isEnabledFor(organizationId)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    PullRequestApprovalExceptionLogConstant.GITHUB_NOT_CONFIGURED, organizationId);
            throw new NotFoundException(
                    ExceptionDomainKazanError.NOT_GITHUB_NOT_CONFIGURED,
                    Map.of(PullRequestApprovalConstant.FIELD_ORGANIZATION_ID, organizationId));
        }
    }

    /**
     * Finds the GitHub login on the person's live membership of the
     * organization. Only that membership counts: a login the person holds in
     * another organization is never read.
     *
     * @param organizationId the organization that owns the GitHub integration
     * @param userId         the approver
     * @return the login; null when the membership holds none
     */
    public String findApproverLogin(UUID organizationId, UUID userId) {
        return organizationMemberQueryService.findMember(organizationId, userId)
                .map(OrganizationMember::getGithubLogin)
                .filter((String login) -> !login.isBlank())
                .orElse(null);
    }

    /**
     * Ensures the person's membership of the organization holds a GitHub
     * login and returns it.
     *
     * @param organizationId the organization that owns the GitHub integration
     * @param userId         the approver
     * @return the login
     * @throws ForbiddenException SEC_PULL_REQUEST_APPROVAL_REFUSED with reason NO_GITHUB_LOGIN otherwise
     */
    public String ensureApproverLogin(UUID organizationId, UUID userId) {
        String login = findApproverLogin(organizationId, userId);
        if (login == null) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    PullRequestApprovalExceptionLogConstant.APPROVER_WITHOUT_GITHUB_LOGIN, organizationId, userId);
            throw refused(PullRequestApprovalRefusal.NO_GITHUB_LOGIN);
        }
        return login;
    }

    /**
     * Ensures the repository is in the approval list and returns it as the
     * list spells it, so every approval of one repository is stored under one
     * name. GitHub names are compared ignoring case, as GitHub does.
     *
     * @param repository the repository the request names, as "owner/name"
     * @return the repository as the approval list spells it
     * @throws ValidationException VALIDATION naming the repository when it is not listed
     */
    public String ensureRepositoryListed(String repository) {
        for (String listed : pullRequestApprovalProperties.getRepositories()) {
            if (listed.trim().equalsIgnoreCase(repository.trim())) {
                return listed.trim();
            }
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                PullRequestApprovalExceptionLogConstant.REPOSITORY_NOT_LISTED, repository);
        throw new ValidationException(ExceptionValidationError.VALIDATION,
                Map.of(PullRequestApprovalConstant.FIELD_REPOSITORY, repository));
    }

    /**
     * Ensures the approvals App can post the check before anything is read
     * or stored, so an approval is never stored that GitHub cannot see.
     *
     * @param repositoryFullName the repository as the approval list spells it
     * @param number             the pull request number
     * @throws InternalServerErrorException INT_GITHUB_NOT_CONFIGURED when a key of the approvals App is blank
     */
    public void ensureApprovalsAppConfigured(String repositoryFullName, int number) {
        if (!githubApprovalsClient.isConfigured()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    PullRequestApprovalExceptionLogConstant.APPROVALS_APP_NOT_CONFIGURED, repositoryFullName, number);
            throw new InternalServerErrorException(ExceptionDomainGithubError.INT_GITHUB_NOT_CONFIGURED);
        }
    }

    /**
     * Ensures GitHub has the pull request in the repository and returns it.
     *
     * @param repositoryFullName the repository as "owner/name"
     * @param number             the pull request number
     * @return the pull request as GitHub returned it
     * @throws NotFoundException NOT_GITHUB_PULL_REQUEST_FOUND when GitHub has no such pull request
     */
    public GithubPullRequestPayload ensurePullRequestExists(String repositoryFullName, int number) {
        return githubClient.getPullRequest(repositoryFullName, number)
                .orElseThrow(() -> {
                    loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                            PullRequestApprovalExceptionLogConstant.GITHUB_PULL_REQUEST_NOT_FOUND,
                            repositoryFullName, number);
                    return new NotFoundException(
                            ExceptionDomainKazanError.NOT_GITHUB_PULL_REQUEST_FOUND,
                            Map.of(PullRequestApprovalConstant.FIELD_NUMBER, number));
                });
    }

    /**
     * Ensures the commit the approver saw is still the pull request's head. A
     * push after the approver looked makes a head they did not see.
     *
     * @param review  the pull request as read now
     * @param headSha the head commit the request names
     * @throws ConflictException CONFLICT naming both commits when the head moved
     */
    public void ensureHeadCurrent(PullRequestApprovalReview review, String headSha) {
        String currentHeadSha = review.pullRequest().headSha();
        if (!currentHeadSha.equals(headSha)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, PullRequestApprovalExceptionLogConstant.HEAD_MOVED,
                    review.repositoryFullName(), review.pullRequest().number(), headSha, currentHeadSha);
            throw new ConflictException(ExceptionStateError.CONFLICT,
                    Map.of(PullRequestApprovalConstant.FIELD_HEAD_SHA, headSha,
                            PullRequestApprovalConstant.FIELD_CURRENT_HEAD_SHA, currentHeadSha));
        }
    }

    /**
     * Finds why the person cannot approve the pull request at its head. The
     * checks run in the order of {@link PullRequestApprovalRefusal}, and the
     * first that applies is the answer.
     *
     * The head counts as approved only once GitHub holds the approval's
     * check. An approval stored without one is pending: it is no refusal, so
     * a person who passes every other check may approve again and thereby
     * complete it.
     *
     * @param review         the pull request as read now
     * @param approverLogin  the login on the approver's membership, null when it holds none
     * @param approverUserId the approver
     * @return the refusal; empty when the person may approve
     */
    public Optional<PullRequestApprovalRefusal> findRefusal(PullRequestApprovalReview review, String approverLogin,
                                                            UUID approverUserId) {
        if (approverLogin == null) {
            return Optional.of(PullRequestApprovalRefusal.NO_GITHUB_LOGIN);
        }
        if (!review.commits().complete()) {
            return Optional.of(PullRequestApprovalRefusal.COMMITS_INCOMPLETE);
        }
        if (findCommitWithoutLogin(review.commits()).isPresent()) {
            return Optional.of(PullRequestApprovalRefusal.COMMIT_WITHOUT_LOGIN);
        }
        if (approverLogin.equalsIgnoreCase(review.pullRequest().authorLogin())) {
            return Optional.of(PullRequestApprovalRefusal.PULL_REQUEST_AUTHOR);
        }
        if (containsIgnoringCase(review.pusherLogins(), approverLogin)) {
            return Optional.of(PullRequestApprovalRefusal.PUSHER);
        }
        if (containsIgnoringCase(review.commitAuthorLogins(), approverLogin)) {
            return Optional.of(PullRequestApprovalRefusal.COMMIT_AUTHOR);
        }
        if (review.runLink() != null && ownsTheAgentOfTheRun(review.runLink(), approverUserId)) {
            return Optional.of(PullRequestApprovalRefusal.AGENT_OWNER);
        }
        if (review.approval() != null && review.approval().getCheckRunId() != null) {
            return Optional.of(PullRequestApprovalRefusal.ALREADY_APPROVED);
        }
        return Optional.empty();
    }

    /**
     * Ensures the person may approve the pull request at its head.
     *
     * @param review         the pull request as read now
     * @param approverLogin  the login on the approver's membership, null when it holds none
     * @param approverUserId the approver
     * @throws ValidationException VALIDATION naming the commit limit or the commit whose author has no GitHub login
     * @throws ForbiddenException  SEC_PULL_REQUEST_APPROVAL_REFUSED naming the reason when the approver has no
     *                             login, opened, pushed to or wrote the pull request, or owns the agent that opened it
     *                             or owned it when its run was created
     * @throws ConflictException   DUPLICATE_ENTITY naming the head when the head is approved already and GitHub
     *                             holds its check
     */
    public void ensureApprovable(PullRequestApprovalReview review, String approverLogin, UUID approverUserId) {
        Optional<PullRequestApprovalRefusal> refusal = findRefusal(review, approverLogin, approverUserId);
        if (refusal.isEmpty()) {
            return;
        }
        String repositoryFullName = review.repositoryFullName();
        int number = review.pullRequest().number();
        switch (refusal.get()) {
            case COMMITS_INCOMPLETE -> {
                loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                        PullRequestApprovalExceptionLogConstant.COMMITS_INCOMPLETE, repositoryFullName, number);
                throw new ValidationException(ExceptionValidationError.VALIDATION,
                        Map.of(PullRequestApprovalConstant.FIELD_COMMIT_LIMIT, GithubConstant.PULL_REQUEST_COMMITS_MAX));
            }
            case COMMIT_WITHOUT_LOGIN -> {
                String commitSha = findCommitWithoutLogin(review.commits()).orElseThrow().sha();
                loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                        PullRequestApprovalExceptionLogConstant.COMMIT_WITHOUT_LOGIN, repositoryFullName, number,
                        commitSha);
                throw new ValidationException(ExceptionValidationError.VALIDATION,
                        Map.of(PullRequestApprovalConstant.FIELD_COMMIT_SHA, commitSha));
            }
            case ALREADY_APPROVED -> {
                loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                        PullRequestApprovalExceptionLogConstant.ALREADY_APPROVED, repositoryFullName, number,
                        review.pullRequest().headSha());
                throw new ConflictException(ExceptionStateError.DUPLICATE_ENTITY,
                        Map.of(PullRequestApprovalConstant.FIELD_HEAD_SHA, review.pullRequest().headSha()));
            }
            default -> {
                loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                        PullRequestApprovalExceptionLogConstant.APPROVER_REFUSED, refusal.get(), repositoryFullName,
                        number, approverUserId);
                throw refused(refusal.get());
            }
        }
    }

    /**
     * Refuses a store that failed on the one-approval-per-head constraint; the
     * caller passes any other integrity failure on. A parallel approval of the
     * same head can be stored after {@link #ensureApprovable} passed, and it
     * is read again, in the request's organization, to choose the answer.
     *
     * Only a parallel approval whose check GitHub holds has approved the head,
     * so only that one gets the same 409 as {@link #ensureApprovable}. One
     * still pending is removed again if GitHub refuses its check, and one
     * removed already approves nothing, so both get a conflict without the
     * current head, which tells the client to try again: the retry completes a
     * pending approval under its first approver, or stores a new one.
     *
     * @param exception          the failure of the store
     * @param organizationId     the organization that owns the GitHub integration
     * @param repositoryFullName the repository as the approval list spells it
     * @param number             the pull request number
     * @param headSha            the head commit
     * @throws ConflictException DUPLICATE_ENTITY naming the head when the parallel approval holds a check;
     *                           CONFLICT naming only the head when it is pending or removed again
     */
    public void ensureNoParallelApproval(DataIntegrityViolationException exception, UUID organizationId,
                                         String repositoryFullName, int number, String headSha) {
        if (!violatesApprovalUniqueConstraint(exception)) {
            return;
        }
        Optional<PullRequestApprovalCheckProjection> parallel = pullRequestApprovalRepository.findCheck(
                organizationId, repositoryFullName, number, headSha);
        if (parallel.isPresent() && parallel.get().getCheckRunId() != null) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    PullRequestApprovalExceptionLogConstant.APPROVED_IN_PARALLEL, repositoryFullName, number, headSha);
            throw new ConflictException(ExceptionStateError.DUPLICATE_ENTITY,
                    Map.of(PullRequestApprovalConstant.FIELD_HEAD_SHA, headSha));
        }
        if (parallel.isPresent()) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    PullRequestApprovalExceptionLogConstant.PARALLEL_APPROVAL_PENDING, repositoryFullName, number,
                    headSha, parallel.get().getId());
        } else {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    PullRequestApprovalExceptionLogConstant.PARALLEL_APPROVAL_REMOVED, repositoryFullName, number,
                    headSha);
        }
        throw new ConflictException(ExceptionStateError.CONFLICT,
                Map.of(PullRequestApprovalConstant.FIELD_HEAD_SHA, headSha));
    }

    /**
     * Whether a store failed on the one-approval-per-head constraint. The
     * first constraint violation among the causes names the constraint.
     */
    private static boolean violatesApprovalUniqueConstraint(DataIntegrityViolationException exception) {
        Throwable cause = exception;
        while (cause != null) {
            if (cause instanceof ConstraintViolationException violation) {
                return PullRequestApprovalConstant.APPROVAL_UNIQUE_CONSTRAINT
                        .equalsIgnoreCase(violation.getConstraintName());
            }
            cause = cause.getCause();
        }
        return false;
    }

    private static Optional<GithubCommitPayload> findCommitWithoutLogin(GithubCommitListPayload commits) {
        for (GithubCommitPayload commit : commits.commits()) {
            if (commit.authorLogin() == null || commit.authorLogin().isBlank()) {
                return Optional.of(commit);
            }
        }
        return Optional.empty();
    }

    private static boolean containsIgnoringCase(List<String> logins, String login) {
        for (String candidate : logins) {
            if (candidate.equalsIgnoreCase(login)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether the person owned the run's agent when the run was created or
     * owns it now. Both count, so giving the agent to another person after
     * its run opened the pull request lets neither of them approve it alone.
     * An agent without a current owner leaves only the owner at the run.
     */
    private static boolean ownsTheAgentOfTheRun(PullRequestRunLink runLink, UUID approverUserId) {
        return approverUserId.equals(runLink.runAgentOwnerUserId())
                || approverUserId.equals(runLink.currentAgentOwnerUserId());
    }

    private static ForbiddenException refused(PullRequestApprovalRefusal reason) {
        return new ForbiddenException(ExceptionDomainKazanError.SEC_PULL_REQUEST_APPROVAL_REFUSED,
                Map.of(PullRequestApprovalConstant.FIELD_REASON, reason.name()));
    }
}
