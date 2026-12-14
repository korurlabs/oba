package com.korur.oba.shrine.document.constant.folder;

/**
 * Purpose:
 * Holds the limits, pattern, unique index name and validation messages of document folder names.
 *
 * Bigger picture:
 * The name limit repeats the column size of shrine.document_folders, so a valid name always fits.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
 */
public final class DocumentFolderConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    private DocumentFolderConstant() {
    }

    // -------------Limits-----------//

    public static final int NAME_MAX_LENGTH = 100;

    // -------------Constraints-----------//

    /**
     * The unique index on (organization_id, parent_id, lower(name)) that keeps sibling names unique,
     * case ignored. A write that loses a race past the name check fails on it, and Postgres names
     * the index in the violation.
     */
    public static final String NAME_UNIQUE_INDEX = "document_folders_organization_id_parent_id_name_uk";

    // -------------Patterns-----------//

    /**
     * Any text without a slash or a backslash, so a folder name never reads as a path.
     */
    public static final String NAME_PATTERN = "^[^/\\\\]*$";

    // -------------Validation messages-----------//

    public static final String NAME_REQUIRED_MESSAGE = "Name is required";
    public static final String NAME_SIZE_MESSAGE = "Name can not be longer than 100 characters";
    public static final String NAME_PATTERN_MESSAGE = "Name can not contain a slash or a backslash";
}
