package com.korur.oba.apps.kazan.agentrun.helper;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.constant.AgentPullRequestConstant;
import com.korur.oba.apps.kazan.agentrun.dto.embedded.AgentCiFailure;
import com.korur.oba.apps.kazan.agentrun.entity.AgentPullRequest;
import com.korur.oba.apps.kazan.agentrun.enums.AgentPullRequestCiState;
import com.korur.oba.connect.github.dto.GithubWorkflowRunPayload;

/**
 * The CI verdict on the head of a pull request an agent run opened, read from the GitHub Actions
 * workflow runs of that pull request's own branch on that commit:
 * - RED as soon as one run finished with a conclusion that does not pass, whatever the others do,
 *   so a fix can start without waiting for slow workflows;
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
 * Kazan, not the agent's session, counts the CI_FIX rounds, and {@link #hasFixRoundLeft} is the
 * cap: a failing fix stops after the configured rounds and a person takes over.
 *
 * @param state      the verdict
 * @param failedRuns the finished runs that did not pass, empty unless the verdict is RED
 */
public record CiVerdict(AgentPullRequestCiState state, List<GithubWorkflowRunPayload> failedRuns) {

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
    public static CiVerdict of(List<GithubWorkflowRunPayload> runs, AgentPullRequest pullRequest, Instant pushedAt,
                               Instant now, Duration ciWait) {
        List<GithubWorkflowRunPayload> failed = new ArrayList<>();
        int onHead = 0;
        boolean allPassed = true;
        for (GithubWorkflowRunPayload run : runs) {
            if (!isOwnRunOnHead(run, pullRequest)) {
                continue;
            }
            onHead++;
            if (!isCompleted(run)) {
                allPassed = false;
            } else if (!isPassing(run)) {
                allPassed = false;
                failed.add(run);
            }
        }
        if (!failed.isEmpty()) {
            return new CiVerdict(AgentPullRequestCiState.RED, List.copyOf(failed));
        }
        if (onHead == 0) {
            boolean waitOver = !now.isBefore(pushedAt.plus(ciWait));
            return new CiVerdict(waitOver ? AgentPullRequestCiState.NONE : AgentPullRequestCiState.PENDING, List.of());
        }
        return new CiVerdict(allPassed ? AgentPullRequestCiState.GREEN : AgentPullRequestCiState.PENDING, List.of());
    }

    /**
     * The failed runs as a CI fix run's brief names them: the workflow and its run on GitHub.
     *
     * @return one entry per failed run, empty unless the verdict is RED
     */
    public List<AgentCiFailure> failures() {
        return failedRuns.stream()
                .map((GithubWorkflowRunPayload run) -> new AgentCiFailure(run.name(), run.htmlUrl()))
                .toList();
    }

    /**
     * Tells whether Kazan may queue another CI_FIX run for the pull request.
     *
     * @param roundsUsed the CI_FIX runs queued for the pull request since the count was last reset
     * @param maxRounds  the cap
     * @return true while rounds are left
     */
    public static boolean hasFixRoundLeft(int roundsUsed, int maxRounds) {
        return roundsUsed < maxRounds;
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
