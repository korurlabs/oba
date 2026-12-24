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
public record ComplianceDeviceAppCveInternal(String cveId, String exactVersion, String versionStartIncluding,
                                             String versionStartExcluding, String versionEndIncluding,
                                             String versionEndExcluding) {
}
