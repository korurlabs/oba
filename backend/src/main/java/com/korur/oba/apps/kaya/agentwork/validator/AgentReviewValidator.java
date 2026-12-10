package com.korur.oba.apps.kaya.agentwork.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentReviewConstant;
import com.korur.oba.apps.kaya.agentwork.constant.AgentReviewExceptionLogConstant;
import com.korur.oba.apps.kaya.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.client.GithubReviewerClient;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.enums.GithubPullRequestState;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Validator for the reviews the reviewer agent posts through {@link GithubReviewerClient}: the agent, the
 * reviewer account, the review list, the GitHub integration, the pull request, its author and its head.
 *
 * A review of the reviewer account is public text in that account's name, and an approval counts toward the merge
 * rule, so whose pull request may get a review is decided here from GitHub's facts and the organization's members,
 * never by what the agent states. The author is matched on the GitHub login on a membership of the agent's
 * organization, which only an administrator of that organization sets, and on GitHub's author association.
 *
 * Every refusal here answers a request the agent may not make, an expected 4xx and no server fault, so it is
 * logged at warn. A blank token of the reviewer account is a server fault and is logged at error, the same way
 * the pull request approvals log a missing key of their GitHub App.
 */
@Component
@RequiredArgsConstructor
public class AgentReviewValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentReviewValidator.class);

    private final GithubClient githubClient;
    private final GithubReviewerClient githubReviewerClient;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final AgentReviewProperties agentReviewProperties;
    private final LoggingService loggingService;

    /**
     * Ensures the caller is the one agent configured as the reviewer. A person, another agent, or any caller while
     * no reviewer agent is configured is refused, because the review is posted in the reviewer account's name.
     *
     * @param user the caller
     * @throws ForbiddenException {@link ExceptionDomainKayaError#AGW_REVIEW_NOT_REVIEWER_AGENT}
     */
    public void ensureReviewerAgent(User user) {
        if (AgentValidator.isAgent(user) && user.getId().equals(agentReviewProperties.getAgentUserId())) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentReviewExceptionLogConstant.NOT_REVIEWER_AGENT,
                user.getId());
        throw new ForbiddenException(ExceptionDomainKayaError.AGW_REVIEW_NOT_REVIEWER_AGENT);
    }

    /**
     * Ensures the reviewer account's token is set before anything is read from GitHub.
     *
     * @param repository the repository the request names
     * @param number     the pull request number
     * @throws InternalServerErrorException {@link ExceptionDomainGithubError#INT_GITHUB_NOT_CONFIGURED} when the
     *                                      token is blank
     */
    public void ensureReviewerTokenConfigured(String repository, int number) {
        if (!githubReviewerClient.isConfigured()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    AgentReviewExceptionLogConstant.REVIEWER_TOKEN_NOT_CONFIGURED, repository, number);
            throw new InternalServerErrorException(ExceptionDomainGithubError.INT_GITHUB_NOT_CONFIGURED);
        }
    }

    /**
     * Ensures the repository is in the review list and returns it as the list spells it. GitHub names are
     * compared ignoring case, as GitHub does; an empty list refuses every repository.
     *
     * @param repository the repository the request names, as "owner/name"
     * @return the repository as the review list spells it
     * @throws ValidationException {@link ExceptionDomainKayaError#AGW_REVIEW_REPOSITORY_NOT_ALLOWED} naming the
     *                             repository
     */
    public String ensureRepositoryListed(String repository) {
        for (String listed : agentReviewProperties.getRepositories()) {
            if (listed.trim().equalsIgnoreCase(repository.trim())) {
                return listed.trim();
            }
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentReviewExceptionLogConstant.REPOSITORY_NOT_ALLOWED,
                repository);
        throw new ValidationException(ExceptionDomainKayaError.AGW_REVIEW_REPOSITORY_NOT_ALLOWED,
                Map.of(AgentReviewConstant.FIELD_REPOSITORY, repository));
    }

    /**
     * Ensures the agent's organization owns the GitHub integration, so GitHub is read for it only.
     *
     * @param organizationId the agent's organization
     * @throws NotFoundException {@link ExceptionDomainKayaError#AGW_GITHUB_NOT_CONFIGURED}
     */
    public void ensureGithubEnabled(UUID organizationId) {
        if (!githubClient.isEnabledFor(organizationId)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentReviewExceptionLogConstant.GITHUB_NOT_CONFIGURED,
                    organizationId);
            throw new NotFoundException(ExceptionDomainKayaError.AGW_GITHUB_NOT_CONFIGURED);
        }
    }

    /**
     * Ensures GitHub has the pull request in the repository and returns it.
     *
     * @param repository the repository as the review list spells it
     * @param number     the pull request number
     * @return the pull request as GitHub returned it
     * @throws NotFoundException {@link ExceptionDomainKayaError#AGW_GITHUB_PULL_REQUEST_NOT_FOUND} naming the
     *                           repository
     */
    public GithubPullRequestPayload ensurePullRequestExists(String repository, int number) {
        return githubClient.getPullRequest(repository, number)
                .orElseThrow(() -> {
                    loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                            AgentReviewExceptionLogConstant.PULL_REQUEST_NOT_FOUND, repository, number);
                    return new NotFoundException(ExceptionDomainKayaError.AGW_GITHUB_PULL_REQUEST_NOT_FOUND,
                            Map.of(AgentReviewConstant.FIELD_REPOSITORY, repository));
                });
    }

    /**
     * Ensures the pull request is open, a draft included. A closed or merged pull request takes no review that
     * could still change its merge.
     *
     * @param pullRequest the pull request as read now
     * @param repository  the repository as the review list spells it
     * @throws ConflictException {@link ExceptionDomainKayaError#AGW_REVIEW_PULL_REQUEST_NOT_OPEN} naming the state
     */
    public void ensurePullRequestOpen(GithubPullRequestPayload pullRequest, String repository) {
        GithubPullRequestState state = pullRequest.state();
        if (state == GithubPullRequestState.OPEN || state == GithubPullRequestState.DRAFT) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentReviewExceptionLogConstant.PULL_REQUEST_NOT_OPEN,
                repository, pullRequest.number(), state);
        throw new ConflictException(ExceptionDomainKayaError.AGW_REVIEW_PULL_REQUEST_NOT_OPEN,
                Map.of(AgentReviewConstant.FIELD_STATE, state.name()));
    }

    /**
     * Ensures a review of any kind goes only on a pull request opened by an active member of the agent's
     * organization, at least a MEMBER. The review text is public and carries the reviewer account's name, and an
     * approval counts toward the merge rule, so a pull request of an outsider, a guest or an author whose GitHub
     * account is gone must not be able to steer the session into posting on it.
     *
     * @param pullRequest    the pull request as read now, with its author's login and association
     * @param organizationId the agent's organization
     * @param repository     the repository as the review list spells it
     * @throws ForbiddenException {@link ExceptionDomainKayaError#AGW_REVIEW_AUTHOR_NOT_MEMBER} for a pull request
     *                            of any other author
     */
    public void ensureAuthorIsMember(GithubPullRequestPayload pullRequest, UUID organizationId, String repository) {
        // An active member's pull request may be reviewed.
        if (isAuthorAnActiveMember(pullRequest, organizationId)) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentReviewExceptionLogConstant.AUTHOR_NOT_MEMBER,
                repository, pullRequest.number(), pullRequest.authorLogin(), pullRequest.authorAssociation(),
                organizationId);
        throw new ForbiddenException(ExceptionDomainKayaError.AGW_REVIEW_AUTHOR_NOT_MEMBER);
    }

    /**
     * Ensures the commit the review was written on is still the pull request's head. A push after the agent read
     * the pull request makes a head it did not review.
     *
     * @param pullRequest the pull request as read now
     * @param headSha     the head commit the request names
     * @param repository  the repository as the review list spells it
     * @throws ConflictException {@link ExceptionDomainKayaError#AGW_REVIEW_HEAD_MOVED} naming both commits
     */
    public void ensureHeadCurrent(GithubPullRequestPayload pullRequest, String headSha, String repository) {
        String currentHeadSha = pullRequest.headSha();
        if (!headSha.equals(currentHeadSha)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentReviewExceptionLogConstant.HEAD_MOVED,
                    repository, pullRequest.number(), headSha, currentHeadSha);
            throw new ConflictException(ExceptionDomainKayaError.AGW_REVIEW_HEAD_MOVED,
                    Map.of(AgentReviewConstant.FIELD_HEAD_SHA, headSha,
                            AgentReviewConstant.FIELD_CURRENT_HEAD_SHA, currentHeadSha));
        }
    }

    /**
     * Tells whether the pull request's author is an active member of the organization, at least a MEMBER, whom
     * GitHub also knows in the repository.
     *
     * A GitHub login freed by a rename or a deletion can be claimed by a new account, which has no history with
     * the repository, so a matching login alone does not prove the person: GitHub's author association must also
     * be OWNER, MEMBER, COLLABORATOR or CONTRIBUTOR, see {@link AgentReviewConstant#ACCEPTED_AUTHOR_ASSOCIATIONS}.
     * CONTRIBUTOR is accepted because every membership of the organization on GitHub is private, and a GitHub App
     * token may then not see MEMBER.
     */
    private boolean isAuthorAnActiveMember(GithubPullRequestPayload pullRequest, UUID organizationId) {
        // GitHub names no login for an author whose account was deleted, and such an author is no member; an
        // answer without the association shows no history with the repository.
        if (pullRequest.authorLogin() == null || pullRequest.authorAssociation() == null) {
            return false;
        }
        // A new account on a freed login has no history with the repository.
        if (!AgentReviewConstant.ACCEPTED_AUTHOR_ASSOCIATIONS.contains(pullRequest.authorAssociation())) {
            return false;
        }
        Optional<OrganizationMember> author = organizationMemberQueryService.findMemberByGithubLogin(organizationId,
                pullRequest.authorLogin());
        // A login on no membership of the organization is an outsider.
        if (author.isEmpty()) {
            return false;
        }
        OrganizationMember member = author.get();
        return member.getStatus() == OrganizationMemberStatus.ACTIVE
                && member.getRole().isAtLeast(OrganizationMemberRole.MEMBER);
    }
}
