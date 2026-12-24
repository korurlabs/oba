package com.korur.oba.connect.nvd.dto;

// 3. Java SDK
import java.util.List;

/**
 * Purpose:
 * One application of the feed (one CPE) with every CVE NVD lists for it.
 *
 * Bigger picture:
 * An application whose CVEs were never imported has an empty list that says nothing, so it is marked not
 * imported and a reader does not count it as free of CVEs. One bundle id can have several CPEs (Zoom has three),
 * each its own entry.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param bundleId the bundle id a Mac reports for the application, such as com.google.Chrome
 * @param imported whether the application's CVEs were imported at least once
 * @param cves     the CVEs with the versions each affects; empty while not imported
 */
public record NvdApplicationCvesEntry(String bundleId, boolean imported, List<NvdApplicationCveEntry> cves) {
}
