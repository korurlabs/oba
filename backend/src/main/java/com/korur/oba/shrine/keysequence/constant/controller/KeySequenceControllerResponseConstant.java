package com.korur.oba.shrine.keysequence.constant.controller;

/**
 * Purpose:
 * Holds the response messages of {@link com.korur.oba.shrine.keysequence.controller.KeySequenceController}.
 *
 * Bigger picture:
 * Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public final class KeySequenceControllerResponseConstant {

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
    private KeySequenceControllerResponseConstant() {
    }

    // Response message of the key prefixes read.
    public static final String RESPONSE_KEY_PREFIXES_RETRIEVED = "Key prefixes retrieved successfully";

    // Response message of the key prefixes update.
    public static final String RESPONSE_KEY_PREFIXES_UPDATED = "Key prefixes updated successfully";
}
