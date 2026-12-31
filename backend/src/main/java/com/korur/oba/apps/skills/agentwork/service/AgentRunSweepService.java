package com.korur.oba.apps.skills.agentwork.service;

/**
 * The sweep that keeps agent runs and their pull requests from hanging. Each step handles every
 * item on its own, so one failure is logged and leaves the other items to be swept.
 */
public interface AgentRunSweepService {

    /**
     * Fires again a run whose fire started no session or that the vendor refused, and ends as
     * FAILED with reason FIRE_LOST a run whose fires are used up. A fire refused for the vendor's
     * limit does not count.
     *
     * @return the runs fired again or ended
     */
    int recoverFires();

    /**
     * Ends as TIMED_OUT each running run past its deadline, with a comment and the ticket back in
     * TODO.
     *
     * @return the runs ended
     */
    int endOverdueRuns();

    /**
     * Cancels each open run whose ticket is gone, DONE or no longer assigned to its agent.
     *
     * @return the runs cancelled
     */
    int cancelOrphanRuns();

    /**
     * Queues the BUILD run of each approved plan version that never got one, because the queue after its
     * decision failed or found the agent unassigned or unable to start. Each version is tried again at every
     * sweep until its run is queued, its ticket is DONE or gone, or its agent can be started again.
     *
     * @return the BUILD runs queued
     */
    int queueApprovedBuilds();

    /**
     * Asks for the next fire of every agent with a queued run that waits for no fire, so a run
     * held back by the busy cap or the fire budget starts once there is room.
     *
     * @return the agents asked for
     */
    int fireQueuedRuns();

    /**
     * Reads every open pull request of an agent run on GitHub, for the organization of the GitHub
     * App, and applies what a lost delivery would have changed.
     * Then {@link AgentReviewService#followUpOnMerge} follows each; it counts as read also when that fails.
     *
     * @return the pull requests read
     */
    int reconcilePullRequests();

    /**
     * Asks the reviewer agent again for a review of every open pull request of an agent run whose head has no
     * verdict yet, for the organization of the GitHub App, so a lost or blocked GitHub delivery or a reviewer
     * session that failed never leaves it waiting for good. One head is asked for at most once per wait and only
     * a few times in all, as {@link AgentReviewService#askForMissingReview} decides.
     *
     * @return the reviews asked for
     */
    int askForMissingReviews();
}
