package com.korur.oba.connect.github.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * The check runs of one name on one commit.
 *
 * @param checkRuns the check runs read
 * @param complete  false when the commit holds more runs of that name than one read returns, so further runs, ones
 *                  that did not pass among them, may be missing
 */
public record GithubCheckRunListPayload(
        List<GithubCheckRunPayload> checkRuns,
        boolean complete
) {
}
