package com.korur.oba.apps.kazan.compliance.util;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleKey;

/**
 * Pins the incident key of a device finding: built from the Mac and the rule within the key column, and read back
 * to its rule, also when the serial number was hashed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@DisplayName("The incident key of a device finding")
class ComplianceDeviceFindingKeyUtilUnitTest {

    @Nested
    @DisplayName("Building the incident key")
    class BuildIncidentKey {

        @Test
        @DisplayName("An Apple serial number is named in the key with the rule")
        void appleSerial_isNamedInTheKey() {
            // Act
            String key = ComplianceDeviceFindingKeyUtil.buildIncidentKey("C02XK1ABJG5H", ComplianceDeviceRuleKey.SIP);

            // Assert
            assertThat(key).isEqualTo("ulak-device:C02XK1ABJG5H:SIP");
        }

        @Test
        @DisplayName("A serial too long for the key column is hashed, the same way every time")
        void overlongSerial_isHashedTheSameWayEveryTime() {
            // Arrange: a serial of 64 characters, the longest a device row holds.
            String serialNumber = "S".repeat(64);

            // Act
            String first = ComplianceDeviceFindingKeyUtil.buildIncidentKey(serialNumber, ComplianceDeviceRuleKey.FIREWALL);
            String again = ComplianceDeviceFindingKeyUtil.buildIncidentKey(serialNumber, ComplianceDeviceRuleKey.FIREWALL);

            // Assert: the key fits 64 characters, keeps the rule and is stable.
            assertThat(first).hasSize(64).startsWith("ulak-device:").endsWith(":FIREWALL").doesNotContain(serialNumber);
            assertThat(again).isEqualTo(first);
        }
    }

    @Nested
    @DisplayName("Reading the rule from the incident key")
    class ReadRuleKey {

        @ParameterizedTest(name = "{0}")
        @EnumSource(ComplianceDeviceRuleKey.class)
        @DisplayName("Every rule reads back from a key with a readable or a hashed serial")
        void everyRule_readsBack(ComplianceDeviceRuleKey ruleKey) {
            // Arrange: one key with an Apple serial and one with a hashed overlong serial.
            String readableKey = ComplianceDeviceFindingKeyUtil.buildIncidentKey("C02XK1ABJG5H", ruleKey);
            String hashedKey = ComplianceDeviceFindingKeyUtil.buildIncidentKey("S".repeat(64), ruleKey);

            // Act and Assert: both name the rule they were built for.
            assertThat(ComplianceDeviceFindingKeyUtil.readRuleKey(readableKey)).isEqualTo(ruleKey);
            assertThat(ComplianceDeviceFindingKeyUtil.readRuleKey(hashedKey)).isEqualTo(ruleKey);
        }
    }
}
