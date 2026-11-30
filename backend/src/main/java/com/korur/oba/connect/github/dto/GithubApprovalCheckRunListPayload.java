package com.korur.oba.connect.github.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * The "Kazan human approval" check runs that the approvals App holds on one commit.
 *
 * @param checkRuns the check runs read
 * @param complete  false when the read limit of 300 check runs was reached, so further check runs,
 *                  passing ones among them, may be missing
 */
public record GithubApprovalCheckRunListPayload(
        List<GithubApprovalCheckRunPayload> checkRuns,
        boolean complete
) {
}
