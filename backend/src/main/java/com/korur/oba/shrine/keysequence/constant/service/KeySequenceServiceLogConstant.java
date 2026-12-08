package com.korur.oba.shrine.keysequence.constant.service;

/**
 * Purpose:
 * Holds the log messages that {@link com.korur.oba.shrine.keysequence.service.impl.KeySequenceServiceImpl} and
 * {@link com.korur.oba.shrine.keysequence.service.impl.KeySequenceQueryServiceImpl} write when they issue a number,
 * change a key prefix or read one.
 *
 * Bigger picture:
 * Numbers and prefixes make up the keys that audit records cite, so every issued number and every prefix change is
 * logged with the organization and the kind, and a prefix change also with the user. Final with a private constructor,
 * since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public final class KeySequenceServiceLogConstant {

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
    private KeySequenceServiceLogConstant() {
    }

    // Logged when a create asks for the next number of a kind.
    public static final String NUMBER_ISSUING = "Issuing key number: organizationId={}, kind={}";

    // Logged when the counter hands out the next number of a kind.
    public static final String NUMBER_ISSUED = "Key number issued: organizationId={}, kind={}, number={}";

    // Logged when an admin asks to change the key prefix of a kind.
    public static final String KEY_PREFIX_CHANGING = "Changing key prefix: userId={}, organizationId={}, kind={}";

    // Logged when the key prefix of a kind changes, with the old and new prefix.
    public static final String KEY_PREFIX_CHANGED = "Key prefix changed: userId={}, organizationId={}, kind={}, "
            + "oldPrefix={}, newPrefix={}";

    // Logged when the key prefix of a kind is asked for.
    public static final String KEY_PREFIX_READING = "Reading key prefix: organizationId={}, kind={}";

    // Logged with the key prefix in force for a kind.
    public static final String KEY_PREFIX_READ = "Key prefix read: organizationId={}, kind={}, prefix={}";

    // Logged when an admin asks to save several key prefixes at once.
    public static final String KEY_PREFIXES_UPDATING = "Updating key prefixes: userId={}, organizationId={}, count={}";

    // Logged when all key prefixes of one update are saved.
    public static final String KEY_PREFIXES_UPDATED = "Key prefixes updated: userId={}, organizationId={}, count={}";

    // Logged when the key prefixes of every kind of an organization are asked for.
    public static final String KEY_PREFIXES_LISTING = "Listing key prefixes: organizationId={}";

    // Logged with how many kinds the list of key prefixes holds.
    public static final String KEY_PREFIXES_LISTED = "Key prefixes listed: organizationId={}, count={}";
}
