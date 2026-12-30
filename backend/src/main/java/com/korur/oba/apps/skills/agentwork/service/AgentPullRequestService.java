package com.korur.oba.apps.skills.agentwork.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.skills.agentwork.enums.AgentMergeRetryStep;
import com.korur.oba.apps.skills.agentwork.enums.AgentReviewFolderState;
import com.korur.oba.connect.github.dto.GithubMergeStatePayload;

/**
 * Write operations of the loop on a pull request an agent run opened: the head, the end of the
 * pull request and the CI verdict.
 *
 * A change that arrives as a GitHub delivery is applied once: the delivery ID is recorded in the
 * transaction that applies it, so a redelivery changes nothing. Every change locks the pull
 * request's row first, so a delivery and the sweeper never interleave.
 */
public interface AgentPullRequestService {

    /**
     * Applies a push to the head of a pull request: the new head is stored, CI is watched again and
     * the push is counted; the push that reaches the cap moves the ticket back to TODO. Only a push on
     * top of the recorded head applies, so deliveries that arrive late, out of order or replayed leave
     * the pull request alone; the sweep reads the head from GitHub instead.
     *
     * Before the head moves, the files the new head changes against the base branch are read on GitHub;
     * a head that changes agent configuration is recorded for good, and a push with no push allowance
     * since the head last moved is recorded as unchecked. Each record is commented on the ticket once,
     * and its failing check run is posted on this head and on every later one. When that read or the
     * move fails, the head does not move, the failure is logged as an error, and the head is recorded as
     * not checked, which refuses the agent's pushes until a sweep has read the head GitHub shows. A check
     * run post that fails after the move is logged the same way and leaves the moved head and its records.
     * Either way the delivery is still handled without an error, so the other listeners of the delivery
     * run; only a failure to write the not-checked record is thrown.
     *
     * @param organizationId     organization that owns the GitHub integration
     * @param deliveryId         GitHub's ID of the delivery
     * @param repositoryFullName repository as "owner/name"
     * @param number             pull request number
     * @param baseRef            the pull request's base branch, which the head's files are read against
     * @param before             the head commit before the push, as the delivery names it; null when it names none
     * @param headSha            the new head commit
     * @return true when the pull request is an agent run's and the head changed now; false also when a
     *         failure after the read was logged
     */
    boolean applyPush(UUID organizationId, String deliveryId, String repositoryFullName, int number, String baseRef,
                      String before, String headSha);

    /**
     * Closes an agent's pull request that GitHub reports merged or closed. A merge into the repository's
     * default branch moves the ticket to DONE, from TODO, IN_PROGRESS or IN_REVIEW, after moving a backlog
     * ticket into its board's ACTIVE sprint, while the agent is still assigned to it; marks the pull request's
     * shares in the pull requests channel MERGED; comments; and ends the wait of builds on the same files. A
     * merge into another branch is recorded and commented only, since only the default branch is behind the
     * repository's review rules. A close without a merge also cancels the ticket's open run and moves the
     * ticket back to TODO.
     *
     * @param organizationId     organization that owns the GitHub integration
     * @param deliveryId         GitHub's ID of the delivery
     * @param repositoryFullName repository as "owner/name"
     * @param number             pull request number
     * @param merged             whether the pull request was merged
     * @param baseRef            the branch the pull request merges into
     * @param defaultBranch      the repository's default branch as the delivery names it; null when it names
     *                           none, and a merge then does not count as shipped
     * @return true when the pull request is an agent run's and closed now
     */
    boolean closePullRequest(UUID organizationId, String deliveryId, String repositoryFullName, int number,
                             boolean merged, String baseRef, String defaultBranch);

    /**
     * Reads the CI verdict of each open pull request of an agent run whose head is the commit of
     * a finished workflow run. Green or not run moves the ticket to IN_REVIEW; red is recorded and
     * leaves the ticket where it is, since the agent's session fixes the failing checks.
     *
     * @param organizationId     organization that owns the GitHub integration
     * @param deliveryId         GitHub's ID of the delivery
     * @param repositoryFullName repository as "owner/name"
     * @param headSha            the commit the workflow run ran on
     */
    void applyWorkflowRun(UUID organizationId, String deliveryId, String repositoryFullName, String headSha);

