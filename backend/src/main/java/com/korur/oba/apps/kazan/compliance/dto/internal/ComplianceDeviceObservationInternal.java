package com.korur.oba.apps.kazan.compliance.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.Set;

// 4. Internal

/**
 * Purpose:
 * Holds what one Mac last reported about itself, as far as the device rules read it.
 *
 * Bigger picture:
 * Filled from the device data of Ulak, read through its query service. A value the Mac never reported is null, and
 * the rule that needs it answers UNKNOWN, so a silent Mac is never counted as compliant.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 * @param fileVaultEnabled            whether FileVault is on, or null when not reported
 * @param firewallEnabled             whether the application firewall is on, or null when not reported
 * @param osVersion                   the macOS version such as 15.2.1, or null when not reported
 * @param installedProfileIdentifiers the identifiers of the installed profiles, or null when not reported
 * @param systemIntegrityProtectionEnabled whether System Integrity Protection is on, or null when not reported
 * @param gatekeeperEnabled           whether Gatekeeper is on, or null when not reported
 * @param lastCheckInAt               when the Mac last checked in, or null when it never did
 * @param fileVaultKeyEscrowed        whether Ulak holds the Mac's current FileVault recovery key
 */
public record ComplianceDeviceObservationInternal(

        // Whether FileVault is on; null when the Mac has not reported it.
        Boolean fileVaultEnabled,

        // Whether the application firewall is on; null when the Mac has not reported it.
        Boolean firewallEnabled,

        // The macOS version the Mac runs; null when it has not reported it.
        String osVersion,

        // The identifiers of the profiles installed on the Mac; null when it has not reported them.
        Set<String> installedProfileIdentifiers,

        // Whether System Integrity Protection is on; null when the Mac has not reported it.
        Boolean systemIntegrityProtectionEnabled,

        // Whether Gatekeeper is on; null when the Mac has not reported it.
        Boolean gatekeeperEnabled,

        // When the Mac last checked in; null when it never did.
        Instant lastCheckInAt,

        // Whether Ulak holds the Mac's current FileVault recovery key; always known, as Ulak keeps the keys itself.
        boolean fileVaultKeyEscrowed
) {
}
