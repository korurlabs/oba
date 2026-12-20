package com.korur.oba.connect.nvd.dto;

// 3. Java SDK
import java.time.Instant;
import java.util.List;

/**
 * One CVE read from NVD for one application, with the versions of that application it affects.
 *
 * @param cveId            the CVE id, such as CVE-2026-17720
 * @param publishedAt      when NVD published it
 * @param lastModifiedAt   when NVD last changed it
 * @param vulnStatus       NVD's analysis status
 * @param cvss             the CVSS base score, or null when NVD gives none
 * @param description      the English description, already cut to its stored length, or null
 * @param affectedVersions the versions of the application it affects, each once
 */
public record NvdCveEntry(String cveId, Instant publishedAt, Instant lastModifiedAt, String vulnStatus,
                          NvdCvssScore cvss, String description, List<NvdAffectedVersion> affectedVersions) {
}
