package com.korur.oba.connect.github.constant.controller;

/**
 * Log messages of the GitHub webhook controller.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class GithubWebhookControllerLogConstant {

    private GithubWebhookControllerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String GITHUB_WEBHOOK_REQUEST = "Received GitHub delivery {} of event {}, {} bytes";
    public static final String GITHUB_WEBHOOK_COMPLETED = "GitHub delivery {} of event {} completed: published {}";
}
