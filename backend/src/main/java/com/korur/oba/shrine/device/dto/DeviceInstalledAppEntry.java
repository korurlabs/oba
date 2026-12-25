package com.korur.oba.shrine.device.dto;

// 3. Java SDK
import java.util.UUID;

/**
 * Purpose:
 * One app a Mac listed in its latest InstalledApplicationList answer, as the compliance domain reads it.
 *
 * Bigger picture:
 * Kazan matches the version against the CVE feed, so only the Mac, the bundle id and the version are carried; the
 * name and read time stay in the device domain.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param deviceId the device ID of the Mac that listed the app
 * @param bundleId Apple's bundle identifier, such as com.google.Chrome
 * @param version  the version shown to users, or the build version; null when the Mac listed neither
 */
public record DeviceInstalledAppEntry(UUID deviceId, String bundleId, String version) {
}
