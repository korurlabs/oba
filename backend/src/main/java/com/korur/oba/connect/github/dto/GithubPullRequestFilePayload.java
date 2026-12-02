package com.korur.oba.connect.github.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * One file a pull request changes.
 *
 * @param filename         the path after the change
 * @param previousFilename the path before a rename, null otherwise
 * @param status           GitHub's status, for example "added", "modified", "removed" or "renamed"
 */
public record GithubPullRequestFilePayload(
        String filename,
        String previousFilename,
        String status
) {
}
