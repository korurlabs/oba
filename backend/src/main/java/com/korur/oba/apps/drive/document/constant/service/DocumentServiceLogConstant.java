package com.korur.oba.apps.drive.document.constant.service;

/**
 * Log message constants for document service operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class DocumentServiceLogConstant {

    private DocumentServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String DOCUMENT_CREATED =
            "Document created: id={}, organizationId={}, templateId={}, createdBy={}";
    public static final String VERIFYING_UPLOAD_ACCESS = "Verifying upload access: organizationId={}, folderId={}";
    public static final String UPLOAD_ACCESS_VERIFIED = "Upload access verified: organizationId={}, folderId={}";
    public static final String UPLOADING_FILE_DOCUMENT = "Uploading file document: organizationId={}, folderId={}";
    public static final String FILE_DOCUMENT_UPLOADED =
            "File document uploaded: id={}, organizationId={}, folderId={}, size={}, createdBy={}";
    public static final String DOCUMENT_UPDATED = "Document updated: id={}, organizationId={}, updatedBy={}";
    public static final String DOCUMENT_FILES_REPLACED =
            "Document files replaced: id={}, organizationId={}, updatedBy={}";
    public static final String DOCUMENT_DELETED = "Document deleted: id={}, organizationId={}";
    public static final String DOCUMENT_ATTACHED =
            "Document attached: id={}, organizationId={}, entityType={}, entityId={}, attachmentId={}, userId={}";
    public static final String DOCUMENTS_DELETED_BY_ENTITY = "Documents deleted with their owner: count={}, "
            + "entityType={}, entityId={}";
    public static final String LISTING_DOCUMENTS = "Listing documents: organizationId={}, request={}";
    public static final String ASSIGNING_FOLDER = "Filing document in folder: id={}, folderId={}";
    public static final String FOLDER_ASSIGNED = "Document filed in folder: id={}, folderId={}, updatedBy={}";
    public static final String CHECKING_FOLDER_IN_USE = "Checking whether folder {} holds documents";
    public static final String FOLDER_IN_USE_CHECKED = "Folder {} holds documents: {}";
    // Never carries the search text, which is what a user typed.
    public static final String SEARCHING_DOCUMENTS = "Searching documents by title: organizationId={}, amount={}";
    public static final String DOCUMENTS_SEARCHED = "Documents searched by title: organizationId={}, found={}";
    public static final String READING_DOCUMENTS_BY_IDS = "Reading documents by ids: organizationId={}, requested={}";
    public static final String DOCUMENTS_BY_IDS_READ = "Documents by ids read: organizationId={}, found={}";
    public static final String READING_EDITOR = "Reading document editor config: id={}, organizationId={}, mode={}";
    public static final String EDITOR_READ = "Document editor config read: id={}, mode={}";
    public static final String FINDING_FILE_TYPE = "Finding document file type: id={}";
    public static final String FILE_TYPE_FOUND = "Document file type found: id={}, fileType={}";
    public static final String BUILDING_EDITOR_CONFIG = "Building document editor config: id={}, mode={}";
    public static final String EDITOR_CONFIG_BUILT = "Document editor config built: id={}, documentType={}";
    public static final String READING_EDITOR_FILE = "Reading document file for the editor: id={}, organizationId={}";
    public static final String EDITOR_FILE_READ = "Document file opened for the editor: id={}, bytes={}";
    public static final String FINDING_DOCUMENT_KEY = "Finding document key: id={}";
    public static final String DOCUMENT_KEY_FOUND = "Document key found: id={}, key={}";
    public static final String SAVING_EDITED_FILE =
            "Saving edited document file: id={}, organizationId={}, status={}";
    public static final String EDITED_FILE_SAVE_ANSWERED = "Edited document file save answered: id={}, outcome={}";
    public static final String EDITOR_STILL_EDITING = "Document still being edited, nothing to save: id={}";
    public static final String EDITOR_CLOSED_UNCHANGED = "Document editor closed without changes: id={}";
    public static final String EDITOR_REPORTED_SAVE_ERROR =
            "Document editor reported a save error, edits not stored: id={}, status={}";
    public static final String EDITOR_STATUS_UNKNOWN =
            "Document editor sent an unknown status, nothing saved: id={}, status={}";
    public static final String EDITED_FILE_SAVED =
            "Edited document file saved: id={}, organizationId={}, bytes={}, editorId={}";
    public static final String EDITED_FILE_DOCUMENT_GONE =
            "Edited document file dropped, document no longer exists: id={}, organizationId={}";
    public static final String EDITED_FILE_SAVE_REFUSED = "Edited document file not saved: id={}, errorCode={}";
    public static final String EDITED_FILE_SAVE_FAILED = "Edited document file not saved: id={}";
    public static final String EDITED_FILE_SAVE_FAILED_CLEANUP =
            "Edited document file row write failed, removing new blob: id={}, url={}";
    public static final String EDITED_FILE_TEMP_NOT_DELETED = "Temporary edited file not deleted: id={}";
    public static final String READING_DOCUMENT = "Reading document: id={}, organizationId={}";
    public static final String VERIFYING_LIBRARY_ACCESS = "Verifying library access: organizationId={}, action={}";
    public static final String LIBRARY_ACCESS_VERIFIED = "Library access verified: organizationId={}, action={}";
    public static final String CHECKING_RELATION_DOCUMENT_READER =
            "Checking whether the caller reads relation documents: organizationId={}";
    public static final String RELATION_DOCUMENT_READER_CHECKED =
            "Relation document reader checked: organizationId={}, reader={}";
    public static final String VERIFYING_ACCESS = "Verifying access to document: id={}, kind={}, action={}";
    public static final String ACCESS_VERIFIED = "Access to document verified: id={}, action={}";

    public static final String FILE_SAVE_FAILED_CLEANUP =
            "Saving the document file URLs failed, deleting the new blobs: htmlUrl={}, pdfUrl={}";
    public static final String FILE_DOCUMENT_SAVE_FAILED_CLEANUP =
            "Saving the uploaded file document failed, deleting its blob: fileUrl={}";
}
