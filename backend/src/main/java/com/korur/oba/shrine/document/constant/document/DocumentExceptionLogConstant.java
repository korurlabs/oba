package com.korur.oba.shrine.document.constant.document;

/**
 * Log message constants for document domain exceptions.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class DocumentExceptionLogConstant {

    private DocumentExceptionLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String DOCUMENT_NOT_FOUND = "Document not found: id={}, organizationId={}";
    public static final String ACTION_REFUSED_FOR_KIND = "Document action refused for its kind: id={}, kind={}";
    public static final String UPLOAD_FILE_MISSING = "Document upload refused, file missing or empty";
    public static final String UPLOAD_FILE_TOO_LARGE = "Document upload refused, file too large: size={}, limit={}";
    public static final String UPLOAD_FILE_NAME_REFUSED = "Document upload refused, file name blank or too long: length={}";
    public static final String UPLOAD_TITLE_TOO_LONG = "Document upload refused, title too long: length={}, limit={}";
    public static final String DOCUMENT_WITHOUT_PDF = "Document refused for an attachment, no PDF: id={}";
    public static final String ENTITY_TYPE_NOT_ATTACHABLE =
            "Document attach refused, entity type not attachable: documentId={}, entityType={}";
    public static final String MAIL_OF_OTHER_RELATION =
            "Document attach refused, mail of another relation: documentId={}, mailId={}, documentRelationId={}, "
                    + "mailRelationId={}";
    public static final String EDITOR_NOT_CONFIGURED = "Document editor refused, editor not configured: id={}";
    public static final String DOCUMENT_NOT_EDITABLE =
            "Document editor refused, not editable: id={}, kind={}, fileType={}, size={}, limit={}";
    public static final String EDITED_FILE_STALE =
            "Edited document file refused, older version: id={}, callbackKey={}, currentKey={}";
    public static final String EDITOR_USER_MISSING = "Edited document file refused, no editor named: id={}";
    public static final String EDITOR_USER_NOT_MEMBER_ID =
            "Edited document file refused, last editor is not a member id: id={}";
}
