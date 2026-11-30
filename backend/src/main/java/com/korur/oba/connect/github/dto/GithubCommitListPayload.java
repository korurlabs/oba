package com.korur.oba.connect.github.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * The commits of a pull request, oldest first.
 *
 * @param commits  the commits read
 * @param complete false when GitHub's limit of 250 commits was reached, so later commits may be missing
 */
public record GithubCommitListPayload(
        List<GithubCommitPayload> commits,
        boolean complete
) {
}
