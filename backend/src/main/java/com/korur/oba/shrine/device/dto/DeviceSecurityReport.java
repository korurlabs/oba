package com.korur.oba.shrine.device.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Map;

// 4. Internal

/**
 * Purpose:
 * What a Mac reported in its answer to SecurityInfo: its security state and the recovery key it
 * escrowed.
 *
 * Bigger picture:
 * The fields are scalar values by Apple's field name, a nested field by its dotted path, such as
 * FirewallSettings.FirewallEnabled. Only the allowlisted ones are stored as inventory; the recovery key
 * travels apart because it is stored only by FileVault escrow. The text form leaves the key out, so it
 * never reaches a log line.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 * @param fields         the reported scalar fields by name; never null
 * @param recoveryKeyCms the FDE_PersonalRecoveryKeyCMS value as base64 CMS, or null when the Mac sent none
 */
public record DeviceSecurityReport(Map<String, Object> fields, String recoveryKeyCms) {

    /**
     * Purpose:
     * The report without the recovery key, so logging the record never prints it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return the field names and whether a key was sent
     */
    @Override
    public String toString() {
        boolean recoveryKeySent = recoveryKeyCms != null;
        return "DeviceSecurityReport[fields=" + fields.keySet() + ", recoveryKeySent=" + recoveryKeySent + "]";
    }
}
