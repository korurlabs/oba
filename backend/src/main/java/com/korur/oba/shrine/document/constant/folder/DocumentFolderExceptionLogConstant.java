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
}
