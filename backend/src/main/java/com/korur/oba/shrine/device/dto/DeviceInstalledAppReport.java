package com.korur.oba.shrine.device.dto;

/**
 * Purpose:
 * One application a Mac listed in its answer to InstalledApplicationList.
 *
 * Bigger picture:
 * The Mac controls every value. An entry without a name is never passed on, so the name is never null;
 * the bundle id and version may be. A value longer than its column drops the entry rather than being cut.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 * @param bundleId the Identifier, such as com.apple.Safari, or null
 * @param name     the Name; never null
 * @param version  the ShortVersion, or the Version when the app has no ShortVersion, or null
 */
public record DeviceInstalledAppReport(String bundleId, String name, String version) {
}
