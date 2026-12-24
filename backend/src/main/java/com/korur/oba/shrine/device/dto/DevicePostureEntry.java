package com.korur.oba.shrine.device.dto;

// 3. Java SDK
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * Purpose:
 * One enrolled Mac as the device rules of the compliance domain read it: its macOS version, its last check-in and
 * the protection state it last reported.
 *
 * Bigger picture:
 * A value the Mac never reported stays null, so the rule that needs it answers UNKNOWN rather than PASS. Gatekeeper
 * and the installed profile identifiers are null until the Mac's inventory records them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-22
 * @param deviceId                         the Mac's device ID, the name it carries in logs
 * @param serialNumber                     the Mac's serial number, stable for the life of the hardware
 * @param osVersion                        the macOS version such as 15.2.1; null before its first inventory
 * @param lastCheckInAt                    when the Mac last checked in; null when it never did
 * @param fileVaultEnabled                 whether FileVault is on; null when not reported
 * @param firewallEnabled                  whether the application firewall is on; null when not reported
 * @param systemIntegrityProtectionEnabled whether System Integrity Protection is on; null when not reported
 * @param gatekeeperEnabled                whether Gatekeeper is on; null when not reported
 * @param installedProfileIdentifiers      the identifiers of the installed profiles; null when not reported
 * @param fileVaultKeyEscrowed             whether Ulak holds the Mac's current FileVault recovery key
 */
public record DevicePostureEntry(UUID deviceId, String serialNumber, String osVersion, Instant lastCheckInAt,
                                 Boolean fileVaultEnabled, Boolean firewallEnabled,
                                 Boolean systemIntegrityProtectionEnabled, Boolean gatekeeperEnabled,
                                 Set<String> installedProfileIdentifiers, boolean fileVaultKeyEscrowed) {
}
