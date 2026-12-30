package com.korur.oba.apps.skills.agentwork.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.dto.request.AgentReviewPostRequest;
import com.korur.oba.apps.skills.agentwork.dto.response.AgentReviewResponse;
import com.korur.oba.apps.skills.agentwork.entity.AgentPullRequest;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Command service for the reviews the reviewer agent posts on pull requests. GitHub holds the review; after an
 * approval of an agent's pull request that Skills has cleared, GitHub's auto-merge is turned on as well. For an agent
 * run's pull request Skills also keeps which head the reviewer agent was last asked to review and which head got its
 * verdict, so the sweep asks again for a head that still waits for one. Before each ask it removes the credit line
 * the agents' hosted environment appends to an agent pull request's description.
 */
public interface AgentReviewService {

    /**
     * Posts the reviewer agent's review of a pull request through
     * {@link com.korur.oba.connect.github.client.GithubReviewerClient}, in the name of the reviewer account. The
     * checks of {@link com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidator} run in this order: the
     * reviewer agent, the reviewer account's token, the review list, the GitHub integration of the agent's
     * organization, the pull request and that it is open, the author's membership, the head. Last, the folder the
     * review list may limit the reviewer agent to is applied through {@link AgentPullRequestService#applyFolderLimit}.
     * Nothing is posted unless every check passes.
     *
     * An approval of an agent's pull request waits for the end of the ticket's open run, whose commits nobody has
     * reviewed yet: Skills turns off an older auto-merge, refuses the approval and posts nothing. A request for changes
     * is posted during a run too. It is kept with its link, and an older auto-merge is then turned off.
     *
     * Before an approval of an agent's pull request is posted, Skills judges whether the head may merge without a
     * person. When it may not, or could not be judged, Skills first tries to turn off an auto-merge left on by an
     * earlier approval, because the new approval could merge the head at once. That does not take a pull request out
     * of the merge queue. A pull request no agent run opened is left alone.
     *
     * After GitHub accepted an approval, GitHub's auto-merge is turned on for the approved head when the pull
     * request is an agent's pull request that Skills has cleared, as
     * {@link com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidator#isClearedForAutoMerge} decides: Skills
     * knows the run that opened it and that run is not the reviewer agent's own, Skills read the approved head, none of
     * its guards flagged the pull request, it merges into the default branch, and it is small enough to merge without
     * a person, as the repository's own size check on the approved head judges it where the repository has one. In a
     * repository listed with a folder, the rules of the default branch must also be sufficient, as
     * {@link com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidator#areBranchRulesSufficientForAutoMerge}
     * decides. The approval clears only a request for changes that was on record before it was posted. When another
     * one or a run crossed it, or Skills cannot tell, auto-merge is not turned on, or is turned off again.
     * What became of auto-merge is part of the answer and never fails the post; only a failed read of the agent's
     * pull request or its open run before the post does, and then nothing is posted.
     *
     * @param user    the caller, the reviewer agent through its machine token
     * @param request the repository, the pull request number, the head the review was written on, the event and
     *                the text
     * @return the review GitHub stored, with what became of auto-merge
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException
     *         AGW_REVIEW_NOT_REVIEWER_AGENT for any caller but the reviewer agent; AGW_REVIEW_AUTHOR_NOT_MEMBER for
     *         a pull request whose author is no active member of the agent's organization
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException
     *         AGW_REVIEW_REPOSITORY_NOT_ALLOWED naming the repository when it is not in the review list;
     *         AGW_REVIEW_OUTSIDE_FOLDER when the head is not known to be inside the folder
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException
     *         AGW_GITHUB_NOT_CONFIGURED for an organization without the GitHub integration;
     *         AGW_GITHUB_PULL_REQUEST_NOT_FOUND when GitHub has no such pull request
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException
     *         AGW_REVIEW_PULL_REQUEST_NOT_OPEN naming the state; AGW_REVIEW_HEAD_MOVED naming both commits, or
     *         without them when the recorded head moves while an approval is judged; AGW_RUN_OPEN for an approval
     *         while the ticket has an open run
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException
     *         INT_GITHUB_NOT_CONFIGURED when the reviewer account's token is blank
     * @throws com.korur.oba.connect.github.exception.GithubOutcomeUnknownException
     *         when GitHub may have stored the review without saying so
     * @throws RuntimeException
     *         when a read of the pull request in Skills' database before the post fails, with nothing posted: answered
     *         503 GEN_UPS_004 for a database timeout, else 500 GEN_INT_001
     */
    AgentReviewResponse post(User user, AgentReviewPostRequest request);

