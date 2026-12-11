package com.korur.oba.shrine.document.constant.controller.folder;

/**
 * Response message constants for document folder controller operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class DocumentFolderControllerResponseConstant {

    private DocumentFolderControllerResponseConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String RESPONSE_FOLDER_LIST_RETRIEVED = "Document folders retrieved successfully";
    public static final String RESPONSE_FOLDER_CREATED = "Document folder created successfully";
    public static final String RESPONSE_FOLDER_RENAMED = "Document folder renamed successfully";
    public static final String RESPONSE_FOLDER_MOVED = "Document folder moved successfully";
}
