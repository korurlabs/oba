package com.korur.oba.apps.kazan.compliance.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * Purpose:
 * Holds one Apple security release of macOS and the CVEs it fixes, as the vulnerability rule reads it.
 *
 * Bigger picture:
 * A Mac below the release still carries every CVE in the list. Until the release's notes are read (Apple has not
 * linked them yet, or the import has not read them) the list says nothing, so a Mac that misses only such releases
 * is UNKNOWN instead of counting them as fixing none.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param productVersion the release's macOS version such as 15.2.1
 * @param notesRead      whether the release's security notes were read, so cveIds lists every CVE it fixes
 * @param cveIds         the CVEs the release fixes, sorted; empty while the notes are not read
 */
public record ComplianceDeviceFixedCvesInternal(

        // The release's macOS version, such as 15.2.1.
        String productVersion,

        // Whether the release's notes were read; false while Apple has not linked them or the import has not read them.
        boolean notesRead,

        // The CVEs the release fixes, sorted; empty while the notes are not read.
        List<String> cveIds
) {
}
