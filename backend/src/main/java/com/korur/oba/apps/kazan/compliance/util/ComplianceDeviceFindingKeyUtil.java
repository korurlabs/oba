package com.korur.oba.apps.kazan.compliance.util;

// 2. Third-party
import org.apache.commons.codec.digest.DigestUtils;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.ComplianceDeviceFindingConstant.*;

import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleKey;

/**
 * Purpose:
 * Builds and reads the incident key ulak-device:{serial}:{rule} of a Mac failing a device rule.
 *
 * Bigger picture:
 * The reporter opens a finding's ticket under this key and the device page finds it again by rebuilding the key for
 * each rule of the Mac, so both must build it the same way. A serial too long for the key column is replaced by the
 * start of its SHA-256, so the key stays the same for the same Mac and one open ticket per rule and Mac still holds.
 * Real Apple serials are 10 to 12 characters and keep the readable key.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class ComplianceDeviceFindingKeyUtil {

    private ComplianceDeviceFindingKeyUtil() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Purpose:
     * Builds the incident key of a Mac failing one device rule.
     *
     * Bigger picture:
     * The reporter opens the ticket under this key and the device page rebuilds it to find the ticket again, so the
     * same Mac and rule always give the same key.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param serialNumber the serial number of the Mac
     * @param ruleKey      the rule the Mac fails
     * @return the incident key, at most 64 characters
     */
    public static String buildIncidentKey(String serialNumber, ComplianceDeviceRuleKey ruleKey) {
        // The rule ends the key, so a finding's rule can be read back from its ticket.
        String ruleSuffix = INCIDENT_KEY_SEPARATOR + ruleKey.name();
        // The Mac is named by its serial number, or by the start of its hash when the key would not fit the column.
        String macPart = selectMacPart(serialNumber, ruleSuffix);
        return INCIDENT_KEY_PREFIX + macPart + ruleSuffix;
    }

    /**
     * Purpose:
     * Reads the rule of a device finding from its incident key, the part after the last separator.
     *
     * Bigger picture:
     * The rule ends the key whether the serial number is readable or hashed, so a finding's rule is known from its
     * ticket alone.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param incidentKey an incident key built by {@link #buildIncidentKey}
     * @return the rule the Mac fails
     * @throws IllegalArgumentException when the key does not end in a rule key
     */
    public static ComplianceDeviceRuleKey readRuleKey(String incidentKey) {
        // A rule key holds no separator, so the rule is everything after the last one.
        String ruleName = incidentKey.substring(incidentKey.lastIndexOf(INCIDENT_KEY_SEPARATOR) + 1);
        // Turn the name back into the rule.
        return ComplianceDeviceRuleKey.valueOf(ruleName);
    }

    /**
     * Purpose:
     * Picks how the key names the Mac: its serial number when the key fits the column, else the start of the
     * serial's SHA-256, as long as the column leaves room for.
     *
     * Bigger picture:
     * Real Apple serials fit and stay readable; a longer one is hashed the same way every time, so one open ticket
     * per rule and Mac still holds.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param serialNumber the serial number of the Mac
     * @param ruleSuffix   the separator and rule that end the key
     * @return the part of the key that names the Mac
     */
    private static String selectMacPart(String serialNumber, String ruleSuffix) {
        int roomForTheMac = INCIDENT_KEY_MAX_LENGTH - INCIDENT_KEY_PREFIX.length() - ruleSuffix.length();
        // A serial that fits names the Mac readably.
        if (serialNumber.length() <= roomForTheMac) {
            return serialNumber;
        }
        return DigestUtils.sha256Hex(serialNumber).substring(0, roomForTheMac);
    }
}
