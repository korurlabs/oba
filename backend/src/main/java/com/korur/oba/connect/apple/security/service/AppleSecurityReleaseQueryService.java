package com.korur.oba.connect.apple.security.service;

// 3. Java SDK
import java.util.List;
import java.util.Set;

// 4. Internal
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseEntry;
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseFixedCvesEntry;

/**
 * Purpose:
 * Read side of Apple's macOS security releases.
 *
 * Bigger picture:
 * The compliance device rules judge a Mac by every release of its own major version, because the oldest release it
 * misses starts its update window; other domains read the releases only through this service.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-24
 */
public interface AppleSecurityReleaseQueryService {

    /**
     * Purpose:
     * Lists every stored security release of the given macOS major versions.
     *
     * Bigger picture:
     * Every release is given, not only the latest, so a Mac that skipped several releases is judged from the oldest
     * one it misses. A major version with no stored release gives none, and the caller treats it as unknown.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param majorVersions the major versions, such as 15 and 26; empty gives no release
     * @return the releases of those major versions, in no particular order
     */
    List<AppleSecurityReleaseEntry> listReleasesOfMajorVersions(Set<Integer> majorVersions);

    /**
     * Purpose:
     * Lists every stored security release of the given macOS major versions with the CVEs it fixes.
     *
     * Bigger picture:
     * A Mac below a release still carries the CVEs that release fixes, so the device rules list them on the Mac's
     * finding. A release whose notes are not read yet (no notes link, or notes not read by the import) has
     * {@link AppleSecurityReleaseFixedCvesEntry#notesRead} false and an empty list, and the caller must not count it
     * as fixing none.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param majorVersions the major versions, such as 15 and 26; empty gives no release
     * @return the releases of those major versions with their CVEs, in no particular order
     */
    List<AppleSecurityReleaseFixedCvesEntry> listFixedCvesOfMajorVersions(Set<Integer> majorVersions);
}
