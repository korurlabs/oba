package com.korur.oba.shrine.mention.constant.controller;

/**
 * Purpose:
 * Log messages of the mention endpoints.
 *
 * Bigger picture:
 * Every log line already carries the caller and the organization, so a message adds only the object types and the
 * counts. Labels, paths, object ids and search texts stay out of it.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class MentionControllerLogConstant {

    private MentionControllerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String MENTIONED_IN_REQUEST =
            "Received request to list where an object is mentioned: type={}";
    public static final String MENTIONED_IN_COMPLETED =
            "List where an object is mentioned request completed: type={}, sources={}";

    public static final String TARGETS_REQUEST =
            "Received request to list mention targets: requested types={}, amount={}";
    public static final String TARGETS_COMPLETED =
            "List mention targets request completed: requested types={}, amount={}, shown={}";

    public static final String RESOLVE_REQUEST = "Received request to resolve mentions: asked={}";
    public static final String RESOLVE_COMPLETED = "Resolve mentions request completed: asked={}, shown={}";
}
