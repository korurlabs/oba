package com.korur.oba.apps.kazan.compliance.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.LocalDate;

// 4. Internal

/**
 * Purpose:
 * Holds one Apple security release of macOS and the day Apple published it.
 *
 * Bigger picture:
 * The update rule compares a Mac with the releases of its own major version: a Mac on macOS 14 is judged by the
 * macOS 14 releases, not by macOS 15, because Apple keeps patching older majors. The oldest release the Mac misses
 * starts its update window.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-21
 * @param productVersion the release's macOS version such as 15.2.1
 * @param releaseDate    the day Apple published the release
 */
public record ComplianceDeviceSecurityReleaseInternal(

        // The release's macOS version, such as 15.2.1.
        String productVersion,

        // The day Apple published the release.
        LocalDate releaseDate
) {
}
