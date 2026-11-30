package com.korur.oba.apps.kazan.agentrun.helper;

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
import com.korur.oba.apps.kazan.agentrun.dto.embedded.AgentCiFailure;
import com.korur.oba.apps.kazan.agentrun.entity.AgentPullRequest;
import com.korur.oba.apps.kazan.agentrun.enums.AgentPullRequestCiState;

import static com.korur.oba.apps.kazan.agentrun.mock_data.AgentPullRequestMocks.HEAD_BRANCH;
import static com.korur.oba.apps.kazan.agentrun.mock_data.AgentPullRequestMocks.HEAD_SHA;
import static com.korur.oba.apps.kazan.agentrun.mock_data.AgentPullRequestMocks.OTHER_SHA;
import static com.korur.oba.apps.kazan.agentrun.mock_data.AgentPullRequestMocks.REPOSITORY;
import static com.korur.oba.apps.kazan.agentrun.mock_data.AgentPullRequestMocks.openPullRequest;
import static com.korur.oba.apps.kazan.agentrun.mock_data.AgentPullRequestMocks.workflowRun;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CiVerdictUnitTest {

    private static final Instant PUSHED_AT = Instant.parse("2026-11-30T10:00:00Z");
    private static final Duration WAIT = Duration.ofMinutes(30);
    private static final Instant SOON = PUSHED_AT.plus(Duration.ofMinutes(5));
    private static final Instant LATER = PUSHED_AT.plus(Duration.ofMinutes(31));
    private static final String FORK = "outsider/loop-it";

    private final AgentPullRequest pullRequest = openPullRequest(UUID.randomUUID(), UUID.randomUUID(),
            UUID.randomUUID());

    @Test
    void of_everyRunPassed_isGreen() {
        CiVerdict verdict = CiVerdict.of(List.of(workflowRun(HEAD_SHA, "completed", "success"),
                workflowRun(HEAD_SHA, "completed", "skipped"), workflowRun(HEAD_SHA, "completed", "neutral")),
                pullRequest, PUSHED_AT, SOON, WAIT);

        assertEquals(AgentPullRequestCiState.GREEN, verdict.state());
        assertTrue(verdict.failedRuns().isEmpty());
    }

    @Test
    void of_oneRunFailedWhileAnotherRuns_isRedAtOnce() {
        CiVerdict verdict = CiVerdict.of(List.of(workflowRun(HEAD_SHA, "in_progress", null),
                workflowRun(HEAD_SHA, "completed", "failure")), pullRequest, PUSHED_AT, SOON, WAIT);

        assertEquals(AgentPullRequestCiState.RED, verdict.state());
        assertEquals(1, verdict.failedRuns().size());
    }

    @Test
    void of_timedOutCancelledOrNeedingAPerson_isRed() {
        for (String conclusion : List.of("timed_out", "cancelled", "action_required", "startup_failure", "stale")) {
            CiVerdict verdict = CiVerdict.of(List.of(workflowRun(HEAD_SHA, "completed", conclusion)), pullRequest,
                    PUSHED_AT, SOON, WAIT);

            assertEquals(AgentPullRequestCiState.RED, verdict.state(), conclusion + " fails CI");
        }
    }

    @Test
    void of_runStillGoing_isPending() {
        CiVerdict verdict = CiVerdict.of(List.of(workflowRun(HEAD_SHA, "completed", "success"),
                workflowRun(HEAD_SHA, "queued", null)), pullRequest, PUSHED_AT, LATER, WAIT);

        assertEquals(AgentPullRequestCiState.PENDING, verdict.state());
    }

    @Test
    void of_noRunWithinTheWait_isPending() {
        CiVerdict verdict = CiVerdict.of(List.of(), pullRequest, PUSHED_AT, SOON, WAIT);

        assertEquals(AgentPullRequestCiState.PENDING, verdict.state());
    }

    @Test
    void of_noRunAfterTheWait_isNone() {
        CiVerdict verdict = CiVerdict.of(List.of(), pullRequest, PUSHED_AT, LATER, WAIT);

        assertEquals(AgentPullRequestCiState.NONE, verdict.state());
    }

    @Test
    void of_failedRunOnAnotherCommit_isLeftOut() {
        CiVerdict verdict = CiVerdict.of(List.of(workflowRun(OTHER_SHA, "completed", "failure"),
                workflowRun(HEAD_SHA, "completed", "success")), pullRequest, PUSHED_AT, SOON, WAIT);

        assertEquals(AgentPullRequestCiState.GREEN, verdict.state());
    }

    @Test
    void of_forkRunOnTheSameCommitAndBranchName_isLeftOut() {
        CiVerdict verdict = CiVerdict.of(List.of(workflowRun(HEAD_SHA, "completed", "failure", FORK, HEAD_BRANCH),
                workflowRun(HEAD_SHA, "completed", "success")), pullRequest, PUSHED_AT, SOON, WAIT);

        assertEquals(AgentPullRequestCiState.GREEN, verdict.state());
    }

    @Test
    void of_onlyForkRunsAfterTheWait_isNone() {
        CiVerdict verdict = CiVerdict.of(List.of(workflowRun(HEAD_SHA, "completed", "action_required", FORK,
                HEAD_BRANCH)), pullRequest, PUSHED_AT, LATER, WAIT);

        assertEquals(AgentPullRequestCiState.NONE, verdict.state());
    }

    @Test
    void of_runOnAnotherBranchWithTheSameCommit_isLeftOut() {
        CiVerdict verdict = CiVerdict.of(List.of(workflowRun(HEAD_SHA, "completed", "failure", REPOSITORY,
                "feat/other"), workflowRun(HEAD_SHA, "completed", "success")), pullRequest, PUSHED_AT, SOON, WAIT);

        assertEquals(AgentPullRequestCiState.GREEN, verdict.state());
    }

    @Test
    void of_runWithoutHeadRepository_isLeftOut() {
        CiVerdict verdict = CiVerdict.of(List.of(workflowRun(HEAD_SHA, "completed", "failure", null, HEAD_BRANCH),
                workflowRun(HEAD_SHA, "completed", "success")), pullRequest, PUSHED_AT, SOON, WAIT);

        assertEquals(AgentPullRequestCiState.GREEN, verdict.state());
    }

    @Test
    void of_ownRunWithTheRepositoryNameInAnotherCase_counts() {
        CiVerdict verdict = CiVerdict.of(List.of(workflowRun(HEAD_SHA, "completed", "failure",
                REPOSITORY.toUpperCase(Locale.ROOT), HEAD_BRANCH)), pullRequest, PUSHED_AT, SOON, WAIT);

        assertEquals(AgentPullRequestCiState.RED, verdict.state());
        assertEquals(1, verdict.failedRuns().size());
    }

    @Test
    void failures_redVerdict_namesEachFailedWorkflowAndLinksItsRun() {
        CiVerdict verdict = CiVerdict.of(List.of(workflowRun(HEAD_SHA, "completed", "success"),
                workflowRun(HEAD_SHA, "completed", "failure")), pullRequest, PUSHED_AT, SOON, WAIT);

        assertEquals(List.of(new AgentCiFailure("CI", "https://github.com/" + REPOSITORY + "/actions/runs/1")),
                verdict.failures());
    }

    @Test
    void failures_greenVerdict_isEmpty() {
        CiVerdict verdict = CiVerdict.of(List.of(workflowRun(HEAD_SHA, "completed", "success")), pullRequest,
                PUSHED_AT, SOON, WAIT);

        assertTrue(verdict.failures().isEmpty());
    }

    @Test
    void hasFixRoundLeft_belowAndAtTheCap_answersByCount() {
        assertTrue(CiVerdict.hasFixRoundLeft(1, 2));
        assertFalse(CiVerdict.hasFixRoundLeft(2, 2));
    }
}
