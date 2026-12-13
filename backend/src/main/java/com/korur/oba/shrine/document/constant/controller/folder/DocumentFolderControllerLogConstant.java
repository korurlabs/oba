package com.korur.oba.shrine.document.constant.controller.folder;

/**
 * Purpose:
 * Holds the log messages of the document folder controller.
 *
 * Bigger picture:
 * One place for the wording keeps the request and completion lines of each folder endpoint
 * consistent, so a log search finds them all. Final with a private constructor, since it only
 * holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
 */
public final class DocumentFolderControllerLogConstant {

    /**
     * Purpose:
     * Prevents instantiation of this constants holder.
     *
     * Bigger picture:
     * The class is only ever read through its static fields.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     */
    private DocumentFolderControllerLogConstant() {
    }

    // Logged when a folder list request arrives and when it is answered; the end line carries the count.
    public static final String FOLDER_LIST_REQUEST = "Received request to list document folders";
    public static final String FOLDER_LIST_COMPLETED = "List document folders request completed: {} folders";

    // Logged when a folder create request arrives and when it is answered; the start line carries
    // the parent id, the end line the new folder id, never the name.
    public static final String FOLDER_CREATE_REQUEST = "Received request to create a document folder under parent {}";
    public static final String FOLDER_CREATE_COMPLETED = "Create document folder request completed: folder {}";

    // Logged when a folder rename request arrives and when it is answered; both carry the folder
    // id, never the name.
    public static final String FOLDER_RENAME_REQUEST = "Received request to rename document folder {}";
    public static final String FOLDER_RENAME_COMPLETED = "Rename document folder request completed: folder {}";

    // Logged when a folder move request arrives and when it is answered; the start line carries the
    // folder and the new parent id, the end line the folder id.
    public static final String FOLDER_MOVE_REQUEST = "Received request to move document folder {} under parent {}";
    public static final String FOLDER_MOVE_COMPLETED = "Move document folder request completed: folder {}";

    // Logged when a folder delete request arrives and when it is answered; both carry the folder id.
    public static final String FOLDER_DELETE_REQUEST = "Received request to delete document folder {}";
    public static final String FOLDER_DELETE_COMPLETED = "Delete document folder request completed: folder {}";
}
