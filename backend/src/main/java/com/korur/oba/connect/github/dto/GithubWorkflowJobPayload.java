package com.korur.oba.connect.github.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;

// 4. Internal

/**
 * One job of a workflow run; its id names the job's log.
 *
 * @param id          the job id
 * @param runId       the run it belongs to
 * @param name        the job name
 * @param status      GitHub's status
 * @param conclusion  GitHub's conclusion, null until the job completes
 * @param startedAt   when it started
 * @param completedAt when it completed, null before
 * @param htmlUrl     the job on github.com
 */
public record GithubWorkflowJobPayload(
        long id,
        long runId,
        String name,
        String status,
        String conclusion,
        Instant startedAt,
        Instant completedAt,
        String htmlUrl
) {
}
