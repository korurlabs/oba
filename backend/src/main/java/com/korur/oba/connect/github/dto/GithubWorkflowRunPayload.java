package com.korur.oba.connect.github.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.List;

// 4. Internal

/**
 * One GitHub Actions workflow run, from a webhook delivery or from the run list of a commit.
 *
 * @param id                     the run id
 * @param name                   the workflow name
 * @param path                   the workflow file, for example ".github/workflows/ci.yml"
 * @param event                  the event that started the run, for example "pull_request"
 * @param status                 GitHub's status, for example "in_progress" or "completed"
 * @param conclusion             GitHub's conclusion, for example "success" or "failure"; null until the run completes
 * @param headSha                the commit the run ran on
 * @param headBranch             the branch the run ran on
 * @param headRepositoryFullName the "owner/name" of the repository that holds that branch: this
 *                               repository, or a fork for a fork's pull request; null when GitHub sends none
 * @param runAttempt             the attempt, from 1
 * @param pullRequestNumbers     the pull requests of the repository the run belongs to; empty for a fork's branch
 * @param htmlUrl                the run on github.com
 * @param createdAt              when it was created
 * @param updatedAt              when it last changed
 */
public record GithubWorkflowRunPayload(
        long id,
        String name,
        String path,
        String event,
        String status,
        String conclusion,
        String headSha,
        String headBranch,
        String headRepositoryFullName,
        int runAttempt,
        List<Integer> pullRequestNumbers,
        String htmlUrl,
        Instant createdAt,
        Instant updatedAt
) {
}
