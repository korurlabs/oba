package com.korur.oba.shrine.document.enums.importrun;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Purpose:
 * What an import run does: DRY_RUN only counts the source folders, files and bytes, COPY also
 * creates the folders and copies the files.
 *
 * Bigger picture:
 * A dry run lets an administrator size the copy before anything is written.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-16
 * @updated 2026-12-16
 */
public enum DocumentImportMode {
    DRY_RUN,
    COPY
}
