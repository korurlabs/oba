package com.korur.oba.shrine.document.dto.embedded.importrun;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * Purpose:
 * The report of an import run, stored as jsonb on the run: what the source holds, what the run
 * copied, skipped and failed, and what Otak holds afterwards.
 *
 * Bigger picture:
 * The mirror is complete when failed is 0 and matches is true: the Otak file count and total bytes
 * equal the source's. failures holds the first 200 failed files only.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-16
 * @updated 2026-12-16
 */
public record DocumentImportReport(
        int folderCount,
        int fileCount,
        long totalBytes,
        int copied,
        int skipped,
        int failed,
        List<DocumentImportFailure> failures,
        int otakFileCount,
        long otakTotalBytes,
        boolean matches
) {
}
