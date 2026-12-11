package com.korur.oba.shrine.document.constant.folder;

/**
 * Log message constants for document folder domain exceptions.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class DocumentFolderExceptionLogConstant {

    private DocumentFolderExceptionLogConstant() {
        // Private constructor to prevent instantiation
    }

    /**
     * Log message for a folder that the organization does not have, missing or of another organization.
     */
    public static final String FOLDER_NOT_FOUND = "Document folder {} of organization {} not found";

    /**
     * Log message for a name a sibling already has, case ignored, under the parent (null at the root).
     */
    public static final String FOLDER_NAME_TAKEN = "Document folder name taken under parent {} of organization {}";

    /**
     * Log message for a move of a folder into itself or one of its own subfolders.
     */
    public static final String FOLDER_MOVE_INTO_OWN_SUBTREE =
            "Document folder {} can not move under {} of organization {}: its own subtree";

    /**
     * Log message for a delete of a folder that still holds folders or documents.
     */
    public static final String FOLDER_NOT_EMPTY = "Document folder {} of organization {} is not empty";
}
