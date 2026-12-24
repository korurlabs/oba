package com.korur.oba.apps.kazan.compliance.util;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceAppCveInternal;

/**
 * Purpose:
 * Pins how app versions are read and compared, when a CVE affects an installed version, and when a CVE names a
 * version that cannot be read.
 *
 * Bigger picture:
 * A wrong comparison either invents a finding or closes a real one, so every bound and shape is pinned.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@DisplayName("Reading and comparing app versions")
class ComplianceDeviceAppVersionUtilUnitTest {

    @Nested
    @DisplayName("Telling whether an app version can be compared")
    class IsReadable {

        @Test
        @DisplayName("A version with a build note after a space can be read")
        void versionWithBuildNote_isReadable() {
            // Act and Assert
            assertThat(ComplianceDeviceAppVersionUtil.isReadable("6.2.11 (43613)")).isTrue();
        }

        @Test
        @DisplayName("A pre-release suffix, a word or no version cannot be read")
        void otherShapes_areNotReadable() {
            // Act and Assert
            assertThat(ComplianceDeviceAppVersionUtil.isReadable("1.0-beta")).isFalse();
            assertThat(ComplianceDeviceAppVersionUtil.isReadable("nightly")).isFalse();
            assertThat(ComplianceDeviceAppVersionUtil.isReadable(null)).isFalse();
        }
    }

    @Nested
    @DisplayName("Comparing two app versions")
    class CompareVersions {

        @Test
        @DisplayName("Numbers compare as numbers, so 120.0.6099.71 is above 120.0.6099.9")
        void multiPartVersions_compareNumerically() {
            // Act and Assert
            assertThat(ComplianceDeviceAppVersionUtil.compareVersions("120.0.6099.71", "120.0.6099.9")).isEqualTo(1);
            assertThat(ComplianceDeviceAppVersionUtil.compareVersions("120.0.6099.9", "120.0.6099.71")).isEqualTo(-1);
        }

        @Test
        @DisplayName("A missing number counts as zero, so 1.2 equals 1.2.0")
        void missingNumber_countsAsZero() {
            // Act and Assert
            assertThat(ComplianceDeviceAppVersionUtil.compareVersions("1.2", "1.2.0")).isZero();
        }

        @Test
        @DisplayName("The build note is left out of the comparison")
        void buildNote_isLeftOut() {
            // Act and Assert
            assertThat(ComplianceDeviceAppVersionUtil.compareVersions("6.2.11 (43613)", "6.2.11")).isZero();
        }

        @Test
        @DisplayName("A version that cannot be read gives no comparison")
        void unreadableVersion_givesNull() {
            // Act and Assert
            assertThat(ComplianceDeviceAppVersionUtil.compareVersions("1.0-beta", "1.0")).isNull();
        }
    }

    @Nested
    @DisplayName("Telling whether a CVE affects an installed version")
    class IsAffected {

        @Test
        @DisplayName("A CVE without any version affects every version, even one that cannot be read")
        void cveWithoutVersions_affectsEveryVersion() {
            // Arrange
            ComplianceDeviceAppCveInternal cve = new ComplianceDeviceAppCveInternal("CVE-2026-0001", null, null,
                    null, null, null);

            // Act and Assert
            assertThat(ComplianceDeviceAppVersionUtil.isAffected("nightly", cve)).isTrue();
        }

        @Test
        @DisplayName("An exact version affects only an equal version")
        void exactVersion_affectsOnlyEqualVersion() {
            // Arrange
            ComplianceDeviceAppCveInternal cve = new ComplianceDeviceAppCveInternal("CVE-2026-0002", "3.4.1", null,
                    null, null, null);

            // Act and Assert
            assertThat(ComplianceDeviceAppVersionUtil.isAffected("3.4.1.0", cve)).isTrue();
            assertThat(ComplianceDeviceAppVersionUtil.isAffected("3.4.2", cve)).isFalse();
        }

        @Test
        @DisplayName("Including bounds take in the bound itself")
        void includingBounds_takeInTheBound() {
            // Arrange: from 2.0 up to and including 2.5.
            ComplianceDeviceAppCveInternal cve = new ComplianceDeviceAppCveInternal("CVE-2026-0003", null, "2.0",
                    null, "2.5", null);

            // Act and Assert
            assertThat(ComplianceDeviceAppVersionUtil.isAffected("2.0", cve)).isTrue();
            assertThat(ComplianceDeviceAppVersionUtil.isAffected("2.5", cve)).isTrue();
            assertThat(ComplianceDeviceAppVersionUtil.isAffected("1.9.9", cve)).isFalse();
            assertThat(ComplianceDeviceAppVersionUtil.isAffected("2.5.1", cve)).isFalse();
        }

        @Test
        @DisplayName("Excluding bounds leave out the bound itself")
        void excludingBounds_leaveOutTheBound() {
            // Arrange: above 4.0 and below 4.8.
            ComplianceDeviceAppCveInternal cve = new ComplianceDeviceAppCveInternal("CVE-2026-0004", null, null,
                    "4.0", null, "4.8");

            // Act and Assert
            assertThat(ComplianceDeviceAppVersionUtil.isAffected("4.0", cve)).isFalse();
            assertThat(ComplianceDeviceAppVersionUtil.isAffected("4.0.1", cve)).isTrue();
            assertThat(ComplianceDeviceAppVersionUtil.isAffected("4.8", cve)).isFalse();
        }

        @Test
        @DisplayName("A bound that cannot be read affects nothing")
        void unreadableBound_affectsNothing() {
            // Arrange: NVD's fix version carries a pre-release suffix.
            ComplianceDeviceAppCveInternal cve = new ComplianceDeviceAppCveInternal("CVE-2026-0005", null, null,
                    null, null, "5.0-rc1");

            // Act and Assert
            assertThat(ComplianceDeviceAppVersionUtil.isAffected("4.0", cve)).isFalse();
        }
    }

    @Nested
    @DisplayName("Telling whether a CVE names a version that cannot be read")
    class HasUnreadableBound {

        @Test
        @DisplayName("A CVE with a bound that cannot be read is reported, one with readable or no bounds is not")
        void unreadableBound_isReported() {
            // Arrange: NVD's fix version carries a pre-release suffix; the others are readable or absent.
            ComplianceDeviceAppCveInternal unreadableCve = new ComplianceDeviceAppCveInternal("CVE-2026-0006", null,
                    "4.0", null, null, "5.0-rc1");
            ComplianceDeviceAppCveInternal readableCve = new ComplianceDeviceAppCveInternal("CVE-2026-0007", null,
                    "4.0", null, null, "5.0");
            ComplianceDeviceAppCveInternal versionlessCve = new ComplianceDeviceAppCveInternal("CVE-2026-0008", null,
                    null, null, null, null);

            // Act and Assert
            assertThat(ComplianceDeviceAppVersionUtil.hasUnreadableBound(unreadableCve)).isTrue();
            assertThat(ComplianceDeviceAppVersionUtil.hasUnreadableBound(readableCve)).isFalse();
            assertThat(ComplianceDeviceAppVersionUtil.hasUnreadableBound(versionlessCve)).isFalse();
        }
    }
}
