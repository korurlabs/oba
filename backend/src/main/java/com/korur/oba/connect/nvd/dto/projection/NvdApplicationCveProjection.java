package com.korur.oba.connect.nvd.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Projection of one affected version of an application with the id of the CVE that affects it.
 *
 * Bigger picture:
 * Read for every application in one joined query, so the device check gets each CVE id and its versions without
 * loading the CVE rows and their descriptions. A version field is null when NVD gives no such bound; every field
 * null means every version.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public interface NvdApplicationCveProjection {

    /**
     * Purpose:
     * Returns the application (one CPE) the versions belong to.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @return the id of the {@link com.korur.oba.connect.nvd.entity.NvdCpeProduct}
     */
    UUID getProductId();

    /**
     * Purpose:
     * Returns the CVE that affects the versions, such as CVE-2026-17720.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @return the CVE id
     */
    String getCveId();

    /**
     * Purpose:
     * Returns the one affected version, or null for a range.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @return the exact version
     */
    String getExactVersion();

    /**
     * Purpose:
     * Returns the first affected version of the range, or null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @return the including start bound
     */
    String getVersionStartIncluding();

    /**
     * Purpose:
     * Returns the last version before the affected ones, or null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @return the excluding start bound
     */
    String getVersionStartExcluding();

    /**
     * Purpose:
     * Returns the last affected version of the range, or null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @return the including end bound
     */
    String getVersionEndIncluding();

    /**
     * Purpose:
     * Returns the first version no longer affected, usually the version that fixes the CVE, or null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @return the excluding end bound
     */
    String getVersionEndExcluding();
}
