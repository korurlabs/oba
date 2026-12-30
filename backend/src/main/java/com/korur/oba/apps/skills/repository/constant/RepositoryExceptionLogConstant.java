package com.korur.oba.apps.skills.repository.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Log messages written just before a remote or a repository is refused: a remote Skills cannot read,
 * a remote the organization already has, and ingest into an archived repository.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class RepositoryExceptionLogConstant {

    private RepositoryExceptionLogConstant() {
    }

    public static final String REMOTE_URL_INVALID = "A request for organization {} gave a remote URL that is not a git remote Skills accepts";
    public static final String REPOSITORY_EXISTS = "User {} tried to connect a remote that organization {} already has as repository {} ({})";
    public static final String REPOSITORY_ARCHIVED = "Repository {} of organization {} is archived; ingest refused";
}
