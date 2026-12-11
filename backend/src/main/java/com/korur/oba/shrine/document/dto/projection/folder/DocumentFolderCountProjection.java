package com.korur.oba.shrine.document.dto.projection.folder;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * The number of documents filed directly in one folder.
 */
public interface DocumentFolderCountProjection {

    UUID getFolderId();

    long getDocumentCount();
}
