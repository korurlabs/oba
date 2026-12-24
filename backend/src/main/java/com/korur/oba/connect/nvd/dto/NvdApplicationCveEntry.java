package com.korur.oba.connect.nvd.dto;

/**
 * Purpose:
 * One CVE of an application with the versions of it the CVE affects, as other domains read the feed.
 *
 * Bigger picture:
 * The device check compares an installed version with these versions; a CVE that affects several ranges of the
 * application gives one entry per range.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param cveId           the CVE id, such as CVE-2026-17720
 * @param affectedVersion the exact version or the range the CVE affects
 */
public record NvdApplicationCveEntry(String cveId, NvdAffectedVersion affectedVersion) {
}
