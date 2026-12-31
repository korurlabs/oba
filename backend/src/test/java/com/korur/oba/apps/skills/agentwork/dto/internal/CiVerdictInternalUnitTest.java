package com.korur.oba.apps.skills.agentwork.dto.internal;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestCiState;

import static com.korur.oba.apps.skills.agentwork.mock_data.AgentPullRequestMocks.HEAD_BRANCH;
import static com.korur.oba.apps.skills.agentwork.mock_data.AgentPullRequestMocks.HEAD_SHA;
import static com.korur.oba.apps.skills.agentwork.mock_data.AgentPullRequestMocks.OTHER_SHA;
import static com.korur.oba.apps.skills.agentwork.mock_data.AgentPullRequestMocks.REPOSITORY;
import static com.korur.oba.apps.skills.agentwork.mock_data.AgentPullRequestMocks.openPullRequest;
import static com.korur.oba.apps.skills.agentwork.mock_data.AgentPullRequestMocks.workflowRun;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CiVerdictInternalUnitTest {

    private static final Instant PUSHED_AT = Instant.parse("2026-11-30T10:00:00Z");
    private static final Duration WAIT = Duration.ofMinutes(30);
    private static final Instant SOON = PUSHED_AT.plus(Duration.ofMinutes(5));
    private static final Instant LATER = PUSHED_AT.plus(Duration.ofMinutes(31));
    private static final String FORK = "outsider/loop-it";

    private final AgentPullRequest pullRequest = openPullRequest(UUID.randomUUID(), UUID.randomUUID(),
            UUID.randomUUID());

    /**
     * Three finished runs on the head that ended in success, skipped and neutral make the verdict GREEN with no failed
     * runs, since each of those conclusions passes.
     */
    @Test
    void of_everyRunPassed_isGreen() {
        CiVerdictInternal verdict = CiVerdictInternal.of(List.of(workflowRun(HEAD_SHA, "completed", "success"),
                workflowRun(HEAD_SHA, "completed", "skipped"), workflowRun(HEAD_SHA, "completed", "neutral")),
                pullRequest, PUSHED_AT, SOON, WAIT);

        assertEquals(AgentPullRequestCiState.GREEN, verdict.state());
        assertTrue(verdict.failedRuns().isEmpty());
    }

    /**
     * One failed run on the head makes the verdict RED with that run as its only failed run, even while another run on
     * the head is still in progress, so the agent hears of the failure without waiting for the rest.
     */
    @Test
    void of_oneRunFailedWhileAnotherRuns_isRedAtOnce() {
        CiVerdictInternal verdict = CiVerdictInternal.of(List.of(workflowRun(HEAD_SHA, "in_progress", null),
                workflowRun(HEAD_SHA, "completed", "failure")), pullRequest, PUSHED_AT, SOON, WAIT);

        assertEquals(AgentPullRequestCiState.RED, verdict.state());
        assertEquals(1, verdict.failedRuns().size());
    }

    /**
     * A run on the head that finished as timed out, cancelled, action required, startup failure or stale makes the
     * verdict RED, since none of those conclusions passes.
     */
    @Test
    void of_timedOutCancelledOrNeedingAPerson_isRed() {
        for (String conclusion : List.of("timed_out", "cancelled", "action_required", "startup_failure", "stale")) {
            CiVerdictInternal verdict = CiVerdictInternal.of(List.of(workflowRun(HEAD_SHA, "completed", conclusion)), pullRequest,
                    PUSHED_AT, SOON, WAIT);

            assertEquals(AgentPullRequestCiState.RED, verdict.state(), conclusion + " fails CI");
        }
    }

    /**
     * A head with one passed run and one queued run stays PENDING, even after the wait for CI is over, because a run is
     * still going.
     */
    @Test
    void of_runStillGoing_isPending() {
        CiVerdictInternal verdict = CiVerdictInternal.of(List.of(workflowRun(HEAD_SHA, "completed", "success"),
                workflowRun(HEAD_SHA, "queued", null)), pullRequest, PUSHED_AT, LATER, WAIT);

        assertEquals(AgentPullRequestCiState.PENDING, verdict.state());
    }

    /**
     * A head without any run five minutes after the push, within the 30-minute wait for CI, is PENDING.
     */
    @Test
    void of_noRunWithinTheWait_isPending() {
        CiVerdictInternal verdict = CiVerdictInternal.of(List.of(), pullRequest, PUSHED_AT, SOON, WAIT);

        assertEquals(AgentPullRequestCiState.PENDING, verdict.state());
    }

    /**
     * A head still without any run 31 minutes after the push, past the 30-minute wait for CI, gets the verdict NONE, so
     * a repository without CI does not keep the ticket from review.
     */
    @Test
    void of_noRunAfterTheWait_isNone() {
        CiVerdictInternal verdict = CiVerdictInternal.of(List.of(), pullRequest, PUSHED_AT, LATER, WAIT);

        assertEquals(AgentPullRequestCiState.NONE, verdict.state());
    }

    /**
     * A failed run on another commit is left out, so the passed run on the head makes the verdict GREEN.
     */
    @Test
    void of_failedRunOnAnotherCommit_isLeftOut() {
        CiVerdictInternal verdict = CiVerdictInternal.of(List.of(workflowRun(OTHER_SHA, "completed", "failure"),
                workflowRun(HEAD_SHA, "completed", "success")), pullRequest, PUSHED_AT, SOON, WAIT);

        assertEquals(AgentPullRequestCiState.GREEN, verdict.state());
    }

    /**
     * A failed run from a fork with the same commit and the same branch name is left out, so the passed run of the pull
     * request's own repository makes the verdict GREEN and an outsider's fork cannot turn it red.
     */
    @Test
    void of_forkRunOnTheSameCommitAndBranchName_isLeftOut() {
        CiVerdictInternal verdict = CiVerdictInternal.of(List.of(workflowRun(HEAD_SHA, "completed", "failure", FORK, HEAD_BRANCH),
                workflowRun(HEAD_SHA, "completed", "success")), pullRequest, PUSHED_AT, SOON, WAIT);

        assertEquals(AgentPullRequestCiState.GREEN, verdict.state());
    }

    /**
     * When the only run on the head comes from a fork and waits for a maintainer's approval, it is left out, so after
     * the wait for CI the verdict is NONE instead of pending forever.
     */
    @Test
    void of_onlyForkRunsAfterTheWait_isNone() {
        CiVerdictInternal verdict = CiVerdictInternal.of(List.of(workflowRun(HEAD_SHA, "completed", "action_required", FORK,
                HEAD_BRANCH)), pullRequest, PUSHED_AT, LATER, WAIT);

        assertEquals(AgentPullRequestCiState.NONE, verdict.state());
    }

    /**
     * A failed run in the pull request's own repository on another branch with the same commit is left out, so the
     * passed run on the head branch makes the verdict GREEN.
     */
    @Test
    void of_runOnAnotherBranchWithTheSameCommit_isLeftOut() {
        CiVerdictInternal verdict = CiVerdictInternal.of(List.of(workflowRun(HEAD_SHA, "completed", "failure", REPOSITORY,
                "feat/other"), workflowRun(HEAD_SHA, "completed", "success")), pullRequest, PUSHED_AT, SOON, WAIT);

        assertEquals(AgentPullRequestCiState.GREEN, verdict.state());
    }

    /**
     * A failed run whose head repository GitHub left out is not counted, since nothing shows it is the pull request's
     * own, so the passed run makes the verdict GREEN.
     */
    @Test
    void of_runWithoutHeadRepository_isLeftOut() {
        CiVerdictInternal verdict = CiVerdictInternal.of(List.of(workflowRun(HEAD_SHA, "completed", "failure", null, HEAD_BRANCH),
                workflowRun(HEAD_SHA, "completed", "success")), pullRequest, PUSHED_AT, SOON, WAIT);

        assertEquals(AgentPullRequestCiState.GREEN, verdict.state());
    }

    /**
     * A failed run whose head repository is the pull request's own repository spelled in upper case still counts,
     * because the repository names are compared without case, so the verdict is RED with that one failed run.
     */
    @Test
    void of_ownRunWithTheRepositoryNameInAnotherCase_counts() {
        CiVerdictInternal verdict = CiVerdictInternal.of(List.of(workflowRun(HEAD_SHA, "completed", "failure",
                REPOSITORY.toUpperCase(Locale.ROOT), HEAD_BRANCH)), pullRequest, PUSHED_AT, SOON, WAIT);

        assertEquals(AgentPullRequestCiState.RED, verdict.state());
        assertEquals(1, verdict.failedRuns().size());
    }
}
