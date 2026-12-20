package com.korur.oba.connect.nvd.dto;

/**
 * Versions of an application a CVE affects as NVD gives them: one exact version, or a range with at
 * most one start and one end bound; every field null means every version.
 *
 * @param exactVersion          the one affected version, or null for a range
 * @param versionStartIncluding the first affected version
 * @param versionStartExcluding the last version before the affected ones
 * @param versionEndIncluding   the last affected version
 * @param versionEndExcluding   the first version no longer affected
 */
public record NvdAffectedVersion(String exactVersion, String versionStartIncluding, String versionStartExcluding,
                                 String versionEndIncluding, String versionEndExcluding) {
}
