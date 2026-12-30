package com.korur.oba.apps.skills.agentwork.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentPullRequestConstant;
import com.korur.oba.apps.skills.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestCiState;
import com.korur.oba.connect.github.dto.GithubWorkflowRunPayload;

/**
 * The CI verdict on the head of a pull request an agent run opened, read from the GitHub Actions
 * workflow runs of that pull request's own branch on that commit:
 * - RED as soon as one run finished with a conclusion that does not pass, whatever the others do;
 * - GREEN when there is at least one run and every run finished with success, skipped or neutral;
 * - NONE when no run exists on the head once the wait after the push is over, so a repository
 *   without CI does not keep a ticket from review;
 * - PENDING otherwise.
 *
 * A run counts only when it ran on the head commit, on the pull request's head branch, and in the
 * pull request's own repository. Anyone can fork a public repository, push the same commit and
 * open a pull request from the fork; GitHub then runs that pull request's workflows in this
 * repository on the same commit. Such a run, which a maintainer may never approve, must not turn
 * the verdict red or keep it pending. A run whose head repository GitHub leaves out is not counted
 * either, since nothing shows it is the pull request's own.
 *
 * @param state      the verdict
 * @param failedRuns the finished runs that did not pass, empty unless the verdict is RED
 */
public record CiVerdictInternal(AgentPullRequestCiState state, List<GithubWorkflowRunPayload> failedRuns) {

    /**
     * Reads the verdict of one head.
     *
     * @param runs        the workflow runs GitHub lists for the head; a run that is not the pull
     *                    request's own is left out
     * @param pullRequest the pull request, for its repository, head branch and head commit
     * @param pushedAt    when the head was pushed
     * @param now         the moment of the verdict
     * @param ciWait      how long after the push a head without any run still waits for one
     * @return the verdict
     */
    public static CiVerdictInternal of(List<GithubWorkflowRunPayload> runs, AgentPullRequest pullRequest, Instant pushedAt,
                               Instant now, Duration ciWait) {
        List<GithubWorkflowRunPayload> failed = new ArrayList<>();
        // The number of runs that are the pull request's own runs on its head commit.
        int onHead = 0;
        // Stays true only while every counted run has finished with a passing conclusion.
        boolean allPassed = true;
        for (GithubWorkflowRunPayload run : runs) {
            // A run on another commit, on another branch or from a fork says nothing about this head, and a
            // fork's run that nobody approves would otherwise keep the verdict pending for good.
            if (!isOwnRunOnHead(run, pullRequest)) {
                continue;
            }
            onHead++;
            if (!isCompleted(run)) {
                // Still queued or running: no outcome yet, so the head cannot be green on this read.
                allPassed = false;
            } else if (!isPassing(run)) {
                // Finished without passing: kept, so the verdict can name the runs that failed.
                allPassed = false;
                failed.add(run);
            }
        }
        // One failed run decides the verdict even while other runs still go: nothing they do can make this
        // head pass, so waiting for them would only delay the verdict.
        if (!failed.isEmpty()) {
            return new CiVerdictInternal(AgentPullRequestCiState.RED, List.copyOf(failed));
        }
        // No run of its own on the head yet. Shortly after the push, CI may simply not have started, so the
        // head waits; once the wait is over, the repository is taken to run no CI on it, and NONE lets the
        // ticket go to review instead of waiting forever.
        if (onHead == 0) {
            boolean waitOver = !now.isBefore(pushedAt.plus(ciWait));
            return new CiVerdictInternal(waitOver ? AgentPullRequestCiState.NONE : AgentPullRequestCiState.PENDING, List.of());
        }
        // Runs exist and none failed: green once every one has finished, pending while one still goes.
        return new CiVerdictInternal(allPassed ? AgentPullRequestCiState.GREEN : AgentPullRequestCiState.PENDING, List.of());
    }

    private static boolean isOwnRunOnHead(GithubWorkflowRunPayload run, AgentPullRequest pullRequest) {
        return run.headSha() != null && run.headSha().equalsIgnoreCase(pullRequest.getHeadSha())
                && run.headRepositoryFullName() != null
                && run.headRepositoryFullName().equalsIgnoreCase(pullRequest.getRepositoryFullName())
                && pullRequest.getHeadBranch().equals(run.headBranch());
    }

    private static boolean isCompleted(GithubWorkflowRunPayload run) {
        return AgentPullRequestConstant.WORKFLOW_STATUS_COMPLETED.equalsIgnoreCase(run.status());
    }

    private static boolean isPassing(GithubWorkflowRunPayload run) {
        return run.conclusion() != null
                && AgentPullRequestConstant.PASSING_WORKFLOW_CONCLUSIONS.contains(run.conclusion().toLowerCase(Locale.ROOT));
    }
}
