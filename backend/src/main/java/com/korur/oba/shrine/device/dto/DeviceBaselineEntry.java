package com.korur.oba.shrine.device.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Purpose:
 * Carries an organization's effective device baseline to other domains: the row it set, or the defaults.
 *
 * Bigger picture:
 * Kazan's device rules take their parameters from it, so they never hold a fixed value of their own.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @param fileVaultRequired     whether the Macs must enforce FileVault
 * @param firewallEnabled       whether the Macs must enforce the application firewall
 * @param screenLockSeconds     idle seconds before the screen locks
 * @param minimumPasswordLength the shortest local password
 * @param updateDeadlineDays    days a Mac may stay behind a new security release
 * @param minimumMacosVersion   the lowest macOS version accepted
 * @param defaults              true when the organization has not set its own baseline
 */
public record DeviceBaselineEntry(boolean fileVaultRequired, boolean firewallEnabled, int screenLockSeconds,
                                  int minimumPasswordLength, int updateDeadlineDays, String minimumMacosVersion,
                                  boolean defaults) {
}
