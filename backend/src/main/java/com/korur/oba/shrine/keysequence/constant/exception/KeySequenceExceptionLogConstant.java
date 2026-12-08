package com.korur.oba.shrine.keysequence.constant.exception;

/**
 * Purpose:
 * Holds the log messages of the key sequence checks that refuse a request.
 *
 * Bigger picture:
 * Written at warn level by {@link com.korur.oba.shrine.keysequence.validator.KeySequenceValidator}, because a refused
 * request is a client error, not a fault. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public final class KeySequenceExceptionLogConstant {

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
    private KeySequenceExceptionLogConstant() {
    }

    // Logged when a prefix update names the same kind twice.
    public static final String KIND_DUPLICATE = "Key prefix update refused, kind given twice: organizationId={}, "
            + "kind={}";
}
