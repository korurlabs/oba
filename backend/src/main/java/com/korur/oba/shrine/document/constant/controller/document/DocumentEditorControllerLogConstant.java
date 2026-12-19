package com.korur.oba.shrine.document.constant.controller.document;

/**
 * Log message constants for the requests of the Euro Office editor server.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class DocumentEditorControllerLogConstant {

    private DocumentEditorControllerLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String EDITOR_FILE_REQUEST =
            "Received request of the editor to download a document file: documentId={}, organizationId={}";
    public static final String EDITOR_FILE_COMPLETED =
            "Editor download of a document file started streaming: documentId={}, bytes={}";
    public static final String EDITOR_CALLBACK_REQUEST =
            "Received save callback of the editor: documentId={}, organizationId={}, status={}";
    public static final String EDITOR_CALLBACK_COMPLETED =
            "Editor save callback answered: documentId={}, outcome={}";
}
