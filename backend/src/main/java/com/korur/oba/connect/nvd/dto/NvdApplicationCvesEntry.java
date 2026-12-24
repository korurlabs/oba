package com.korur.oba.connect.nvd.dto;

// 3. Java SDK
import java.time.Instant;
import java.util.List;

/**
 * Purpose:
 * One application of the feed (one CPE) with every CVE NVD lists for it.
 *
 * Bigger picture:
 * An import reads NVD's changes in windows and stores each page as it goes, so an application whose import has
 * not yet reached the present has a list that can be empty or partial. It is marked not imported and a reader
 * does not count it as free of CVEs. A later import that fails records nothing and leaves the list as it was, so
 * the entry carries the time its list reaches and a reader can refuse one that is too old. One bundle id can have
 * several CPEs (Zoom has three), each its own entry.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param bundleId        the bundle id a Mac reports for the application, such as com.google.Chrome
 * @param imported        whether an earlier import of the application's CVEs read every window up to the time
 *                        its run started; later imports can have failed since, so changes NVD made after the
 *                        last successful import can be missing
 * @param importedThrough the end of the last NVD change window stored for the application, which shows how old
 *                        the list is; null when it was never imported
 * @param cves            the CVEs with the versions each affects, as stored; possibly partial while not imported
 */
public record NvdApplicationCvesEntry(String bundleId, boolean imported, Instant importedThrough,
                                      List<NvdApplicationCveEntry> cves) {
}
