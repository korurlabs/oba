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

    /**
     * The foreign key from a folder to its parent. A delete that loses a race against a new
     * subfolder fails on it.
     */
    public static final String PARENT_FOREIGN_KEY = "document_folders_parent_id_organization_id_fk";

    /**
     * The foreign key from a document to its folder. A delete that loses a race against a
     * document filed in the folder fails on it.
     */
    public static final String DOCUMENT_FOLDER_FOREIGN_KEY = "documents_folder_id_organization_id_fk";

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
