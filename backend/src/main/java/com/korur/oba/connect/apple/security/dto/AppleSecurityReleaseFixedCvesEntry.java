package com.korur.oba.connect.apple.security.dto;

// 3. Java SDK
import java.util.List;

/**
 * Purpose:
 * One macOS security release with the CVEs it fixes, as other domains read it.
 *
 * Bigger picture:
 * A Mac below the release, on the same major version, still carries every CVE in the list. The list counts only
 * once the release's security notes were read: Apple links the notes some days after a release ships, so a release
 * without a notes link, or with notes not read yet, has {@link #notesRead} false, and a reader must not take its
 * empty list as "fixes none".
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param productVersion the version a Mac reports once updated, such as 26.7.4
 * @param notesRead      true once the release's security notes were read; only then does {@link #cveIds} list
 *                       every CVE
 * @param cveIds         the CVEs the release fixes, sorted; empty while the notes are not read
 */
public record AppleSecurityReleaseFixedCvesEntry(String productVersion, boolean notesRead, List<String> cveIds) {
}
