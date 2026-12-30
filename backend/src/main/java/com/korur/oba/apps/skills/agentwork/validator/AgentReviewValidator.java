package com.korur.oba.apps.skills.agentwork.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentReviewConstant;
import com.korur.oba.apps.skills.agentwork.constant.AgentReviewExceptionLogConstant;
import com.korur.oba.apps.skills.agentwork.constant.service.AgentReviewServiceLogConstant;
import com.korur.oba.apps.skills.agentwork.dto.internal.AgentReviewRepositoryInternal;
import com.korur.oba.apps.skills.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.skills.agentwork.enums.AgentMergeRetryStep;
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestSizeCheckState;
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.skills.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.client.GithubReviewerClient;
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.dto.GithubBranchRuleListPayload;
import com.korur.oba.connect.github.dto.GithubBranchRulePayload;
import com.korur.oba.connect.github.dto.GithubCheckRunListPayload;
import com.korur.oba.connect.github.dto.GithubCheckRunPayload;
import com.korur.oba.connect.github.dto.GithubLabelPayload;
import com.korur.oba.connect.github.dto.GithubMergeStatePayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.dto.event.GithubDeliveryContext;
import com.korur.oba.connect.github.dto.event.GithubPullRequestEvent;
import com.korur.oba.connect.github.enums.GithubPullRequestState;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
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
 * logged at warn, except an approval during an open run and a recorded head that moved, which are logged at info.
 * An auto-merge withheld from an approval is no refusal and is logged at info. A webhook
 * delivery or a sweep that asks for no review has nobody to answer, so it is refused nothing, and only a missing
 * reviewer agent is logged, at debug. A blank token of the reviewer account is a server fault and is logged at error, the same way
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
     * @throws ForbiddenException {@link ExceptionDomainSkillsError#AGW_REVIEW_NOT_REVIEWER_AGENT}
     */
    public void ensureReviewerAgent(User user) {
        if (AgentValidator.isAgent(user) && user.getId().equals(agentReviewProperties.getAgentUserId())) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentReviewExceptionLogConstant.NOT_REVIEWER_AGENT,
                user.getId());
        throw new ForbiddenException(ExceptionDomainSkillsError.AGW_REVIEW_NOT_REVIEWER_AGENT);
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
        if (!githubReviewerClient.isTokenSet()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    AgentReviewExceptionLogConstant.REVIEWER_TOKEN_NOT_CONFIGURED, repository, number);
            throw new InternalServerErrorException(ExceptionDomainGithubError.INT_GITHUB_NOT_CONFIGURED);
        }
    }

    /**
     * Ensures the review list names the repository, as a whole or limited to a folder. It serves pull requests and
     * plans. Every caller must also check the folder with {@link AgentReviewFolderValidator}, because this check alone
     * accepts an entry with a folder. GitHub names are compared ignoring case, as GitHub does; an empty list refuses
     * every repository.
     *
     * @param repository the repository the request names, as "owner/name"
     * @return the repository as the review list spells it
     * @throws ValidationException {@link ExceptionDomainSkillsError#AGW_REVIEW_REPOSITORY_NOT_ALLOWED} naming the
     *                             repository
     */
    public String ensureRepositoryOrFolderListed(String repository) {
        AgentReviewRepositoryInternal listed = agentReviewProperties.findListedRepository(repository).orElse(null);
        // A listed repository goes on as the list spells it, without its folder.
        if (listed != null) {
            return listed.fullName();
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentReviewExceptionLogConstant.REPOSITORY_NOT_ALLOWED,
                repository);
        throw new ValidationException(ExceptionDomainSkillsError.AGW_REVIEW_REPOSITORY_NOT_ALLOWED,
                Map.of(AgentReviewConstant.FIELD_REPOSITORY, repository));
    }

    /**
     * Tells whether the whole repository is in the review list, compared ignoring case. The sweep uses it to
     * follow the merge of agent pull requests only in repositories listed as a whole, where a refusal would have nobody
     * to answer.
     *
     * @param repository the repository as "owner/name", or null
     * @return true only for a repository listed without a folder; false for a null repository
     */
    public boolean isRepositoryListed(String repository) {
        // A missing name is on no list.
        if (repository == null) {
            return false;
        }
        return findListedSpelling(repository) != null;
    }

    /**
     * Ensures the agent's organization owns the GitHub integration, so GitHub is read for it only.
     *
     * @param organizationId the agent's organization
     * @throws NotFoundException {@link ExceptionDomainSkillsError#AGW_GITHUB_NOT_CONFIGURED}
     */
    public void ensureGithubEnabled(UUID organizationId) {
        if (!githubClient.isEnabledFor(organizationId)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentReviewExceptionLogConstant.GITHUB_NOT_CONFIGURED,
                    organizationId);
            throw new NotFoundException(ExceptionDomainSkillsError.AGW_GITHUB_NOT_CONFIGURED);
        }
    }

    /**
     * Ensures GitHub has the pull request in the repository and returns it.
     *
     * @param repository the repository as the review list spells it
     * @param number     the pull request number
     * @return the pull request as GitHub returned it
     * @throws NotFoundException {@link ExceptionDomainSkillsError#AGW_GITHUB_PULL_REQUEST_NOT_FOUND} naming the
     *                           repository
     */
    public GithubPullRequestPayload ensurePullRequestExists(String repository, int number) {
        return githubClient.getPullRequest(repository, number)
                .orElseThrow(() -> {
                    loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                            AgentReviewExceptionLogConstant.PULL_REQUEST_NOT_FOUND, repository, number);
                    return new NotFoundException(ExceptionDomainSkillsError.AGW_GITHUB_PULL_REQUEST_NOT_FOUND,
                            Map.of(AgentReviewConstant.FIELD_REPOSITORY, repository));
                });
    }

    /**
     * Ensures the pull request is open, a draft included. A closed or merged pull request takes no review that
     * could still change its merge.
     *
     * @param pullRequest the pull request as read now
     * @param repository  the repository as the review list spells it
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_REVIEW_PULL_REQUEST_NOT_OPEN} naming the state
     */
    public void ensurePullRequestOpen(GithubPullRequestPayload pullRequest, String repository) {
        GithubPullRequestState state = pullRequest.state();
        if (state == GithubPullRequestState.OPEN || state == GithubPullRequestState.DRAFT) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentReviewExceptionLogConstant.PULL_REQUEST_NOT_OPEN,
                repository, pullRequest.number(), state);
        throw new ConflictException(ExceptionDomainSkillsError.AGW_REVIEW_PULL_REQUEST_NOT_OPEN,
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
     * @throws ForbiddenException {@link ExceptionDomainSkillsError#AGW_REVIEW_AUTHOR_NOT_MEMBER} for a pull request
     *                            of any other author
     */
    public void ensureAuthorIsMember(GithubPullRequestPayload pullRequest, UUID organizationId, String repository) {
        // An active member's pull request may be reviewed.
        if (isAuthorAnActiveMember(pullRequest.authorLogin(), pullRequest.authorAssociation(), organizationId)) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentReviewExceptionLogConstant.AUTHOR_NOT_MEMBER,
                repository, pullRequest.number(), pullRequest.authorLogin(), pullRequest.authorAssociation(),
                organizationId);
        throw new ForbiddenException(ExceptionDomainSkillsError.AGW_REVIEW_AUTHOR_NOT_MEMBER);
    }

    /**
     * Ensures the commit the review was written on is still the pull request's head. A push after the agent read
     * the pull request makes a head it did not review.
     *
     * @param pullRequest the pull request as read now
     * @param headSha     the head commit the request names
     * @param repository  the repository as the review list spells it
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_REVIEW_HEAD_MOVED} naming both commits
     */
    public void ensureHeadCurrent(GithubPullRequestPayload pullRequest, String headSha, String repository) {
        String currentHeadSha = pullRequest.headSha();
        if (!headSha.equals(currentHeadSha)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentReviewExceptionLogConstant.HEAD_MOVED,
                    repository, pullRequest.number(), headSha, currentHeadSha);
            throw new ConflictException(ExceptionDomainSkillsError.AGW_REVIEW_HEAD_MOVED,
                    Map.of(AgentReviewConstant.FIELD_HEAD_SHA, headSha,
                            AgentReviewConstant.FIELD_CURRENT_HEAD_SHA, currentHeadSha));
        }
    }

    /**
     * Ensures the ticket of an approved pull request has no open run, whose commits the reviewer agent has not seen.
     *
     * @param openRunExists whether an approval meets an open run
     * @param pullRequest   the agent run's pull request; read only when there is an open run
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_RUN_OPEN} when there is an open run
     */
    public void ensureNoOpenRunForApproval(boolean openRunExists, AgentPullRequest pullRequest) {
        // The reviewer agent approves once the run has ended.
        if (openRunExists) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    AgentReviewExceptionLogConstant.APPROVAL_DURING_OPEN_RUN, pullRequest.getRepositoryFullName(),
                    pullRequest.getNumber(), pullRequest.getTicketId());
            throw new ConflictException(ExceptionDomainSkillsError.AGW_RUN_OPEN);
        }
    }

    /**
     * Ensures the head Skills recorded did not move past the reviewed one while the approval was judged, because the
     * approval would then clear a request for changes on a newer head. A record that catches up with the reviewed
     * head passes.
     *
     * @param firstHeadSha    the recorded head when the post began
     * @param freshHeadSha    the recorded head right before the post
     * @param reviewedHeadSha the head commit the request names
     * @param repository      the repository as the review list spells it
     * @throws ConflictException {@link ExceptionDomainSkillsError#AGW_REVIEW_HEAD_MOVED} when the record moved to
     *                           another commit than the reviewed one
     */
    public void ensureRecordedHeadNotMoved(String firstHeadSha, String freshHeadSha, String reviewedHeadSha,
                                           String repository) {
        // The record moved, and not to the commit the agent read; a row without a known head has none to compare.
        if (freshHeadSha != null && !freshHeadSha.equals(firstHeadSha) && !freshHeadSha.equals(reviewedHeadSha)) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AgentReviewExceptionLogConstant.RECORDED_HEAD_MOVED,
                    repository, reviewedHeadSha, firstHeadSha, freshHeadSha);
            throw new ConflictException(ExceptionDomainSkillsError.AGW_REVIEW_HEAD_MOVED);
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
     *
     * {@link #ensureAuthorIsMember} uses it before a review is posted, and a webhook delivery before the reviewer
     * agent is asked for one, so both apply the same rule.
     *
     * @param authorLogin       the GitHub login of the account that opened the pull request, null when GitHub
     *                          named none
     * @param authorAssociation GitHub's author association of that account, null when GitHub left it out
     * @param organizationId    the organization whose members count
     * @return true when the author is an active member, at least a MEMBER, with a history in the repository
     */
    public boolean isAuthorAnActiveMember(String authorLogin, String authorAssociation, UUID organizationId) {
        // GitHub names no login for an author whose account was deleted, and such an author is no member; an
        // answer without the association shows no history with the repository.
        if (authorLogin == null || authorAssociation == null) {
            return false;
        }
        // A new account on a freed login has no history with the repository.
        if (!AgentReviewConstant.ACCEPTED_AUTHOR_ASSOCIATIONS.contains(authorAssociation)) {
            return false;
        }
        Optional<OrganizationMember> author = organizationMemberQueryService.findMemberByGithubLogin(organizationId,
                authorLogin);
        // A login on no membership of the organization is an outsider.
        if (author.isEmpty()) {
            return false;
        }
        OrganizationMember member = author.get();
        return member.getStatus() == OrganizationMemberStatus.ACTIVE
                && member.getRole().isAtLeast(OrganizationMemberRole.MEMBER);
    }

    /**
     * Tells whether a GitHub pull request delivery brings a head the reviewer agent should review, so the reviewer
     * agent spends its fires only on pull requests its review can count for. The checks that need no lookup run
     * first, so most deliveries never reach the member lookup. A delivery has nobody to answer, so nothing is refused
     * here.
     *
     * @param event               the delivery
     * @param reviewerAgentUserId the reviewer agent configured for this server, null when none is
     * @return true when the action brings a head to review, the pull request is no draft, it merges into the default
     *         branch, its head branch lives in the same repository, a reviewer agent is configured, the repository is
     *         in the review list, and its author is an active member by {@link #isAuthorAnActiveMember}
     */
    public boolean isPullRequestReviewWanted(GithubPullRequestEvent event, UUID reviewerAgentUserId) {
        GithubDeliveryContext context = event.context();
        // Only a new pull request, a push, a reopened one or one that left draft brings a head to review.
        if (!AgentReviewConstant.PULL_REQUEST_REVIEW_ACTIONS.contains(context.action())) {
            return false;
        }
        // A draft is not ready; GitHub sends ready_for_review when it is. A delivery without the flag counts as a
        // draft, because nothing says it is ready.
        if (!Boolean.FALSE.equals(event.draft())) {
            return false;
        }
        // Only a merge into the default branch ships, and that branch's rules are the ones the approval counts for.
        if (!isMergingIntoTheDefaultBranch(event.baseRef(), event.defaultBranch())) {
            return false;
        }
        // The head repository, the reviewer agent, the review list and the author decide the same way for a pull
        // request the sweep reads.
        return isReviewWantedFor(context.organizationId(), context.deliveryId(), context.repositoryFullName(),
                event.number(), event.headRepository(), event.authorLogin(), event.authorAssociation(),
                reviewerAgentUserId);
    }

    /**
     * Tells whether the sweep should ask the reviewer agent to review an agent run's open pull request as GitHub
     * shows it now, by the same rules as {@link #isPullRequestReviewWanted} applies to a delivery, so a lost
     * delivery is made up for exactly as the delivery would have asked. An open pull request that is no draft
     * stands in for an action that brings a head to review. Nothing is refused here.
     *
     * @param agentPullRequest    the row Skills keeps for the pull request, with the head it recorded
     * @param pullRequest         the pull request as read from GitHub now
     * @param reviewerAgentUserId the reviewer agent configured for this server, null when none is
     * @return true when the pull request is open and no draft, GitHub's head is the one Skills recorded, it merges
     *         into the default branch, its head branch lives in the same repository, a reviewer agent is
     *         configured, the repository is in the review list, and its author is an active member by
     *         {@link #isAuthorAnActiveMember}
     */
    public boolean isOpenPullRequestReviewWanted(AgentPullRequest agentPullRequest,
                                                 GithubPullRequestPayload pullRequest, UUID reviewerAgentUserId) {
        // A closed, merged or draft pull request is not ready for a review; GitHub's draft flag shows as DRAFT.
        if (pullRequest.state() != GithubPullRequestState.OPEN) {
            return false;
        }

        // The ask is about the head Skills recorded and checked; a head that moved since is asked for by its
        // own delivery, or by a sweep once Skills has recorded it and the wait has passed.
        if (!pullRequest.headSha().equalsIgnoreCase(agentPullRequest.getHeadSha())) {
            return false;
        }
        // Only a merge into the default branch ships, and that branch's rules are the ones the approval counts for.
        if (!isMergingIntoTheDefaultBranch(pullRequest.baseRef(), pullRequest.defaultBranch())) {
            return false;
        }
        // The head repository, the reviewer agent, the review list and the author decide as for a delivery; the
        // sweep has no delivery to name.
        return isReviewWantedFor(agentPullRequest.getOrganizationId(), null,
                agentPullRequest.getRepositoryFullName(), pullRequest.number(), pullRequest.headRepository(),
                pullRequest.authorLogin(), pullRequest.authorAssociation(), reviewerAgentUserId);
    }

    /**
     * Tells whether the sweep is due to ask the reviewer agent for a review of an agent run's pull request,
     * so a GitHub delivery that was lost or blocked, or a reviewer session that failed, never leaves it waiting
     * for good. Only facts Skills holds are read here, so in a repository listed as a whole GitHub is read only for a
     * pull request that is due; one limited to a folder is read before, to apply that limit. The reviewer agent and
     * the review list are checked here first, and {@link #isOpenPullRequestReviewWanted} checks them again with the
     * rest of the rules.
     *
     * A head without a recorded ask gets the same wait, {@link AgentReviewProperties#getRefireWait}, from the moment
     * Skills recorded it. The GitHub delivery asks for a review by itself, and its ask is not recorded when it comes
     * before Skills has the row, so an ask at once could start a second review of the same head. The wait lets the
     * delivery's ask bring its verdict, and a lost delivery is made up for by the first sweep after it.
     *
     * A head that was asked for gets time to be reviewed, {@link AgentReviewProperties#getRefireWait}, before it
     * is asked for again, and after {@link AgentReviewProperties#getMaxFiresPerHead} asks it is left to a person,
     * so a reviewer that keeps failing does not use up the routine's fires.
     *
     * @param agentPullRequest    the row Skills keeps for the pull request, with its head, its last ask and the head
     *                            of the reviewer agent's last verdict
     * @param reviewerAgentUserId the reviewer agent configured for this server, null when none is
     * @param now                 the moment the ask would be made
     * @return true when a reviewer agent is configured, the repository is in the review list, Skills recorded a head
     *         that has no verdict yet, and that head was either never asked for and recorded at least the wait ago, or
     *         asked for fewer times than allowed and the last time at least the wait ago
     */
    public boolean isReviewAskDue(AgentPullRequest agentPullRequest, UUID reviewerAgentUserId, Instant now) {
        // Without a configured reviewer agent there is nobody to ask, and an unlisted repository is not reviewed.
        if (reviewerAgentUserId == null || !isRepositoryOrFolderListed(agentPullRequest.getRepositoryFullName())) {
            return false;
        }
        String headSha = agentPullRequest.getHeadSha();
        // A head the reviewer agent gave its verdict on needs no other ask; a pull request without a recorded head
        // names nothing to review.
        if (headSha == null || headSha.equalsIgnoreCase(agentPullRequest.getReviewedHeadSha())) {
            return false;
        }
        Instant latestMomentPastTheWait = now.minus(agentReviewProperties.getRefireWait());

        // A head without a recorded ask may still get its verdict from the ask of its GitHub delivery, which is not
        // recorded when it comes before Skills has the row.
        if (!headSha.equalsIgnoreCase(agentPullRequest.getReviewFiredHeadSha())) {
            return !selectHeadRecordedAt(agentPullRequest).isAfter(latestMomentPastTheWait);
        }
        // A head asked for as often as allowed is left to a person.
        if (agentPullRequest.getReviewFireCount() >= agentReviewProperties.getMaxFiresPerHead()) {
            return false;
        }
        // A head asked for less than the wait ago may still get its verdict from that ask.
        return !agentPullRequest.getReviewFiredAt().isAfter(latestMomentPastTheWait);
    }

    /**
     * Purpose:
     * Tells whether the sweep follows an agent run's pull request until its merge, as GitHub shows it now.
     *
     * Bigger picture:
     * The review threads are read only when this holds, so a pull request that is not followed costs no such read.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param agentPullRequest the row Skills keeps for the pull request, with the head it recorded
     * @param pullRequest      the pull request as read from GitHub now
     * @return true when it is open and no draft, at the recorded head, and its author is an active member
     */
    public boolean isMergeFollowed(AgentPullRequest agentPullRequest, GithubPullRequestPayload pullRequest) {
        return pullRequest.state() == GithubPullRequestState.OPEN && agentPullRequest.getHeadSha() != null
                && agentPullRequest.getHeadSha().equalsIgnoreCase(pullRequest.headSha())
                && isAuthorAnActiveMember(pullRequest.authorLogin(), pullRequest.authorAssociation(),
                        agentPullRequest.getOrganizationId());
    }

    /**
     * Purpose:
     * Chooses what the sweep does next about a followed pull request that may be stuck outside the merge queue.
     *
     * Bigger picture:
     * Changes nothing, so it can be asked about a locked row. The order of the checks matters: an attempt without a
     * stored end is settled before the head is looked at again.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param agentPullRequest the row Skills keeps for the pull request
     * @param mergeState       what GitHub shows on the pull request now
     * @param now              the moment the step would be taken
     * @return the step to take
     */
    public AgentMergeRetryStep selectMergeRetryStep(AgentPullRequest agentPullRequest,
                                                    GithubMergeStatePayload mergeState, Instant now) {
        String headSha = agentPullRequest.getHeadSha();
        // A head Skills has not recorded is not judged yet.
        if (headSha == null || !headSha.equalsIgnoreCase(mergeState.headSha())) {
            return AgentMergeRetryStep.NONE;
        }
        boolean sameHead = headSha.equalsIgnoreCase(agentPullRequest.getMergeStuckHeadSha());
        // A person was already asked to take over this head.
        if (sameHead && agentPullRequest.isMergeLeftToPerson()) {
            return AgentMergeRetryStep.NONE;
        }
        Instant latestMomentPastTheWait = now.minus(AgentReviewConstant.MERGE_RETRY_WAIT);
        if (sameHead && agentPullRequest.isMergeRetryOpen()) {
            // Another instance may be between turning auto-merge off and on.
            if (agentPullRequest.getMergeStuckSince().isAfter(latestMomentPastTheWait)) {
                return AgentMergeRetryStep.NONE;
            }
            if (mergeState.autoMergeOn() || mergeState.inMergeQueue()) {
                return AgentMergeRetryStep.CLOSE_ATTEMPT;
            }
            return AgentMergeRetryStep.REPORT_LOST_ATTEMPT;
        }
        // GitHub is still computing, so the head is neither seen stuck nor seen free.
        if (GithubConstant.MERGE_STATE_UNKNOWN.equals(mergeState.mergeStateStatus())) {
            return AgentMergeRetryStep.NONE;
        }
        // An earlier sighting no longer holds, so a later one must wait its full time again.
        if (!isStuckOutsideTheMergeQueue(agentPullRequest, mergeState)) {
            if (sameHead && agentPullRequest.getMergeStuckSince() != null) {
                return AgentMergeRetryStep.FORGET_SIGHTING;
            }
            return AgentMergeRetryStep.NONE;
        }
        // The wait counts from the first time this head is seen stuck.
        if (!sameHead || agentPullRequest.getMergeStuckSince() == null) {
            return AgentMergeRetryStep.RECORD_SIGHTING;
        }
        // GitHub may still queue the pull request by itself.
        if (agentPullRequest.getMergeStuckSince().isAfter(latestMomentPastTheWait)) {
            return AgentMergeRetryStep.NONE;
        }
        // More attempts would not help, so a person has to look.
        if (agentPullRequest.getMergeRetryCount() >= AgentReviewConstant.MERGE_RETRY_LIMIT) {
            return AgentMergeRetryStep.REPORT_LIMIT;
        }
        return AgentMergeRetryStep.ATTEMPT;
    }

    // Whether nothing since the snapshot keeps a cleared head from merging by itself; the row is null when it is gone.
    public boolean isMergeStillAllowed(AgentPullRequest row, AgentPullRequest snapshot, String head, boolean openRun) {
        boolean openAtThisHead = row != null && row.getState() == AgentPullRequestState.OPEN
                && head.equalsIgnoreCase(row.getHeadSha());
        boolean leftToPerson = row != null && row.isMergeLeftToPerson();
        // A dismissed request for changes stays on the row and an approval clears it, so only a new one counts.
        boolean changesRequested = row != null && row.getChangesRequestedUrl() != null
                && !row.getChangesRequestedUrl().equals(snapshot.getChangesRequestedUrl());
        boolean flagged = row != null && isFlaggedByAGuard(row);
        if (openAtThisHead && !leftToPerson && !changesRequested && !flagged && !openRun) {
            return true;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AgentReviewServiceLogConstant.MERGE_NO_LONGER_ALLOWED,
                snapshot.getId(), head, openAtThisHead, leftToPerson, changesRequested, flagged, openRun);
        return false;
    }

    /**
     * Purpose:
     * Tells whether an open code quality warning on the row's head is due to be reported, which is once per head.
     *
     * Bigger picture:
     * The sweep reports only {@link AgentReviewConstant#CODE_QUALITY_WARNING_WAIT} after the head's push, or else after
     * Skills recorded the row, because the open thread may still belong to the previous commit.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param agentPullRequest the row Skills keeps for the pull request, with its head and the head last reported
     * @param mergeState       what GitHub shows on the pull request, with the head it was read on
     * @param now              the moment the report would be made
     * @return true when a warning is open on the row's head, which was not reported yet and has had its wait
     */
    public boolean isCodeQualityWarningDue(AgentPullRequest agentPullRequest, GithubMergeStatePayload mergeState,
                                           Instant now) {
        String headSha = agentPullRequest.getHeadSha();
        // A warning seen on another head says nothing about this one, and a head is reported only once.
        if (!mergeState.codeQualityWarningOpen() || !headSha.equalsIgnoreCase(mergeState.headSha())
                || headSha.equalsIgnoreCase(agentPullRequest.getCodeQualityHeadSha())) {
            return false;
        }
        return !selectHeadRecordedAt(agentPullRequest)
                .isAfter(now.minus(AgentReviewConstant.CODE_QUALITY_WARNING_WAIT));
    }

    /**
     * Tells whether the ask about to be made for the row's head is the last one
     * {@link AgentReviewProperties#getMaxFiresPerHead} allows, after which a head without a verdict is left to a
     * person.
     *
     * @param agentPullRequest the row Skills keeps for the pull request, with its head and its last ask
     * @return true when no ask for that head may follow this one
     */
    public boolean isLastReviewAsk(AgentPullRequest agentPullRequest) {
        // An ask for a head not asked for before is its first.
        if (!agentPullRequest.getHeadSha().equalsIgnoreCase(agentPullRequest.getReviewFiredHeadSha())) {
            return agentReviewProperties.getMaxFiresPerHead() <= 1;
        }
        // Any other ask follows the asks already made for that head.
        return agentPullRequest.getReviewFireCount() + 1 >= agentReviewProperties.getMaxFiresPerHead();
    }

    /**
     * Reads the runs of the repository's own size check, {@link AgentReviewConstant#AUTO_MERGE_SIZE_CHECK_NAME}, that
     * GitHub Actions posted on the approved head, and tells what they say about the pull request's size.
     *
     * Only a run of GitHub Actions comes from the repository's own workflow; any other app with checks access could
     * post a run of the same name. A failed read cannot show that the check passed, so it counts as not passed: an
     * outage never clears a larger pull request to merge without a person. The failed read is logged at error.
     *
     * @param repository      the repository as the review list spells it
     * @param number          the pull request number
     * @param approvedHeadSha the head commit the approval is for
     * @return {@link AgentPullRequestSizeCheckState#PASSED}, {@link AgentPullRequestSizeCheckState#NOT_PASSED} or
     *         {@link AgentPullRequestSizeCheckState#ABSENT}, see {@link #selectSizeCheckState}
     */
    public AgentPullRequestSizeCheckState findSizeCheckState(String repository, int number, String approvedHeadSha) {
        GithubCheckRunListPayload sizeCheckRuns;
        try {
            // Read the size check's runs on the approved head that GitHub Actions posted.
            sizeCheckRuns = githubReviewerClient.listCheckRuns(repository, number, approvedHeadSha,
                    AgentReviewConstant.AUTO_MERGE_SIZE_CHECK_NAME, GithubConstant.GITHUB_ACTIONS_APP_ID);
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a size check that
            // could not be read counts as not passed, so the head is not cleared to merge without a person.
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, AgentReviewExceptionLogConstant.SIZE_CHECK_READ_FAILED,
                    failure, repository, number, approvedHeadSha, AgentReviewConstant.AUTO_MERGE_SIZE_CHECK_NAME);
            return AgentPullRequestSizeCheckState.NOT_PASSED;
        }
        // Tell what the runs say about the pull request's size.
        return selectSizeCheckState(sizeCheckRuns);
    }

    /**
     * Tells whether an approved pull request an agent run opened may be handed to GitHub's auto-merge, so the merge
     * queue merges it without a person.
     *
     * Skills' agent configuration and push guards only post check runs that the branch rules do not require, so the
     * merge queue would merge past them. An approval must therefore never hand the merge queue a head that Skills
     * flagged, or a head Skills has not read yet: such a pull request waits for a person. Only a merge into the
     * default branch ships, so a pull request into any other branch waits for a person too. An agent's pull request
     * also merges without a person only while it is as small as the team keeps a pull request reviewable. The
     * repository's own size check, {@link AgentReviewConstant#AUTO_MERGE_SIZE_CHECK_NAME}, decides that when it ran on
     * the approved head, because it counts what the team counts: tests and generated files do not make a change
     * harder to review the way the code it ships does. A size check that passed there clears the size up to
     * {@link AgentReviewConstant#AUTO_MERGE_MAX_CHANGED_LINES_WITH_SIZE_CHECK} of GitHub's total, because its excluded
     * paths match by folder name; one still queued or running, one that did not pass, or one Skills could not read
     * leaves the pull request to a person. The check also passes a larger pull request that carries
     * {@link AgentReviewConstant#AUTO_MERGE_SIZE_OVERRIDE_LABEL}, which is a person's call, so such a pass, like a head
     * without any run of that check, as in a repository without it, is held to GitHub's count of added plus deleted
     * lines, see {@link AgentReviewConstant#AUTO_MERGE_MAX_CHANGED_LINES}; a larger one, or one whose size GitHub did
     * not give, waits for a person.
     *
     * The reviewer agent's approval stands in for a second person, so it never clears the work of the reviewer
     * agent's own run, the same way a plan an agent wrote is never that agent's to decide, see
     * {@link com.korur.oba.apps.skills.plan.validator.PlanValidator#ensureNotOwnAgentDecision}. A pull request whose
     * run Skills cannot find names no agent, so it is not cleared either.
     *
     * This is asked before the approval is posted and never stops it, so a withheld auto-merge is no refusal and is
     * logged at info with its reason. In a repository listed with a folder,
     * {@link #areBranchRulesSufficientForAutoMerge} must agree as well.
     *
     * @param agentPullRequest      the row Skills keeps for the pull request, with the head it last read and its guard
     *                              findings
     * @param pullRequest           the pull request as read from GitHub before the review was posted
     * @param approvedHeadSha       the head commit the approval is for
     * @param repository            the repository as the review list spells it
     * @param openingRunAgentUserId the agent whose run opened the pull request, null when that run is not found
     * @param sizeCheck             what the repository's own size check says about the approved head, as read from
     *                              GitHub before this is asked
     * @return true when Skills knows the run that opened the pull request and it is not the reviewer agent's, Skills read
     *         the approved head, none of its guards flagged the pull request, it merges into the default branch, the
     *         repository's size check has not failed or stayed unread on the approved head, and GitHub counted at
     *         most {@link AgentReviewConstant#AUTO_MERGE_MAX_CHANGED_LINES_WITH_SIZE_CHECK} added plus deleted lines
     *         when that check passed without the override label, or at most
     *         {@link AgentReviewConstant#AUTO_MERGE_MAX_CHANGED_LINES} otherwise
     */
    public boolean isClearedForAutoMerge(AgentPullRequest agentPullRequest, GithubPullRequestPayload pullRequest,
                                         String approvedHeadSha, String repository, UUID openingRunAgentUserId,
                                         AgentPullRequestSizeCheckState sizeCheck) {
        // A pull request whose run Skills cannot find names no agent, and work of an unknown agent is not cleared.
        if (openingRunAgentUserId == null) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    AgentReviewExceptionLogConstant.AUTO_MERGE_RUN_NOT_FOUND, repository, pullRequest.number(),
                    agentPullRequest.getAgentRunId());
            return false;
        }
        // The reviewer agent's approval of its own run's work would merge it with no second reviewer.
        if (openingRunAgentUserId.equals(agentReviewProperties.getAgentUserId())) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    AgentReviewExceptionLogConstant.AUTO_MERGE_REVIEWER_AGENT_RUN, repository, pullRequest.number(),
                    openingRunAgentUserId);
            return false;
        }
        // Skills checks each head it reads from GitHub's deliveries; a head it has not recorded yet is one its guards
        // have not checked.
        if (!approvedHeadSha.equalsIgnoreCase(agentPullRequest.getHeadSha())) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    AgentReviewExceptionLogConstant.AUTO_MERGE_HEAD_NOT_READ, repository, pullRequest.number(),
                    approvedHeadSha, agentPullRequest.getHeadSha());
            return false;
        }
        // A pull request that changed agent configuration, got a push Skills did not allow, or has a head Skills could
        // not check fails a check run the branch rules do not require, so only a person may merge it.
        if (isFlaggedByAGuard(agentPullRequest)) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AgentReviewExceptionLogConstant.AUTO_MERGE_HEAD_FLAGGED,
                    repository, pullRequest.number(), agentPullRequest.getAgentConfigHeadSha(),
                    agentPullRequest.getUncheckedPushHeadSha(), agentPullRequest.getNotCheckedHeadSha());
            return false;
        }
        // Only a merge into the default branch ships; a branch GitHub did not name counts as another branch.
        if (!isMergingIntoTheDefaultBranch(pullRequest.baseRef(), pullRequest.defaultBranch())) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    AgentReviewExceptionLogConstant.AUTO_MERGE_BASE_NOT_DEFAULT_BRANCH, repository,
                    pullRequest.number(), pullRequest.baseRef(), pullRequest.defaultBranch());
            return false;
        }
        // The repository's own size check judged the approved head and has not passed, or it could not be read, so
        // nothing shows the pull request is small enough to review.
        if (sizeCheck == AgentPullRequestSizeCheckState.NOT_PASSED) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    AgentReviewExceptionLogConstant.AUTO_MERGE_SIZE_CHECK_NOT_PASSED, repository, pullRequest.number(),
                    approvedHeadSha, AgentReviewConstant.AUTO_MERGE_SIZE_CHECK_NAME);
            return false;
        }
        // A passed size check counts what the team counts and decides, unless the override label let it pass a
        // larger pull request: then the pass says nothing about the size. Its excluded paths match by folder name, so
        // GitHub's count still holds a higher ceiling. Without a size check that decides, only a pull request GitHub
        // counted as small enough to review merges without a person. A size GitHub did not give is unknown and
        // counts as too large.
        int lineLimit = selectLineLimit(sizeCheck, pullRequest);
        Integer additions = pullRequest.additions();
        Integer deletions = pullRequest.deletions();
        if (additions == null || deletions == null || additions + deletions > lineLimit) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, AgentReviewExceptionLogConstant.AUTO_MERGE_TOO_LARGE,
                    repository, pullRequest.number(), additions, deletions, lineLimit);
            return false;
        }
        return true;
    }

    /**
     * Purpose:
     * Tells whether the active rules of a branch keep a head that is behind it, or that nobody reviewed, from merging
     * by auto-merge.
     *
     * Bigger picture:
     * Auto-merge stays on when the branch moves on or a new commit is pushed, so only the branch rules can stop such
     * a merge. A merge queue is refused, because turning auto-merge off does not take a pull request out of it.
     * GitHub adds up all active rules, so the approval settings may come from several rules.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param repository the repository as the review list spells it
     * @param number     the pull request number, for the log
     * @param branch     the branch the pull request merges into
     * @return true when all rules were read, each has a known type and none is a merge queue, one requires an
     *         up-to-date branch and a check, and together they require an approval of the latest push
     * @throws ApplicationException the error of {@link GithubReviewerClient#listBranchRules} when the rules cannot be
     *                              read
     */
    public boolean areBranchRulesSufficientForAutoMerge(String repository, int number, String branch) {
        // Record which branch is judged.
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, AgentReviewExceptionLogConstant.BRANCH_RULES_JUDGING,
                repository, number, branch);
        // Read the rules GitHub applies to the branch.
        GithubBranchRuleListPayload branchRules = githubReviewerClient.listBranchRules(repository, number, branch);
        // A rule nobody can name, or a merge queue, may merge a head in a way Skills cannot stop.
        boolean everyTypeKnownAndNoMergeQueue = isEveryTypeKnownAndNoMergeQueue(branchRules.rules());
        // A head that is behind the branch must not merge.
        boolean upToDateBranchRequired = isUpToDateBranchRequired(branchRules.rules());
        // A head pushed after the approval must not merge.
        boolean latestPushApprovalRequired = isApprovalOfLatestPushRequired(branchRules.rules());
        // One missing condition is enough to leave the merge to a person.
        boolean sufficient = isEveryConditionMet(repository, number, branch, branchRules.complete(),
                everyTypeKnownAndNoMergeQueue, upToDateBranchRequired, latestPushApprovalRequired);
        // Record the answer, to explain why auto-merge was or was not turned on.
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, AgentReviewExceptionLogConstant.BRANCH_RULES_JUDGED,
                repository, number, branch, sufficient);
        return sufficient;
    }

    private static boolean isFlaggedByAGuard(AgentPullRequest agentPullRequest) {
        return agentPullRequest.getAgentConfigHeadSha() != null || agentPullRequest.getUncheckedPushHeadSha() != null
                || agentPullRequest.getNotCheckedHeadSha() != null;
    }

    // Whether the row's head, which GitHub shows too, is approved and mergeable with auto-merge on, and yet not in
    // the merge queue. An open code quality warning can block the merge and has its own report.
    private static boolean isStuckOutsideTheMergeQueue(AgentPullRequest agentPullRequest,
                                                       GithubMergeStatePayload mergeState) {
        return agentPullRequest.getHeadSha().equalsIgnoreCase(agentPullRequest.getReviewedHeadSha())
                && mergeState.approved() && GithubConstant.MERGEABLE_STATES.contains(mergeState.mergeStateStatus())
                && mergeState.autoMergeOn() && !mergeState.inMergeQueue() && !mergeState.codeQualityWarningOpen();
    }

    /**
     * Tells what the size check's runs on the approved head say about the pull request's size.
     *
     * Every pull request event starts a run of the size check, and a newer run cancels one still running, so a head
     * can carry several runs. The check passed only when every run that judged the head concluded success and none
     * is still queued or running; a cancelled run judged nothing and is left out. A head without any run of the
     * check belongs to a repository without it. A list longer than one read, or a head whose runs were all cancelled,
     * cannot show that the check passed, so each counts as not passed.
     *
     * @return {@link AgentPullRequestSizeCheckState#PASSED}, {@link AgentPullRequestSizeCheckState#NOT_PASSED} or
     *         {@link AgentPullRequestSizeCheckState#ABSENT} by the rules above
     */
    private static AgentPullRequestSizeCheckState selectSizeCheckState(GithubCheckRunListPayload sizeCheckRuns) {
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

    /**
     * Selects the most added plus deleted lines, as GitHub counts them, the pull request may have to merge without a
     * person.
     *
     * A passed size check decides the size, bounded by
     * {@link AgentReviewConstant#AUTO_MERGE_MAX_CHANGED_LINES_WITH_SIZE_CHECK}. The check also passes a larger pull
     * request when someone other than its author applied {@link AgentReviewConstant#AUTO_MERGE_SIZE_OVERRIDE_LABEL},
     * and the reviewer agent's account is such someone, so a label would otherwise let an agent's large change merge
     * without a person: such a pass, and one whose labels GitHub did not give, is held to
     * {@link AgentReviewConstant#AUTO_MERGE_MAX_CHANGED_LINES} like a pull request without a passed size check.
     *
     * @return the line limit by the rules above
     */
    private static int selectLineLimit(AgentPullRequestSizeCheckState sizeCheck,
                                       GithubPullRequestPayload pullRequest) {
        // Without a passed size check, GitHub's count holds the team's limit.
        if (sizeCheck != AgentPullRequestSizeCheckState.PASSED) {
            return AgentReviewConstant.AUTO_MERGE_MAX_CHANGED_LINES;
        }
        // Labels GitHub did not give may hold the override.
        if (pullRequest.labels() == null) {
            return AgentReviewConstant.AUTO_MERGE_MAX_CHANGED_LINES;
        }
        // A pass the override label gave says nothing about the size.
        for (GithubLabelPayload label : pullRequest.labels()) {
            if (label != null && AgentReviewConstant.AUTO_MERGE_SIZE_OVERRIDE_LABEL.equals(label.name())) {
                return AgentReviewConstant.AUTO_MERGE_MAX_CHANGED_LINES;
            }
        }
        // The size check decides, under the higher ceiling on GitHub's count.
        return AgentReviewConstant.AUTO_MERGE_MAX_CHANGED_LINES_WITH_SIZE_CHECK;
    }

    private static boolean isEveryTypeKnownAndNoMergeQueue(List<GithubBranchRulePayload> rules) {
        // Look at every rule until one is unknown or a merge queue.
        for (GithubBranchRulePayload rule : rules) {
            // A rule without a type could be a merge queue as well.
            if (rule.type() == null || rule.type().isBlank()
                    || GithubConstant.BRANCH_RULE_TYPE_MERGE_QUEUE.equals(rule.type())) {
                return false;
            }
        }
        return true;
    }

    private static boolean isUpToDateBranchRequired(List<GithubBranchRulePayload> rules) {
        // Look for one rule that is enough by itself.
        for (GithubBranchRulePayload rule : rules) {
            // GitHub applies the strict policy only when the same rule requires a check.
            if (GithubConstant.BRANCH_RULE_TYPE_REQUIRED_STATUS_CHECKS.equals(rule.type())
                    && rule.strictRequiredStatusChecks() && rule.requiredStatusCheckCount() > 0) {
                return true;
            }
        }
        return false;
    }

    private static boolean isApprovalOfLatestPushRequired(List<GithubBranchRulePayload> rules) {
        boolean approvalRequired = false;
        boolean staleApprovalsDismissed = false;
        boolean lastPushApprovalRequired = false;
        // Add up what the pull request rules require, because GitHub applies them together.
        for (GithubBranchRulePayload rule : rules) {
            // Only a pull request rule says anything about approvals.
            if (GithubConstant.BRANCH_RULE_TYPE_PULL_REQUEST.equals(rule.type())) {
                approvalRequired = approvalRequired || rule.requiredApprovingReviewCount() > 0;
                staleApprovalsDismissed = staleApprovalsDismissed || rule.dismissStaleReviewsOnPush();
                lastPushApprovalRequired = lastPushApprovalRequired || rule.requireLastPushApproval();
            }
        }
        return approvalRequired && staleApprovalsDismissed && lastPushApprovalRequired;
    }

    private boolean isEveryConditionMet(String repository, int number, String branch, boolean allRulesRead,
                                        boolean everyTypeKnownAndNoMergeQueue, boolean upToDateBranchRequired,
                                        boolean latestPushApprovalRequired) {
        // Rules that meet every condition leave nothing to explain.
        if (allRulesRead && everyTypeKnownAndNoMergeQueue && upToDateBranchRequired && latestPushApprovalRequired) {
            return true;
        }
        // The outcome of each condition shows an operator which one the rules lack.
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                AgentReviewExceptionLogConstant.AUTO_MERGE_BRANCH_RULES_NOT_SUFFICIENT, repository, number, branch,
                allRulesRead, everyTypeKnownAndNoMergeQueue, upToDateBranchRequired, latestPushApprovalRequired);
        return false;
    }

    /**
     * Tells whether the head repository, the reviewer agent, the review list and the author allow a review, the
     * rules a delivery and the sweep share. The member lookup runs last, so most pull requests never reach it.
     *
     * @param deliveryId the GitHub delivery that asks, null when the sweep asks
     * @return true when the head branch lives in the same repository, a reviewer agent is configured, the
     *         repository is in the review list, and the author is an active member by {@link #isAuthorAnActiveMember}
     */
    private boolean isReviewWantedFor(UUID organizationId, String deliveryId, String repository, int number,
                                      String headRepository, String authorLogin, String authorAssociation,
                                      UUID reviewerAgentUserId) {
        // A fork owner's pushes would otherwise fire the reviewer and use up its hourly fires, so only a head in the
        // base repository is reviewed. A deleted fork names no head repository and counts as another one.
        if (headRepository == null || !headRepository.equalsIgnoreCase(repository)) {
            return false;
        }
        // Without a configured reviewer agent there is nobody to ask.
        if (reviewerAgentUserId == null) {
            loggingService.debug(LOG_PREFIX, LogLayer.VALIDATOR,
                    AgentReviewExceptionLogConstant.REVIEW_SKIPPED_NO_REVIEWER, deliveryId, repository, number);
            return false;
        }
        // The reviewer agent reviews only the repositories on the review list.
        if (!isRepositoryOrFolderListed(repository)) {
            return false;
        }
        // A review is public text in the reviewer account's name, so only an active member's pull request gets one.
        return isAuthorAnActiveMember(authorLogin, authorAssociation, organizationId);
    }

    /**
     * Tells whether a pull request merges into its repository's default branch, the only merge that ships. A default
     * branch GitHub did not name counts as another branch.
     */
    private static boolean isMergingIntoTheDefaultBranch(String baseRef, String defaultBranch) {
        return defaultBranch != null && defaultBranch.equals(baseRef);
    }

    /**
     * Purpose:
     * Selects the moment Skills recorded the pull request's current head, which is not the time of the push on GitHub.
     *
     * Bigger picture:
     * {@link #isReviewAskDue} counts the wait for a head without a recorded ask from this moment.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @return the moment the head last moved, or the moment the row was created while the head never moved
     */
    private Instant selectHeadRecordedAt(AgentPullRequest agentPullRequest) {
        // A new commit on an older pull request counts from its own moment, not from that of the pull request.
        if (agentPullRequest.getHeadPushedAt() != null) {
            return agentPullRequest.getHeadPushedAt();
        }
        return agentPullRequest.getCreatedAt();
    }

    /**
     * Tells whether the review list names the repository, as a whole or limited to a folder. Only for a pull request
     * whose files the caller checks against the folder.
     */
    private boolean isRepositoryOrFolderListed(String repository) {
        return agentReviewProperties.findListedRepository(repository).isPresent();
    }

    /**
     * Finds the review list's spelling of the repository, compared as
     * {@link AgentReviewProperties#findListedRepository} compares it.
     *
     * @return the repository as the list spells it, or null when it is not listed as a whole
     */
    private String findListedSpelling(String repository) {
        Optional<AgentReviewRepositoryInternal> listed = agentReviewProperties.findListedRepository(repository);
        // The caller does not check the folder, so an entry with one must not stand for the whole repository.
        if (listed.isEmpty() || listed.get().folder() != null) {
            return null;
        }
        return listed.get().fullName();
    }
}
