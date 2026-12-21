package com.korur.oba.shrine.mention.constant;

/**
 * Purpose:
 * Log messages written just before a mention rule refuses a request. Each names the type, the id
 * and, where it applies, the app of the refusal, never a label, so a probe for an object the caller
 * may not read shows in the logs while the response names nothing.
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

    /** A target its provider does not return as readable: missing, deleted, of another organization or hidden. */
    public static final String TARGET_NOT_FOUND = "Mention target not found: type={}, id={}";

    /** A target refused because the caller has no access to the app that owns its type. */
    public static final String TARGET_APP_CLOSED = "Mention target app is closed to the caller: type={}, id={}, app={}";
}
