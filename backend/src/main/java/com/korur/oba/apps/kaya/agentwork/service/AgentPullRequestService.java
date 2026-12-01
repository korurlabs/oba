package com.korur.oba.apps.kaya.agentwork.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentReviewSendRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentReviewSendResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Write operations of the loop on a pull request an agent run opened: the head, the end of the
 * pull request, the review that counts, the CI verdict, and the FIX and CI_FIX runs Kaya queues
 * by itself or holds.
 *
 * A change that arrives as a GitHub delivery is applied once: the delivery ID is recorded in the
 * transaction that applies it, so a redelivery changes nothing. Every change locks the pull
 * request's row first, so a delivery, the sweeper and a person's release never interleave.
 *
 * Before a FIX or CI_FIX run that Kaya queues by itself, the changed files are read on GitHub; a
 * pull request that touches agent configuration, or whose files cannot be read in full, holds the
 * run until a person reads the diff and releases it.
 */
public interface AgentPullRequestService {

    /**
     * Applies a push to the head of a pull request: the new head is stored and CI is watched again.
     *
     * @param organizationId     organization that owns the GitHub integration
     * @param deliveryId         GitHub's ID of the delivery
     * @param repositoryFullName repository as "owner/name"
     * @param number             pull request number
     * @param headSha            the new head commit
     * @return true when the pull request is an agent run's and the head changed now
     */
    boolean applyPush(UUID organizationId, String deliveryId, String repositoryFullName, int number, String headSha);

    /**
     * Applies the end of a pull request. A merge comments and ends the wait of builds on the same
     * files; the ticket keeps its status, because DONE is a person's decision. A close without a
     * merge also cancels the ticket's open run and moves the ticket back to TODO.
     *
     * @param organizationId     organization that owns the GitHub integration
     * @param deliveryId         GitHub's ID of the delivery
     * @param repositoryFullName repository as "owner/name"
     * @param number             pull request number
     * @param merged             whether the pull request was merged
     * @return true when the pull request is an agent run's and ended now
     */
    boolean applyClose(UUID organizationId, String deliveryId, String repositoryFullName, int number, boolean merged);

    /**
     * Records a review, a diff comment or a conversation comment that counts for the agent. No
     * comment queues a run by itself; a person sends the review to the agent.
     *
     * @param organizationId     organization that owns the GitHub integration
     * @param deliveryId         GitHub's ID of the delivery
     * @param event              the GitHub event of the delivery
     * @param repositoryFullName repository as "owner/name"
     * @param number             pull request number
     * @param at                 when the review or comment was written
     * @return true when the pull request is an agent run's and the moment was recorded now
     */
    boolean applyCountingEvent(UUID organizationId, String deliveryId, String event, String repositoryFullName,
                               int number, Instant at);

    /**
     * Reads the CI verdict of each open pull request of an agent run whose head is the commit of
     * a finished workflow run. Green or not run moves the ticket to IN_REVIEW; red queues a CI_FIX
     * run while rounds are left, holds it on agent configuration, or ends the loop at the cap.
     *
     * @param organizationId     organization that owns the GitHub integration
     * @param deliveryId         GitHub's ID of the delivery
     * @param repositoryFullName repository as "owner/name"
     * @param headSha            the commit the workflow run ran on
     */
    void applyWorkflowRun(UUID organizationId, String deliveryId, String repositoryFullName, String headSha);

    /**
     * Reads an open pull request of an agent run on GitHub and applies what a lost delivery would
     * have changed: its end, its head, the latest review that counts and its CI verdict; then
     * queues the pending FIX run when one waits.
     *
     * @param pullRequestId the pull request's row
     */
    void reconcile(UUID pullRequestId);

    /**
     * Queues the FIX run a person sent while another run was open, once no run is open on the
     * ticket: with the sent review as it read when it was sent, unless the pull request used its
     * fix runs or the run must be held.
     *
     * @param pullRequestId the pull request's row
     */
    void queuePendingFix(UUID pullRequestId);

    /**
     * Queues the pending FIX runs of every open pull request of an organization whose ticket has no
     * open run, for a run that just ended.
     *
     * @param organizationId the organization
     */
    void queuePendingFixes(UUID organizationId);

