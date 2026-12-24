package com.korur.oba.connect.github.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * One check run on a commit, read for what it concluded.
 *
 * @param conclusion the outcome GitHub gives, such as "success", "failure" or "cancelled"; null while the run is
 *                   queued or in progress
 */
public record GithubCheckRunPayload(
        String conclusion
) {
}
