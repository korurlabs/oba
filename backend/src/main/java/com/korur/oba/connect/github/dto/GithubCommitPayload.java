package com.korur.oba.connect.github.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * One commit of a pull request.
 *
 * @param sha         the commit id
 * @param authorLogin the login of the GitHub account of its author, null when the commit's email belongs to no account
 * @param message     the commit message
 */
public record GithubCommitPayload(
        String sha,
        String authorLogin,
        String message
) {
}