    /**
     * Releases the run held on the open pull request of a ticket and queues it, for a person who
     * read the diff. A released CI_FIX run uses a CI round and a released FIX run carries the sent
     * review. The person read the files of the head the run was held on, so on that head the release
     * skips the read of the changed files; on a newer head it reads them again, and agent
     * configuration or an unreadable list holds the run again on that head and refuses the release.
     * A held run builds on the plan of the pull request, so it is queued only while that plan is
     * APPROVED. The release runs in its own transaction, so a renewed hold stays when it refuses. Only an
     * ADMIN or OWNER or the owner of the agent that opened the pull request releases it, since the run
     * spends that owner's session usage.
     *
     * @param caller         the person who releases
     * @param organizationId the caller's organization
     * @param ticketId       the ticket
     * @return the queued run
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException GEN_SEC_003 when the person is
     *         neither an ADMIN or OWNER nor the owner of the agent that opened the pull request
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException STA_AGENT_RUN_HELD_AGAIN
     *         when the new head holds the run again, naming the head it is now held on and the agent
     *         configuration paths that hold it, STA_AGENT_RUN_NOTHING_TO_RETRY when the plan is no
     *         longer APPROVED
     */
    AgentRun releaseHeldRun(User caller, UUID organizationId, UUID ticketId);

    /**
     * Sends the counting review comments a person selected to the agent of the ticket's open pull
     * request, each named by its kind and GitHub ID, since each kind is a GitHub list with IDs of its
     * own. The comments are read on GitHub and stored as sent, with their kind, so a later edit on
     * GitHub does not change what the agent is asked to fix. While a run of the ticket is open the send
     * waits on the pull request and the FIX run follows when that run ends; a later send replaces a
     * waiting one. Otherwise the FIX run is queued at once, on no head, so the check before the fire
     * reads the changed files. A run held because the pull request changes agent configuration is
     * released by the send when the request names the head it is held on: the person saw the held paths
     * of that head in the send dialog, so the FIX run skips the read of the changed files on that head,
     * and a newer head is read again before the run fires.
     *
     * @param caller         the person who sends
     * @param organizationId the caller's organization
     * @param boardId        the board in the path
     * @param ticketId       the ticket
     * @param request        the comments to send, each named by its kind and GitHub ID, and the held head the
     *                       send dialog showed
     * @return whether the send waits for an open run, the queued run otherwise, and the number of comments sent
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException GEN_SEC_003 when the person is
     *         neither an ADMIN or OWNER nor the owner of the agent that opened the pull request
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException AGW_TICKET_NOT_FOUND when the
     *         ticket is not on that board of the organization, NOT_AGENT_PULL_REQUEST_FOUND without an open pull request of an
     *         agent run, AGW_GITHUB_NOT_CONFIGURED without a GitHub connection
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException STA_AGENT_TICKET_DONE when the
     *         ticket is done, STA_AGENT_PULL_REQUEST_FIX_RUNS_USED when no FIX run is left,
     *         STA_AGENT_RUN_NOT_FIREABLE when the agent cannot be fired, STA_AGENT_RUN_HELD_ON_OTHER_HEAD when
     *         a run is held on another head than the request names, STA_AGENT_REVIEW_SENT_MEANWHILE when
     *         another send or the pending fix queued a FIX run while the comments were read
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException
     *         VAL_AGENT_REVIEW_COMMENT_NOT_COUNTING for a kind and ID that name no counting comment still to
     *         send
     */
    AgentReviewSendResponse sendReview(User caller, UUID organizationId, UUID boardId, UUID ticketId,
                                       AgentReviewSendRequest request);

    /**
     * Checks a queued FIX or CI_FIX run right before its fire against the pull request's head on
     * GitHub. When that head is the one whose changed files were read for the run, the run fires on
     * it. When it moved, its changed files are read again: clean files make it the run's head, which
     * the brief serves; agent configuration, a file list that could not be read in full, or a head
     * that moved again during the read hold the run on the pull request instead, as a hold at queueing
     * does. A held run ends CANCELLED, gives its round back and comments on the ticket, and a person's
     * release queues it again. A run whose ticket has no open pull request left, because it merged or
     * closed while the run waited, ends CANCELLED with reason PULL_REQUEST_ENDED, is not held and reads
     * nothing on GitHub.
     *
     * Runs inside the fire claim, under the agent's fire lock, and reads GitHub before it locks the
     * pull request row; it then locks the pull request row, the ticket and the run, in that order. With
     * no open pull request it locks the ticket and then the run.
     *
     * @param run the QUEUED run about to be claimed for a fire
     * @return true when the run must not be fired: it was held, its pull request ended, or it ended
     *         meanwhile
     */
    boolean holdBeforeFire(AgentRun run);
}
