package com.korur.oba.shrine.document.constant.folder;

/**
 * Field names, limits and validation messages of document folders. The name limit repeats
 * the column size of shrine.document_folders, so a request that passes validation always fits
 * the table. A name holds no slash or backslash, so it never reads as a path.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class DocumentFolderConstant {

    private DocumentFolderConstant() {
        // Private constructor to prevent instantiation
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
     * Any text without a slash or a backslash.
     */
    public static final String NAME_PATTERN = "^[^/\\\\]*$";

    // -------------Validation messages-----------//

    public static final String NAME_REQUIRED_MESSAGE = "Name is required";
    public static final String NAME_SIZE_MESSAGE = "Name can not be longer than 100 characters";
    public static final String NAME_PATTERN_MESSAGE = "Name can not contain a slash or a backslash";
}
