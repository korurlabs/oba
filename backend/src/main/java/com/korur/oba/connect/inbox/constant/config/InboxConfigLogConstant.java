package com.korur.oba.connect.inbox.constant.config;

/**
 * Log message constants of the inbox configuration.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class InboxConfigLogConstant {

    private InboxConfigLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String EXECUTOR_REJECTED =
            "Inbox notification dropped, the inbox executor queue is full: queueCapacity={}";
}