    /**
     * Reads an open pull request of an agent run on GitHub and applies what a lost delivery would
     * have changed: its end, its head and its CI verdict. It is also the only place that judges CI
     * again after a verdict was deferred because a run of the ticket was still open, and the only
     * place that finds merge conflicts, for which GitHub sends no event; each conflicting head is
     * reported once. A head GitHub shows is moved to only when GitHub says it is newer than the
     * recorded one, and it goes through the same guards as a pushed head, before CI is judged. While no
     * head was found changing agent configuration, an unmoved head is read for it too, so the head
     * recorded when the run finished is checked; a head found changing it is recorded for good. A
     * GitHub head that cannot be read is recorded as not checked, and this pass ends there; the next
     * pass reads again, and a read that succeeds clears that record.
     *
     * @param pullRequestId the pull request's row
     */
    void reconcile(UUID pullRequestId);

    /**
     * Applies the folder the review list limits the reviewer agent to. Unless the head of an agent's open pull request
     * is inside it, automatic merge is turned off, and a head known not to fit is reported once: on the ticket and,
     * when it is only behind, with a failing check run. A failed GitHub call is logged; a database failure is thrown.
     *
     * @param organizationId     organization that owns the GitHub integration
     * @param repositoryFullName repository as "owner/name"
     * @param number             pull request number
     * @param baseRef            the branch the pull request merges into
     * @param defaultBranch      the repository's default branch; null when GitHub named none
     * @param headSha            the head commit that is judged
     * @param reviewWanted       whether a review is wanted; without one, a person's pull request is not judged
     * @return how the head relates to the folder; UNREAD also when it was not judged
     */
    AgentReviewFolderState applyFolderLimit(UUID organizationId, String repositoryFullName, int number, String baseRef,
                                            String defaultBranch, String headSha, boolean reviewWanted);

    /**
     * Purpose:
     * Reports an open code quality warning once per head, with one ticket comment and one failing check run.
     *
     * Bigger picture:
     * An ended pull request, a moved head and a head reported before are left alone. The head and the ticket comment
     * are committed before the check run is posted, so a failed post is thrown and not tried again for that head.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param snapshot the pull request's row as read when its head was found with an open warning
     */
    void reportCodeQualityWarning(AgentPullRequest snapshot);

    /**
     * Purpose:
     * Chooses what the sweep does next about a pull request that may be stuck outside the merge queue, and stores it.
     *
     * Bigger picture:
     * The step is committed before this returns, so a crash or a second instance never leads to an extra attempt.
     * NONE, with nothing stored, also answers for an ended pull request and for an attempt during an open run.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param pullRequestId the pull request's row
     * @param mergeState    what GitHub shows on the pull request now
     * @return the step the caller has to carry out
     */
    AgentMergeRetryStep advanceMergeRetry(UUID pullRequestId, GithubMergeStatePayload mergeState);

    /**
     * Purpose:
     * Stores that the attempt on a head ended, so a later sweep does not take it for a lost one.
     *
     * Bigger picture:
     * An attempt on another head stays open.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param pullRequestId the pull request's row
     * @param headSha       the head the attempt was made on
     */
    void closeMergeRetry(UUID pullRequestId, String headSha);

    /**
     * Purpose:
     * Leaves the merge of a head to a person, with one ticket comment per head.
     *
     * Bigger picture:
     * A push during the attempt does not hide the report. A failure is thrown and stores nothing.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-28
     * @param pullRequestId   the pull request's row
     * @param headSha         the head the attempts were made on
     * @param commentTemplate the comment, with a place for the pull request number and one for the head
     */
    void leaveMergeToPerson(UUID pullRequestId, String headSha, String commentTemplate);
}
