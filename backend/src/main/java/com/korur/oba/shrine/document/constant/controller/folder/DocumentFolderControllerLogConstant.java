package com.korur.oba.shrine.document.constant.controller.folder;

/**
 * Log message constants for document folder controller operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class DocumentFolderControllerLogConstant {

    private DocumentFolderControllerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String FOLDER_LIST_REQUEST = "Received request to list document folders";
    public static final String FOLDER_LIST_COMPLETED = "List document folders request completed: {} folders";
    public static final String FOLDER_CREATE_REQUEST = "Received request to create a document folder under parent {}";
    public static final String FOLDER_CREATE_COMPLETED = "Create document folder request completed: folder {}";
    public static final String FOLDER_RENAME_REQUEST = "Received request to rename document folder {}";
    public static final String FOLDER_RENAME_COMPLETED = "Rename document folder request completed: folder {}";
    public static final String FOLDER_MOVE_REQUEST = "Received request to move document folder {} under parent {}";
    public static final String FOLDER_MOVE_COMPLETED = "Move document folder request completed: folder {}";
    public static final String FOLDER_DELETE_REQUEST = "Received request to delete document folder {}";
    public static final String FOLDER_DELETE_COMPLETED = "Delete document folder request completed: folder {}";
}
