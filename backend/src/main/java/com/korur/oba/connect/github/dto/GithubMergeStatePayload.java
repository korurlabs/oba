package com.korur.oba.connect.github.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * What GitHub shows on a pull request, from one read, so the caller can tell which commit a warning was seen on.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-28
 * @param headSha                the pull request's head when it was read
 * @param codeQualityWarningOpen true when a warning of GitHub's code quality analysis is unresolved, among the first
 *                               100 review threads only
 */
public record GithubMergeStatePayload(String headSha, boolean codeQualityWarningOpen) {}
