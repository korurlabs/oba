package com.korur.oba.shrine.document.constant.service.folder;

/**
 * Purpose:
 * Holds the log messages of the document folder services and the folder mapper.
 *
 * Bigger picture:
 * One place for the wording keeps the start and end lines of each folder operation consistent,
 * so a log search finds them all. Final with a private constructor, since it only holds
 * constants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
 */
public final class DocumentFolderServiceLogConstant {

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
    private DocumentFolderServiceLogConstant() {
    }

    // Logged when the folder list of an organization starts and ends; the end line carries the count.
    public static final String LISTING_FOLDERS = "Listing document folders";
    public static final String FOLDERS_LISTED = "Listed {} document folders";

    // Logged when one folder is read and when it was found; both carry the folder id.
    public static final String READING_FOLDER = "Reading document folder {}";
    public static final String FOLDER_READ = "Read document folder {}";

    // Logged when a folder create starts and ends; both carry the parent id (null at the root),
    // the end line also the new folder id, never the name.
    public static final String CREATING_FOLDER = "Creating document folder under parent {}";
    public static final String FOLDER_CREATED = "Created document folder {} under parent {}";

    // Logged when a folder rename starts and ends; both carry the folder id, never the name.
    public static final String RENAMING_FOLDER = "Renaming document folder {}";
    public static final String FOLDER_RENAMED = "Renamed document folder {}";

    // Logged when a folder move starts and ends; both carry the folder id and the new parent id
    // (null at the root).
    public static final String MOVING_FOLDER = "Moving document folder {} under parent {}";
    public static final String FOLDER_MOVED = "Moved document folder {} under parent {}";

    // Logged when a folder delete starts and ends; both carry the folder id.
    public static final String DELETING_FOLDER = "Deleting document folder {}";
    public static final String FOLDER_DELETED = "Deleted document folder {}";

    // Logged when the mapper starts and ends building the response of one folder; both carry the folder id.
    public static final String MAPPING_FOLDER = "Mapping document folder {}";
    public static final String FOLDER_MAPPED = "Mapped document folder {}";

    // Logged when the mapper starts and ends building folder responses; both carry the count.
    public static final String MAPPING_FOLDERS = "Mapping {} document folders";
    public static final String FOLDERS_MAPPED = "Mapped {} document folders";
}
