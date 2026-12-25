package com.korur.oba.apps.kazan.compliance.util;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceAppCveInternal;

/**
 * Purpose:
 * Pins how app versions are read and compared, when a CVE affects an installed version, and when a CVE names a
 * version that cannot be read.
 *
 * Bigger picture:
 * A wrong comparison either invents a finding or closes a real one, so every bound and shape is pinned. A
 * pre-release such as 5.0 beta 2 must never read as 5.0, or a Mac still on the pre-release would count as fixed.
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

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"15", "120.0.6099.71", "1.999999999", "1.2.3.4.5.6.7.8.9.10", "6.2.11 (43613)",
                "16.0 (24A335)"})
        @DisplayName("Numbers joined by dots, alone or with a build in brackets, can be read")
        void numbersWithOrWithoutBuild_areReadable(String version) {
            // Arrange: the Mac lists numbers joined by dots, alone or with a build in brackets.

            // Act: the version is checked.
            boolean readable = ComplianceDeviceAppVersionUtil.isReadable(version);

            // Assert: it can be read.
            assertThat(readable).isTrue();
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"5.0 beta 2", "5.0 rc1", "5.0 (beta 2)"})
        @DisplayName("A pre-release note after a space, even in brackets, makes the version unreadable")
        void preReleaseNoteAfterASpace_isNotReadable(String version) {
            // Arrange: the version carries a pre-release note after its numbers.

            // Act: the version is checked.
            boolean readable = ComplianceDeviceAppVersionUtil.isReadable(version);

            // Assert: it cannot be read, so it is never taken for the plain numbers.
            assertThat(readable).isFalse();
        }

        @ParameterizedTest(name = "{0}")
        @NullSource
        @ValueSource(strings = {"", "1.0-beta", "nightly", "1.0 ", "1.1234567890", "1.2.3.4.5.6.7.8.9.10.11"})
        @DisplayName("No version, another shape, a ten-digit number or eleven numbers cannot be read")
        void otherShapes_areNotReadable(String version) {
            // Arrange: the version is missing or in a shape the comparison does not take.

            // Act: the version is checked.
            boolean readable = ComplianceDeviceAppVersionUtil.isReadable(version);

            // Assert: it cannot be read.
            assertThat(readable).isFalse();
        }
    }

    @Nested
    @DisplayName("Comparing two app versions")
    class CompareVersions {

        @ParameterizedTest(name = "{0} against {1} is {2}")
        @CsvSource({"120.0.6099.71, 120.0.6099.9, 1", "120.0.6099.9, 120.0.6099.71, -1", "1.02, 1.2, 0"})
        @DisplayName("Numbers compare as numbers, so 120.0.6099.71 is above 120.0.6099.9")
        void numbers_compareAsNumbers(String version, String otherVersion, int expectedOrder) {
            // Arrange: two readable versions.

            // Act: the versions are compared.
            Integer order = ComplianceDeviceAppVersionUtil.compareVersions(version, otherVersion);

            // Assert: the order follows the numbers, not the text.
            assertThat(order).isEqualTo(expectedOrder);
        }

        @ParameterizedTest(name = "{0} against {1} is {2}")
        @CsvSource({"1.2, 1.2.0, 0", "1.2.0.1, 1.2, 1"})
        @DisplayName("A missing number counts as zero, so 1.2 equals 1.2.0")
        void missingNumber_countsAsZero(String version, String otherVersion, int expectedOrder) {
            // Arrange: two versions with a different count of numbers.

            // Act: the versions are compared.
            Integer order = ComplianceDeviceAppVersionUtil.compareVersions(version, otherVersion);

            // Assert: the shorter one is read with zeros at the end.
            assertThat(order).isEqualTo(expectedOrder);
        }

        @Test
        @DisplayName("The build in brackets is left out of the comparison")
        void build_isLeftOut() {
            // Arrange: Zoom lists its build after the version.
            String installedVersion = "6.2.11 (43613)";

            // Act: it is compared with the plain version.
            Integer order = ComplianceDeviceAppVersionUtil.compareVersions(installedVersion, "6.2.11");

            // Assert: the versions are equal.
            assertThat(order).isZero();
        }

        @ParameterizedTest(name = "{0} against {1}")
        @CsvSource({"1.0-beta, 1.0", "1.0, 1.0-beta", "5.0 beta 2, 5.0", ", 1.0"})
        @DisplayName("A version that cannot be read on either side gives no comparison")
        void unreadableVersion_givesNoComparison(String version, String otherVersion) {
            // Arrange: one of the two versions is missing or cannot be read.

            // Act: the versions are compared.
            Integer order = ComplianceDeviceAppVersionUtil.compareVersions(version, otherVersion);

            // Assert: there is no comparison.
            assertThat(order).isNull();
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"1.1234567890", "1.2.3.4.5.6.7.8.9.10.11"})
        @DisplayName("A ten-digit number or eleven numbers give no comparison instead of failing")
        void overlongVersion_givesNoComparison(String version) {
            // Arrange: the version is longer than the shape allows, so a number could overflow when read.

            // Act: it is compared with a version.
            Integer order = ComplianceDeviceAppVersionUtil.compareVersions(version, "1.0");

            // Assert: there is no comparison, and nothing was thrown.
            assertThat(order).isNull();
        }
    }

    @Nested
    @DisplayName("Telling whether a CVE affects an installed version")
    class IsAffected {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"3.0", "nightly", "5.0 beta 2"})
        @DisplayName("A CVE without any version affects every version, even one that cannot be read")
        void cveWithoutVersions_affectsEveryVersion(String installedVersion) {
            // Arrange: the CVE names no version.
            ComplianceDeviceAppCveInternal cve = new ComplianceDeviceAppCveInternal("CVE-2026-0001", null, null,
                    null, null, null);

            // Act: the installed version is checked against it.
            boolean affected = ComplianceDeviceAppVersionUtil.isAffected(installedVersion, cve);

            // Assert: the version is affected.
            assertThat(affected).isTrue();
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"3.4.1", "3.4.1.0"})
        @DisplayName("An exact version affects an equal version")
        void exactVersion_affectsAnEqualVersion(String installedVersion) {
            // Arrange: the CVE affects only 3.4.1.
            ComplianceDeviceAppCveInternal cve = new ComplianceDeviceAppCveInternal("CVE-2026-0002", "3.4.1", null,
                    null, null, null);

            // Act: the installed version is checked against it.
            boolean affected = ComplianceDeviceAppVersionUtil.isAffected(installedVersion, cve);

            // Assert: the version is affected.
            assertThat(affected).isTrue();
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"3.4.0", "3.4.2"})
        @DisplayName("An exact version does not affect any other version")
        void exactVersion_sparesOtherVersions(String installedVersion) {
            // Arrange: the CVE affects only 3.4.1.
            ComplianceDeviceAppCveInternal cve = new ComplianceDeviceAppCveInternal("CVE-2026-0003", "3.4.1", null,
                    null, null, null);

            // Act: the installed version is checked against it.
            boolean affected = ComplianceDeviceAppVersionUtil.isAffected(installedVersion, cve);

            // Assert: the version is not affected.
            assertThat(affected).isFalse();
        }

        @ParameterizedTest(name = "{0} affected: {1}")
        @CsvSource({"2.0, true", "2.5, true", "1.9.9, false", "2.5.1, false"})
        @DisplayName("Including bounds take in the bound itself and nothing beyond it")
        void includingBounds_takeInTheBound(String installedVersion, boolean expectedAffected) {
            // Arrange: the CVE affects 2.0 up to and including 2.5.
            ComplianceDeviceAppCveInternal cve = new ComplianceDeviceAppCveInternal("CVE-2026-0004", null, "2.0",
                    null, "2.5", null);

            // Act: the installed version is checked against it.
            boolean affected = ComplianceDeviceAppVersionUtil.isAffected(installedVersion, cve);

            // Assert: only a version from 2.0 through 2.5 is affected.
            assertThat(affected).isEqualTo(expectedAffected);
        }

        @ParameterizedTest(name = "{0} affected: {1}")
        @CsvSource({"4.0, false", "4.0.1, true", "4.7.9, true", "4.8, false"})
        @DisplayName("Excluding bounds leave out the bound itself")
        void excludingBounds_leaveOutTheBound(String installedVersion, boolean expectedAffected) {
            // Arrange: the CVE affects versions above 4.0 and below 4.8.
            ComplianceDeviceAppCveInternal cve = new ComplianceDeviceAppCveInternal("CVE-2026-0005", null, null,
                    "4.0", null, "4.8");

            // Act: the installed version is checked against it.
            boolean affected = ComplianceDeviceAppVersionUtil.isAffected(installedVersion, cve);

            // Assert: only a version strictly between the bounds is affected.
            assertThat(affected).isEqualTo(expectedAffected);
        }

        @ParameterizedTest(name = "{1} against {0}")
        @MethodSource("com.korur.oba.apps.kazan.compliance.util.ComplianceDeviceAppVersionUtilUnitTest#cvesWithOneUnreadableVersion")
        @DisplayName("A version the CVE names that cannot be read affects nothing")
        void unreadableBound_affectsNothing(ComplianceDeviceAppCveInternal cve, String installedVersion) {
            // Arrange: the CVE names one version that cannot be read; read as 5.0, it would affect the installed one.

            // Act: the installed version is checked against it.
            boolean affected = ComplianceDeviceAppVersionUtil.isAffected(installedVersion, cve);

            // Assert: the version is not affected, so no finding is invented.
            assertThat(affected).isFalse();
        }

        @ParameterizedTest(name = "{1} against {0}")
        @MethodSource("com.korur.oba.apps.kazan.compliance.util.ComplianceDeviceAppVersionUtilUnitTest#cvesWithReadableVersions")
        @DisplayName("An installed version that cannot be read is not affected by an exact version or a range")
        void unreadableInstalledVersion_isNotAffectedByVersionedCves(ComplianceDeviceAppCveInternal cve,
                                                                      String installedVersion) {
            // Arrange: the CVE names readable versions; the installed version cannot be read.

            // Act: the installed version is checked against it.
            boolean affected = ComplianceDeviceAppVersionUtil.isAffected(installedVersion, cve);

            // Assert: the version is not affected; isReadable reports it, so the rule leaves the app unjudged.
            assertThat(affected).isFalse();
        }
    }

    @Nested
    @DisplayName("Telling whether a CVE names a version that cannot be read")
    class HasUnreadableBound {

        @ParameterizedTest(name = "{0}")
        @MethodSource("com.korur.oba.apps.kazan.compliance.util.ComplianceDeviceAppVersionUtilUnitTest#cvesWithOneUnreadableVersion")
        @DisplayName("A CVE with an exact version or any bound that cannot be read is reported")
        void unreadableVersionInAnyField_isReported(ComplianceDeviceAppCveInternal cve, String installedVersion) {
            // Arrange: the CVE names one version that cannot be read; the installed version plays no part here.

            // Act: the CVE is checked.
            boolean unreadable = ComplianceDeviceAppVersionUtil.hasUnreadableBound(cve);

            // Assert: it is reported.
            assertThat(unreadable).isTrue();
        }

        @Test
        @DisplayName("A CVE whose versions can all be read is not reported")
        void readableVersions_areNotReported() {
            // Arrange: the CVE affects 4.0 up to the fix in 5.0.
            ComplianceDeviceAppCveInternal cve = new ComplianceDeviceAppCveInternal("CVE-2026-0006", null, "4.0",
                    null, null, "5.0");

            // Act: the CVE is checked.
            boolean unreadable = ComplianceDeviceAppVersionUtil.hasUnreadableBound(cve);

            // Assert: it is not reported.
            assertThat(unreadable).isFalse();
        }

        @Test
        @DisplayName("A CVE without any version is not reported")
        void cveWithoutVersions_isNotReported() {
            // Arrange: the CVE names no version.
            ComplianceDeviceAppCveInternal cve = new ComplianceDeviceAppCveInternal("CVE-2026-0007", null, null,
                    null, null, null);

            // Act: the CVE is checked.
            boolean unreadable = ComplianceDeviceAppVersionUtil.hasUnreadableBound(cve);

            // Assert: it is not reported.
            assertThat(unreadable).isFalse();
        }
    }

    /**
     * Each version field of a CVE in turn holds a version that cannot be read, with an installed version that the
     * CVE would affect if the unreadable value were read as 5.0.
     */
    static List<Arguments> cvesWithOneUnreadableVersion() {
        return List.of(
                Arguments.of(new ComplianceDeviceAppCveInternal("CVE-2026-0010", "5.0-rc1", null, null, null, null),
                        "5.0"),
                Arguments.of(new ComplianceDeviceAppCveInternal("CVE-2026-0011", null, "5.0-rc1", null, null, null),
                        "6.0"),
                Arguments.of(new ComplianceDeviceAppCveInternal("CVE-2026-0012", null, null, "5.0-rc1", null, null),
                        "6.0"),
                Arguments.of(new ComplianceDeviceAppCveInternal("CVE-2026-0013", null, null, null, "5.0-rc1", null),
                        "4.0"),
                Arguments.of(new ComplianceDeviceAppCveInternal("CVE-2026-0014", null, null, null, null, "5.0-rc1"),
                        "4.0"),
                Arguments.of(new ComplianceDeviceAppCveInternal("CVE-2026-0015", null, null, null, null,
                        "5.0 beta 2"), "4.0"));
    }

    /**
     * CVEs with an exact version or a range, each with an installed version that cannot be read but whose numbers
     * the CVE would affect.
     */
    static List<Arguments> cvesWithReadableVersions() {
        return List.of(
                Arguments.of(new ComplianceDeviceAppCveInternal("CVE-2026-0020", "5.0", null, null, null, null),
                        "5.0 beta 2"),
                Arguments.of(new ComplianceDeviceAppCveInternal("CVE-2026-0021", "5.0", null, null, null, null),
                        "5.0-beta"),
                Arguments.of(new ComplianceDeviceAppCveInternal("CVE-2026-0022", null, "4.0", null, null, "5.1"),
                        "5.0 beta 2"),
                Arguments.of(new ComplianceDeviceAppCveInternal("CVE-2026-0023", null, "4.0", null, null, "5.1"),
                        "5.0-beta"));
    }
}
