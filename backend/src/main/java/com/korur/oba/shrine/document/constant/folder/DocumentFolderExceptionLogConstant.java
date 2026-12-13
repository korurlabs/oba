package com.korur.oba.shrine.document.constant.folder;

/**
 * Purpose:
 * Holds the log messages written when a document folder rule refuses a request.
 *
 * Bigger picture:
 * One place for the wording keeps the refusal lines of the folder validator consistent, so a log
 * search finds every refused folder lookup. Final with a private constructor, since it only holds
 * constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
 */
public final class DocumentFolderExceptionLogConstant {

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
    private DocumentFolderExceptionLogConstant() {
    }

    // Logged when the organization has no folder with the id, missing or of another organization;
    // carries the folder id and the organization id.
    public static final String FOLDER_NOT_FOUND = "Document folder {} of organization {} not found";

    // Logged when a sibling already has the name, case ignored; carries the parent id (null at the
    // root) and the organization id, never the name.
    public static final String FOLDER_NAME_TAKEN = "Document folder name taken under parent {} of organization {}";

    // Logged when a folder would move into itself or one of its own subfolders; carries the folder
    // id, the refused parent id and the organization id.
    public static final String FOLDER_MOVE_INTO_OWN_SUBTREE =
            "Document folder {} can not move under {} of organization {}: its own subtree";

    // Logged when a delete meets a folder that still holds folders or documents; carries the
    // folder id and the organization id.
    public static final String FOLDER_NOT_EMPTY = "Document folder {} of organization {} is not empty";
}
