package com.korur.oba.shrine.mention.constant;

/**
 * Purpose:
 * Log messages written just before a mention rule refuses a request, naming type, id and app, never a
 * label, so a probe for an unreadable object shows in the logs while the response names nothing.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public final class MentionExceptionLogConstant {

    private MentionExceptionLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String TARGET_NOT_FOUND = "Mention target not found: type={}, id={}";

    public static final String TARGET_APP_CLOSED = "Mention target app is closed to the caller: type={}, id={}, app={}";
}
