package com.korur.oba.shrine.document.dto.projection.folder;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Projection of how many documents are filed directly in one folder.
 *
 * Bigger picture:
 * Read for the whole library in one grouped query, so each folder row shows its document count
 * without a query per folder. A folder without documents has no row.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
 */
public interface DocumentFolderCountProjection {

    /**
     * Purpose:
     * Returns the folder the documents are filed in.
     *
     * Bigger picture:
     * Keys the counts by folder when the folder responses are built.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @return the folder ID
     */
    UUID getFolderId();

    /**
     * Purpose:
     * Returns how many documents are filed directly in the folder, subfolders not counted.
     *
     * Bigger picture:
     * Shown on the folder row, so a reader sees how full a folder is before opening it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-11
     * @updated 2026-12-11
     * @return the number of documents
     */
    long getDocumentCount();
}
