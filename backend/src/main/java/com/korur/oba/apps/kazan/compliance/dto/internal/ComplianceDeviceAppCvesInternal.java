package com.korur.oba.apps.kazan.compliance.dto.internal;

// 3. Java SDK
import java.util.List;

/**
 * Purpose:
 * Holds every CVE the feed lists for one app (one bundle id) and whether that list can be trusted.
 *
 * Bigger picture:
 * An app the feed files under several names (Zoom has three) gets the CVEs of all of them, and counts as current
 * only when the import of every name reached the present and stored a window that ended at most
 * {@link com.korur.oba.apps.kazan.compliance.constant.ComplianceDeviceRuleConstant#APP_CVES_MAX_AGE} before the
 * check. Otherwise its list may be partial or miss NVD's newer changes, and a Mac with the app is not called safe.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param current whether the app's CVE list is complete and recent enough to judge, under every name it files
 *                the app under
 * @param cves    the CVEs with the versions each affects; possibly partial or old while not current
 */
public record ComplianceDeviceAppCvesInternal(boolean current, List<ComplianceDeviceAppCveInternal> cves) {
}
