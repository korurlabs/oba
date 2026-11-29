package com.korur.oba.connect.github.constant.controller;

/**
 * Response messages of the GitHub webhook controller.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class GithubWebhookControllerResponseConstant {

    private GithubWebhookControllerResponseConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String RESPONSE_DELIVERY_RECEIVED = "GitHub delivery received successfully";
}
