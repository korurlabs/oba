package com.korur.oba.connect.github.constant.service;

/**
 * Log messages of the GitHub webhook intake service.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class GithubWebhookServiceLogConstant {

    private GithubWebhookServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String DELIVERY_IGNORED_EVENT = "GitHub delivery {} of event {} ignored: the App does not act on it";
    public static final String DELIVERY_IGNORED_INSTALLATION =
            "GitHub delivery {} of event {} ignored: it reports on installation {}, not the configured one";
    public static final String DELIVERY_IGNORED_NOT_PULL_REQUEST =
            "GitHub delivery {} of event {} ignored: the comment is on an issue, not a pull request";
    public static final String DELIVERY_ID_INVALID =
            "GitHub delivery of event {} refused: its X-GitHub-Delivery header of {} characters is missing or no GUID";
    public static final String DELIVERY_UNREADABLE =
            "GitHub delivery {} of event {} refused: the body is no JSON of that event or lacks {}";
    public static final String DELIVERY_PUBLISHED = "GitHub delivery {} of event {} ({}) on {} published as {}";
}
