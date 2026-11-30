package com.korur.oba.connect.github.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * One "Kazan human approval" check run that the approvals App holds on a commit, whoever posted it
 * with the App's key.
 *
 * @param id         GitHub's ID of the check run
 * @param externalId the reference it was posted with, which Kazan sets to the approval's ID; null
 *                   when it was posted without one
 * @param passing    true when its conclusion lets a required check pass (success, neutral or
 *                   skipped); false for any other conclusion and while it is not completed
 */
public record GithubApprovalCheckRunPayload(
        long id,
        String externalId,
        boolean passing
) {
}
