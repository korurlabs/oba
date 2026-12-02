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
 * @param commitSha        the commit GitHub read the entry from: the head for a file the pull request adds
 *                         or changes, the base for a file it removes; null when GitHub names no full
 *                         commit SHA for it
 */
public record GithubPullRequestFilePayload(
        String filename,
        String previousFilename,
        String status,
        String commitSha
) {
}
