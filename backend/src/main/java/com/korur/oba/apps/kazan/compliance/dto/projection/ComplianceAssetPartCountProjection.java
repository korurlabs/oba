package com.korur.oba.apps.kazan.compliance.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Projection of the parts of one asset: how many LINKED finds are part of it and how many of them are missing.
 *
 * Bigger picture:
 * Read for a whole page of assets in one grouped query, so an asset row shows its part counts without a query per
 * row. An asset without parts has no row.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public interface ComplianceAssetPartCountProjection {

    /**
     * Purpose:
     * Returns the asset the parts belong to.
     *
     * Bigger picture:
     * Keys the counts by asset when the rows of a page are built.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @return the asset ID
     */
    UUID getAssetId();

    /**
     * Purpose:
     * Returns how many finds are part of the asset.
     *
     * Bigger picture:
     * Shown on the row, so a reviewer sees what an asset groups, such as 15 repositories.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @return the number of parts
     */
    long getPartCount();

    /**
     * Purpose:
     * Returns how many of those parts the last complete sync of their source no longer returned.
     *
     * Bigger picture:
     * Flags an asset whose parts are disappearing at the provider, even while the asset itself is hand-made.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @return the number of missing parts
     */
    long getMissingPartCount();
}
