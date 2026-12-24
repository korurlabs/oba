package com.korur.oba.connect.apple.security.dto;

// 3. Java SDK
import java.util.List;

/**
 * Purpose:
 * One macOS security release with the CVEs it fixes, as other domains read it.
 *
 * Bigger picture:
 * A Mac below the release still carries every CVE in the list. While the release's security notes are still to be
 * read, the list says nothing yet, so cvesKnown is false and a reader must not take the empty list as "fixes none".
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param productVersion the version a Mac reports once updated, such as 26.7.4
 * @param cvesKnown      true when the notes were read, or when Apple published no notes for the release
 * @param cveIds         the CVEs the release fixes, sorted; empty while unknown
 */
public record AppleSecurityReleaseFixedCvesEntry(String productVersion, boolean cvesKnown, List<String> cveIds) {
}
