package com.korur.oba.apps.kazan.compliance.util;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Purpose:
 * Pins how macOS versions are read and compared for the device rules.
 *
 * Bigger picture:
 * A wrong comparison would pass an outdated Mac or fail an updated one, so numbers compare as numbers and a value
 * in an unknown shape is never compared.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
class ComplianceDeviceVersionUtilUnitTest {

    @Nested
    @DisplayName("Comparing two macOS versions")
    class CompareVersions {

        @Test
        @DisplayName("Numbers compare as numbers, so 14.10 is above 14.9")
        void twoDigitMinor_isAboveOneDigitMinor() {
            // Arrange: two versions whose text order differs from their number order.
            String version = "14.10";

            // Act: the versions are compared.
            Integer comparison = ComplianceDeviceVersionUtil.compareVersions(version, "14.9");

            // Assert: 14.10 is above 14.9.
            assertThat(comparison).isPositive();
        }

        @Test
        @DisplayName("A missing number counts as zero, so 15.2 equals 15.2.0")
        void missingPatch_countsAsZero() {
            // Arrange: a version without a patch number.
            String version = "15.2";

            // Act: it is compared with the same version with a zero patch.
            Integer comparison = ComplianceDeviceVersionUtil.compareVersions(version, "15.2.0");

            // Assert: the versions are equal.
            assertThat(comparison).isZero();
        }

        @Test
        @DisplayName("A lower major version is below a higher one whatever the minor numbers")
        void lowerMajor_isBelow() {
            // Arrange: a macOS 14 version with a high minor number.
            String version = "14.7.2";

            // Act: it is compared with a macOS 15 version.
            Integer comparison = ComplianceDeviceVersionUtil.compareVersions(version, "15.0");

            // Assert: the macOS 14 version is below.
            assertThat(comparison).isNegative();
        }

        @Test
        @DisplayName("A value that is not a macOS version cannot be compared")
        void malformedVersion_isNull() {
            // Arrange: a value with a letter in it.
            String version = "15.x";

            // Act: it is compared with a version.
            Integer comparison = ComplianceDeviceVersionUtil.compareVersions(version, "15.2");

            // Assert: there is no comparison.
            assertThat(comparison).isNull();
        }

        @Test
        @DisplayName("A number longer than a macOS version allows cannot be compared, so no parse overflows")
        void overlongNumber_isNull() {
            // Arrange: a version whose minor number would overflow an int.
            String version = "15.99999999999";

            // Act: it is compared with a version.
            Integer comparison = ComplianceDeviceVersionUtil.compareVersions(version, "15.2");

            // Assert: there is no comparison.
            assertThat(comparison).isNull();
        }

        @Test
        @DisplayName("A missing version cannot be compared")
        void missingVersion_isNull() {
            // Arrange: no version.
            String version = null;

            // Act: it is compared with a version.
            Integer comparison = ComplianceDeviceVersionUtil.compareVersions("15.2", version);

            // Assert: there is no comparison.
            assertThat(comparison).isNull();
        }
    }

    @Nested
    @DisplayName("Reading the major number of a macOS version")
    class FindMajorVersion {

        @Test
        @DisplayName("The major number is the first number of the version")
        void wellFormedVersion_givesFirstNumber() {
            // Arrange: a full macOS version.
            String version = "15.2.1";

            // Act: its major number is read.
            Integer major = ComplianceDeviceVersionUtil.findMajorVersion(version);

            // Assert: the major number is 15.
            assertThat(major).isEqualTo(15);
        }

        @Test
        @DisplayName("A value that is not a macOS version has no major number")
        void malformedVersion_isNull() {
            // Arrange: a value that is not numbers and dots.
            String version = "Sequoia";

            // Act: its major number is read.
            Integer major = ComplianceDeviceVersionUtil.findMajorVersion(version);

            // Assert: there is no major number.
            assertThat(major).isNull();
        }
    }
}
