package com.korur.oba.apps.kazan.compliance.dto.internal;

/**
 * Purpose:
 * Holds one CVE of an app with the versions of the app it affects, as the app vulnerability rule reads it.
 *
 * Bigger picture:
 * Either one exact version or a range with at most one start and one end bound, as NVD gives them; every field
 * null but the CVE id means every version is affected.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param cveId                 the CVE id, such as CVE-2026-17720
 * @param exactVersion          the one affected version, or null for a range
 * @param versionStartIncluding the first affected version, or null
 * @param versionStartExcluding the last version before the affected ones, or null
 * @param versionEndIncluding   the last affected version, or null
 * @param versionEndExcluding   the first version no longer affected, or null
 */
public record ComplianceDeviceAppCveInternal(

        // The CVE id, such as CVE-2026-17720.
        String cveId,

        // The one affected version; null when the CVE gives a range or no version at all.
        String exactVersion,

        // The first affected version; null when the range has no including start.
        String versionStartIncluding,

        // The last version before the affected ones; null when the range has no excluding start.
        String versionStartExcluding,

        // The last affected version; null when the range has no including end.
        String versionEndIncluding,

        // The first version no longer affected, usually the fix; null when the range has no excluding end.
        String versionEndExcluding
) {
}