    /**
     * Records an ask for the reviewer agent's review of a head of an agent run's pull request, which a GitHub
     * delivery makes before it fires the reviewer's routine, so the sweep does not ask for the same head again
     * before its wait has passed. A pull request no agent run opened records nothing.
     *
     * A delivery that comes before Skills has the row of an agent run's pull request records nothing either. The
     * sweep's wait then counts from the moment Skills recorded the head, so it covers this ask as well.
     *
     * @param organizationId     the organization of the GitHub delivery
     * @param repositoryFullName the repository as "owner/name", in any case
     * @param number             the pull request number
     * @param headSha            the head the reviewer agent is asked to review
     */
    void recordReviewAsk(UUID organizationId, String repositoryFullName, int number, String headSha);

    /**
     * Tells whether an open run of its ticket holds the reviewer agent's review of a pull request. Skills refuses an
     * approval during such a run, so an ask would spend a reviewer session, and one of the few asks a head may get,
     * on a review that cannot be posted. A pull request no agent run opened has no ticket and is never held.
     *
     * @param organizationId     the organization of the pull request
     * @param repositoryFullName the repository as "owner/name", in any case
     * @param number             the pull request number
     * @return true when an agent run opened the pull request and its ticket has an open run
     */
    boolean isReviewHeldByOpenRun(UUID organizationId, String repositoryFullName, int number);

    /**
     * Asks the reviewer agent for a review of an agent run's open pull request whose head has no verdict
     * yet, so a GitHub delivery that was lost or blocked, or a reviewer session that failed, never leaves it
     * waiting for good. The ask is made only when
     * {@link com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidator#isReviewAskDue} finds it due and
     * {@link com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidator#isOpenPullRequestReviewWanted} finds
     * that the rules of a delivery hold for the pull request as GitHub shows it now. It is claimed before the
     * reviewer's routine is fired, so a delivery or another instance's sweep that asked meanwhile is not repeated.
     *
     * A head without a recorded ask is due only once the wait has passed since Skills recorded it, because its
     * delivery may have asked before Skills had the row. While the ticket has an open run nothing is asked, because Skills
     * would refuse the approval; a sweep after the run asks.
     *
     * In a repository listed with a folder, every call first applies the limit, also to a reviewed or refused head,
     * because the default branch or the list can change without an event. Only a head inside the folder is asked for.
     *
     * @param agentPullRequest the row of the pull request as the sweep read it
     * @return true when the ask was claimed and the reviewer's routine asked
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException
     *         AGW_GITHUB_PULL_REQUEST_NOT_FOUND when GitHub has no such pull request
     */
    boolean askForMissingReview(AgentPullRequest agentPullRequest);

    /**
     * Purpose:
     * Follows an agent run's open pull request until its merge: an open code quality warning is reported when
     * {@link com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidator#isCodeQualityWarningDue} finds it due.
     * A merge stuck outside the merge queue is tried again or left to a person.
     *
     * Bigger picture:
     * For the sweep, which logs a thrown failure. A pull request that ended, moved or is a draft, whose repository is
     * not listed as a whole, or whose author is no active member is left alone; without the reviewer token all are.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param pullRequestId the row of the pull request, read again here
     */
    void followUpOnMerge(UUID pullRequestId);

    /**
     * Purpose:
     * Turns GitHub's auto-merge off and on again for an approved pull request that stays out of the merge queue.
     *
     * Bigger picture:
     * It is turned on only when Skills clears the head again, and goes off again when a request for changes or a run
     * crossed the attempt. One that a person turned off meanwhile stays off.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param snapshot    the row as read before GitHub's merge state, so a later request for changes shows as new
     * @param pullRequest the pull request as GitHub showed it at the approved head
     */
    void retryStuckMerge(AgentPullRequest snapshot, GithubPullRequestPayload pullRequest);

    /**
     * Removes the credit line that the hosted environment of the agents' cloud sessions appends to the description of
     * every pull request a session opens or edits, before the reviewer agent is asked to review it. The repository
     * forbids crediting a tool in a description, so the reviewer agent would request changes on every agent pull
     * request, and the agent cannot take the line out itself, because its own edit gets it again.
     *
     * Only a pull request an agent run opened is touched; a person's description stays theirs. The description is read
     * first and replaced only when it ends with the
     * {@link com.korur.oba.apps.skills.agentwork.constant.AgentReviewConstant#HOSTED_CREDIT_SEPARATOR} line and
     * {@link com.korur.oba.apps.skills.agentwork.constant.AgentReviewConstant#HOSTED_CREDIT_LINE} as its very last
     * characters; only those two lines and the blank lines before them are removed. Both calls go through
     * {@link com.korur.oba.connect.github.client.GithubReviewerClient}, because only the reviewer account may edit a
     * description. An edit of the description that lands between the read and the edit is overwritten, a window of
     * under a second, which is accepted because the agent rarely edits its description and the next ask removes the
     * credit again.
     *
     * It never throws: a failed lookup, read or edit is logged at error, and the caller asks for the review anyway,
     * because a credit left in place stays visible and the reviewer agent flags it.
     *
     * @param organizationId     the organization of the pull request
     * @param repositoryFullName the repository as "owner/name", in any case
     * @param number             the pull request number
     */
    void removeHostedCredit(UUID organizationId, String repositoryFullName, int number);
}
