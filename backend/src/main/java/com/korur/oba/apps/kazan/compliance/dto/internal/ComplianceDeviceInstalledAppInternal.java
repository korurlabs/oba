package com.korur.oba.apps.kazan.compliance.dto.internal;

/**
 * Purpose:
 * Holds one app a Mac listed, as the app vulnerability rule reads it.
 *
 * Bigger picture:
 * Only apps the CVE feed covers are read, so the bundle id always names one of them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param bundleId the app's bundle id, such as com.google.Chrome
 * @param version  the version the Mac listed, or null when it listed none
 */
public record ComplianceDeviceInstalledAppInternal(String bundleId, String version) {
}
