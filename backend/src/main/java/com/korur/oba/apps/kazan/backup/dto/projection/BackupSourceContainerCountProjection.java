package com.korur.oba.apps.kazan.backup.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Projection of how many containers one storage account source has.
 *
 * Bigger picture:
 * Read for the whole source list in one grouped query, so a row shows its container count without
 * a query per row. A source without containers has no row.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public interface BackupSourceContainerCountProjection {

    /**
     * Purpose:
     * Returns the source the containers belong to.
     *
     * Bigger picture:
     * Keys the counts by source when the rows of the list are built.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @return the source ID
     */
    UUID getSourceId();

    /**
     * Purpose:
     * Returns how many containers the last check found.
     *
     * Bigger picture:
     * Shown on the row, so a reader sees what the vault covers, such as 5 containers.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @return the number of containers
     */
    long getContainerCount();
}
