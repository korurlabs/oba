package com.korur.oba.connect.github.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Purpose:
 * Holds what GitHub shows on a pull request, from one read.
 *
 * Bigger picture:
 * The head comes with the warning, so the caller can tell which commit the warning was seen on.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-28
 * @param headSha                the pull request's head when it was read
 * @param codeQualityWarningOpen true when a code quality warning is unresolved among the first 100 review threads
 * @param approved               true when GitHub's overall review decision is approved
 * @param mergeStateStatus       GitHub's merge state, such as CLEAN, BLOCKED or UNKNOWN
 * @param autoMergeOn            true when auto-merge is on
 * @param inMergeQueue           true when the pull request is in the merge queue
 */
public record GithubMergeStatePayload(String headSha, boolean codeQualityWarningOpen, boolean approved,
                                      String mergeStateStatus, boolean autoMergeOn, boolean inMergeQueue) {}
