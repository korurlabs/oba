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
 * A Mac below the release still carries every CVE in the list. While the release's notes are still to be read the
 * list says nothing, so the rule answers UNKNOWN instead of counting the release as fixing none.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param productVersion the release's macOS version such as 15.2.1
 * @param cvesKnown      whether the CVEs the release fixes are known
 * @param cveIds         the CVEs the release fixes, sorted; empty while unknown
 */
public record ComplianceDeviceFixedCvesInternal(

        // The release's macOS version, such as 15.2.1.
        String productVersion,

        // Whether the CVEs the release fixes are known; false while its notes are still to be read.
        boolean cvesKnown,

        // The CVEs the release fixes, sorted; empty while unknown.
        List<String> cveIds
) {
}
