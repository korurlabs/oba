package com.korur.oba.shrine.keysequence.constant.controller;

/**
 * Purpose:
 * Holds the log messages that {@link com.korur.oba.shrine.keysequence.controller.KeySequenceController} writes at the
 * start and end of each request.
 *
 * Bigger picture:
 * Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public final class KeySequenceControllerLogConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    private KeySequenceControllerLogConstant() {
    }

    // Logged when a read of the key prefixes is received.
    public static final String KEY_PREFIXES_LIST_REQUEST = "Received request to list key prefixes: organizationId={}";

    // Logged when a read of the key prefixes completes.
    public static final String KEY_PREFIXES_LIST_REQUEST_COMPLETED = "Key prefixes list request completed: "
            + "organizationId={}";

    // Logged when an update of the key prefixes is received.
    public static final String KEY_PREFIXES_UPDATE_REQUEST = "Received request to update key prefixes: "
            + "organizationId={}, count={}";

    // Logged when an update of the key prefixes completes.
    public static final String KEY_PREFIXES_UPDATE_REQUEST_COMPLETED = "Key prefixes update request completed: "
            + "organizationId={}";
}
