package com.korur.oba.shrine.document.constant.service.folder;

/**
 * Log message constants for document folder service and mapper operations.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class DocumentFolderServiceLogConstant {

    private DocumentFolderServiceLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String LISTING_FOLDERS = "Listing document folders";
    public static final String FOLDERS_LISTED = "Listed {} document folders";
    public static final String READING_FOLDER = "Reading document folder {}";
    public static final String FOLDER_READ = "Read document folder {}";
    public static final String CREATING_FOLDER = "Creating document folder under parent {}";
    public static final String FOLDER_CREATED = "Created document folder {} under parent {}";
    public static final String RENAMING_FOLDER = "Renaming document folder {}";
    public static final String FOLDER_RENAMED = "Renamed document folder {}";
    public static final String MOVING_FOLDER = "Moving document folder {} under parent {}";
    public static final String FOLDER_MOVED = "Moved document folder {} under parent {}";
    public static final String DELETING_FOLDER = "Deleting document folder {}";
    public static final String FOLDER_DELETED = "Deleted document folder {}";
    public static final String MAPPING_FOLDER = "Mapping document folder {}";
    public static final String FOLDER_MAPPED = "Mapped document folder {}";
    public static final String MAPPING_FOLDERS = "Mapping {} document folders";
    public static final String FOLDERS_MAPPED = "Mapped {} document folders";
}
