package com.korur.oba.shrine.document.constant.controller.folder;

/**
 * Purpose:
 * Holds the messages the document folder endpoints put in their success responses.
 *
 * Bigger picture:
 * The web app and the oba CLI read these messages, so they stay fixed in one place and the tests
 * check them by constant. Final with a private constructor, since it only holds constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
 */
public final class DocumentFolderControllerResponseConstant {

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
    private DocumentFolderControllerResponseConstant() {
    }

    // Message of a successful folder list response.
    public static final String RESPONSE_FOLDER_LIST_RETRIEVED = "Document folders retrieved successfully";

    // Message of a successful folder create response.
    public static final String RESPONSE_FOLDER_CREATED = "Document folder created successfully";

    // Message of a successful folder rename response.
    public static final String RESPONSE_FOLDER_RENAMED = "Document folder renamed successfully";

    // Message of a successful folder move response.
    public static final String RESPONSE_FOLDER_MOVED = "Document folder moved successfully";
}
