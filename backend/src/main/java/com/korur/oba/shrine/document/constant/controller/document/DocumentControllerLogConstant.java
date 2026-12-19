package com.korur.oba.shrine.document.constant.controller.document;

/**
 * Log message constants for document controller operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class DocumentControllerLogConstant {

    private DocumentControllerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String DOCUMENT_LIST_REQUEST = "Received request to list documents";
    public static final String DOCUMENT_LIST_COMPLETED = "List documents request completed";

    public static final String DOCUMENT_CREATE_REQUEST = "Received request to create document";
    public static final String DOCUMENT_CREATE_COMPLETED = "Create document request completed";

    public static final String DOCUMENT_GET_REQUEST = "Received request to get document";
    public static final String DOCUMENT_GET_COMPLETED = "Get document request completed";

    public static final String DOCUMENT_UPDATE_REQUEST = "Received request to update document";
    public static final String DOCUMENT_UPDATE_COMPLETED = "Update document request completed";

    public static final String DOCUMENT_UPLOAD_REQUEST = "Received request to upload a file document";
    public static final String DOCUMENT_UPLOAD_COMPLETED = "Upload file document request completed";
    public static final String DOCUMENT_FILES_REQUEST = "Received request to replace document files";
    public static final String DOCUMENT_FILES_COMPLETED = "Replace document files request completed";

    public static final String DOCUMENT_DELETE_REQUEST = "Received request to delete document";
    public static final String DOCUMENT_DELETE_COMPLETED = "Delete document request completed";

    public static final String DOCUMENT_ATTACH_REQUEST = "Received request to attach document";
    public static final String DOCUMENT_ATTACH_COMPLETED = "Attach document request completed";

    public static final String DOCUMENT_FOLDER_REQUEST = "Received request to file document in folder";
    public static final String DOCUMENT_FOLDER_COMPLETED = "File document in folder request completed";

    public static final String DOCUMENT_EDITOR_REQUEST = "Received request to open document in the editor";
    public static final String DOCUMENT_EDITOR_COMPLETED = "Open document in the editor request completed";
}
