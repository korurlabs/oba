package com.korur.oba.shrine.device.enums;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party

// 3. Java SDK

// 4. Internal

/**
 * Purpose:
 * Pins how the validity a Mac reports in a status item is read.
 *
 * Bigger picture:
 * Apple sends the validity as a lower-case string and may add values later, so a value Ulak does not know,
 * or no value at all, must read as UNKNOWN instead of failing the report.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@DisplayName("Declaration validity a Mac reports")
class DeviceDeclarationValidityUnitTest {

    @Nested
    @DisplayName("Reading the validity a Mac reports")
    class FromReportedValue {

        @Test
        @DisplayName("valid reads as VALID")
        void valid_readsAsValid() {
            // Act and Assert: the value Apple sends for an accepted declaration is VALID.
            assertThat(DeviceDeclarationValidity.fromReportedValue("valid")).isEqualTo(DeviceDeclarationValidity.VALID);
        }

        @Test
        @DisplayName("invalid reads as INVALID")
        void invalid_readsAsInvalid() {
            // Act and Assert: the value Apple sends for a rejected declaration is INVALID.
            assertThat(DeviceDeclarationValidity.fromReportedValue("invalid"))
                    .isEqualTo(DeviceDeclarationValidity.INVALID);
        }

        @Test
        @DisplayName("unknown reads as UNKNOWN")
        void unknown_readsAsUnknown() {
            // Act and Assert: the value Apple sends for an undecided declaration is UNKNOWN.
            assertThat(DeviceDeclarationValidity.fromReportedValue("unknown"))
                    .isEqualTo(DeviceDeclarationValidity.UNKNOWN);
        }

        @Test
        @DisplayName("A value Ulak does not know reads as UNKNOWN")
        void unrecognisedValue_readsAsUnknown() {
            // Act and Assert: a value Apple may add later, and a constant name in the wrong case, are UNKNOWN.
            assertThat(DeviceDeclarationValidity.fromReportedValue("pending"))
                    .isEqualTo(DeviceDeclarationValidity.UNKNOWN);
            assertThat(DeviceDeclarationValidity.fromReportedValue("VALID"))
                    .isEqualTo(DeviceDeclarationValidity.UNKNOWN);
        }

        @Test
        @DisplayName("No value reads as UNKNOWN")
        void missingValue_readsAsUnknown() {
            // Act and Assert: a status item without the valid key is UNKNOWN.
            assertThat(DeviceDeclarationValidity.fromReportedValue(null)).isEqualTo(DeviceDeclarationValidity.UNKNOWN);
        }
    }
}
