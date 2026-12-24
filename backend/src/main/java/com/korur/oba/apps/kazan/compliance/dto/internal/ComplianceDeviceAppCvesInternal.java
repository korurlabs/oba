package com.korur.oba.apps.kazan.compliance.dto.internal;

// 3. Java SDK
import java.util.List;

/**
 * Purpose:
 * Holds every CVE the feed lists for one app (one bundle id) and whether that list can be trusted.
 *
 * Bigger picture:
 * An app the feed files under several names (Zoom has three) gets the CVEs of all of them, and counts as imported
 * only when the import of every name reached the present; until then its list may be partial and a Mac with the
 * app is not called safe.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param imported whether the import of the app's CVEs reached the present, under every name it files the app under
 * @param cves     the CVEs with the versions each affects; possibly partial while not imported
 */
public record ComplianceDeviceAppCvesInternal(boolean imported, List<ComplianceDeviceAppCveInternal> cves) {
}
