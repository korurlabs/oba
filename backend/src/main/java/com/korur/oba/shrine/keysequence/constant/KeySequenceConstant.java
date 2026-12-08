package com.korur.oba.shrine.keysequence.constant;

/**
 * Purpose:
 * Holds the prefix rule, the field names and the validation messages of an organization's key sequences.
 *
 * Bigger picture:
 * The prefix rule repeats the check constraint on the prefix column of shrine.key_sequences, so a request that passes
 * validation always fits the table. The default prefixes live with the kinds in
 * {@link com.korur.oba.shrine.keysequence.enums.KeySequenceKind}. Final with a private constructor, since it only
 * holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public final class KeySequenceConstant {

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
    private KeySequenceConstant() {
    }

    // -------------Field names-----------//

    // Names the key kind in the error values of a refused prefix update.
    public static final String FIELD_KIND = "kind";

    // -------------Rules-----------//

    // Shape of every key prefix: 2 to 10 upper-case letters and digits, starting with a letter, without a hyphen so a
    // key splits at its one hyphen.
    public static final String PREFIX_PATTERN = "^[A-Z][A-Z0-9]{1,9}$";

    // -------------Validation messages-----------//

    // Shown when a prefix update names no prefix at all.
    public static final String PREFIXES_REQUIRED_MESSAGE = "At least one key prefix is required";

    // Shown when the list of a prefix update holds a null entry.
    public static final String PREFIX_ENTRY_REQUIRED_MESSAGE = "A key prefix entry must not be null";

    // Shown when a prefix entry names no kind.
    public static final String KIND_REQUIRED_MESSAGE = "Key kind is required";

    // Shown when a prefix entry has no prefix.
    public static final String PREFIX_REQUIRED_MESSAGE = "Key prefix is required";

    // Shown when a prefix does not match the prefix rule.
    public static final String PREFIX_PATTERN_MESSAGE = "Key prefix must be 2 to 10 upper-case letters and digits, "
            + "starting with a letter";
}
