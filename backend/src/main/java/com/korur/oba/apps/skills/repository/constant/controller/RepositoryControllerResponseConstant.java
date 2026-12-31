package com.korur.oba.apps.skills.repository.constant.controller;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Response messages of the repository controller.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class RepositoryControllerResponseConstant {

    private RepositoryControllerResponseConstant() {
    }

    public static final String RESPONSE_REPOSITORIES_RETRIEVED = "Repositories retrieved successfully";
    public static final String RESPONSE_REPOSITORY_RETRIEVED = "Repository retrieved successfully";
    public static final String RESPONSE_REPOSITORY_UPDATED = "Repository updated successfully";
    public static final String RESPONSE_REPOSITORY_CREATED = "Repository connected successfully";
}
