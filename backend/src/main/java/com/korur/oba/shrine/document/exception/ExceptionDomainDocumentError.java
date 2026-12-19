package com.korur.oba.shrine.document.exception;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionCategory;
import com.korur.oba.dojo.exception.enums.ExceptionDomainError;

/**
 * Domain-specific error codes for documents and document templates (DOC): the designed HTML
 * files of an organization and the PDFs rendered from them, and the folders that file the
 * documents.
 *
 * Codes are namespaced by ExceptionCategory: DOC_NOT_* for not-found, DOC_STA_* for a state
 * that refuses the action, DOC_VAL_* for a request that breaks a rule. Numeric suffixes are
 * append-only: never renumber an existing code, since clients may already match on it.
 */
public enum ExceptionDomainDocumentError implements ExceptionDomainError {

    // ── Not Found (DOC_NOT) ─────────────────────────────────────────────────
    // Also the answer for a template of another organization, so an id reveals nothing to another tenant.
    NOT_DOCUMENT_TEMPLATE_FOUND("DOC_NOT_001", "Document template not found.", ExceptionCategory.NOT),
    NOT_DOCUMENT_FOUND("DOC_NOT_002", "Document not found.", ExceptionCategory.NOT),
    // Also the answer for a folder of another organization, so a folder id reveals nothing to another tenant.
    NOT_DOCUMENT_FOLDER_FOUND("DOC_NOT_003", "Document folder not found.", ExceptionCategory.NOT),

    // ── State (DOC_STA) ─────────────────────────────────────────────────────
    STA_DOCUMENT_TEMPLATE_NAME_TAKEN("DOC_STA_001",
            "The organization already has a template with this name in this language.", ExceptionCategory.STA),
    // A SIGNATURE template holds other content than the rest, so its files would no longer fit the new type.
    STA_DOCUMENT_TEMPLATE_TYPE_LOCKED("DOC_STA_002",
            "A template with files can not change into or out of the type SIGNATURE.", ExceptionCategory.STA),
    // Folder names are unique among the folders of one parent, case ignored, as at the root.
    STA_DOCUMENT_FOLDER_NAME_TAKEN("DOC_STA_003",
            "The parent folder already has a folder with this name.", ExceptionCategory.STA),
    // A folder is deleted only when empty, so no document or subfolder is lost with it.
    STA_DOCUMENT_FOLDER_NOT_EMPTY("DOC_STA_004",
            "The folder still holds folders or documents.", ExceptionCategory.STA),
    // The editor server's addresses or shared secret are not set, so no editor session can be signed.
    STA_DOCUMENT_EDITOR_NOT_CONFIGURED("DOC_STA_005",
            "The document editor is not available.", ExceptionCategory.STA),
    // An edited file of an older version must never overwrite a newer stored file.
    STA_DOCUMENT_EDITED_FILE_STALE("DOC_STA_006",
            "The edited file belongs to an older version of the document.", ExceptionCategory.STA),

    // ── Validation (DOC_VAL) ────────────────────────────────────────────────
    VAL_FILE_NOT_HTML_OR_PDF("DOC_VAL_001", "The file is not the HTML or PDF file it should be.", ExceptionCategory.VAL),
    VAL_DOCUMENT_NOT_USABLE("DOC_VAL_002", "The document template can not be used here.", ExceptionCategory.VAL),
    VAL_DOCUMENT_WITHOUT_PDF("DOC_VAL_003", "The document has no PDF yet.", ExceptionCategory.VAL),
    VAL_DOCUMENT_OTHER_RELATION("DOC_VAL_004", "The mail belongs to another relation than the document.",
            ExceptionCategory.VAL),
    VAL_SIGNATURE_HTML_REFUSED("DOC_VAL_005",
            "The signature HTML has no signature table.", ExceptionCategory.VAL),
    // Moving a folder into itself or below one of its own subfolders would make a cycle.
    VAL_DOCUMENT_FOLDER_MOVE_INTO_OWN_SUBTREE("DOC_VAL_006",
            "A folder can not be moved into itself or one of its own subfolders.", ExceptionCategory.VAL),
    // A FILE document is a stored file without fields, an owner or a PDF, so it can not be edited, have its
    // files replaced or be attached to a mail.
    VAL_ACTION_NOT_ALLOWED_FOR_KIND("DOC_VAL_007",
            "This action is not available for this kind of document.", ExceptionCategory.VAL),
    // Only a stored Word or Excel file within the editor's size limit opens in the editor.
    VAL_DOCUMENT_NOT_EDITABLE("DOC_VAL_008",
            "This document can not be opened in the editor.", ExceptionCategory.VAL),
    // A save is recorded under the member who edited last, so a callback without a member id is refused.
    VAL_DOCUMENT_EDITOR_UNKNOWN("DOC_VAL_009",
            "The editor callback names no known editor.", ExceptionCategory.VAL);

    private final String code;
    private final String message;
    private final ExceptionCategory category;

    ExceptionDomainDocumentError(String code, String message, ExceptionCategory category) {
        this.code = code;
        this.message = message;
        this.category = category;
    }

    @Override
    public String getCode() {
        return code;
    }

    @Override
    public String getMessage() {
        return message;
    }

    @Override
    public ExceptionCategory getCategory() {
        return category;
    }
}
