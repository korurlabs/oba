package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.DeviceComplianceObservationInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.DeviceComplianceRuleResultInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.DeviceComplianceSecurityReleaseInternal;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlCategory;
import com.korur.oba.apps.kazan.compliance.enums.DeviceComplianceRuleKey;
import com.korur.oba.apps.kazan.compliance.enums.DeviceComplianceRuleOutcome;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;

/**
 * Purpose:
 * Pins how a Mac is judged on each device rule: FileVault, firewall, the update window and the baseline profiles.
 *
 * Bigger picture:
 * The results become evidence on the device controls, so a wrong PASS would certify an unprotected Mac and a wrong
 * FAIL would open a needless finding.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
class DeviceComplianceRuleUnitTest {

    // The business day the rule is asked on.
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);

    // The update window of the baseline in the tests.
    private static final int UPDATE_DEADLINE_DAYS = 14;

    // The profiles the baseline installs on every Mac in the tests.
    private static final Set<String> BASELINE_PROFILES = Set.of("com.korur.ulak.filevault", "com.korur.ulak.firewall");

    // The rule has no dependencies, so the test builds it directly.
    private final DeviceComplianceRule deviceRule = new DeviceComplianceRule();

    @Nested
    @DisplayName("Checking a Mac against the device rules")
    class CheckDevice {

        @Test
        @DisplayName("A compliant Mac passes every rule, one result per rule in key order")
        void compliantMac_passesEveryRuleInKeyOrder() {
            // Arrange: a Mac with every protection on, on the latest release and with every baseline profile.
            DeviceComplianceObservationInternal observation = aMac(true, true, "15.2.1", BASELINE_PROFILES);

            // Act: the Mac is checked against a release published yesterday.
            List<DeviceComplianceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    aRelease("15.2.1", TODAY.minusDays(1)), TODAY);

            // Assert: every rule passes, in the order of the rule keys.
            assertThat(results).containsExactly(
                    new DeviceComplianceRuleResultInternal(DeviceComplianceRuleKey.FILEVAULT,
                            DeviceComplianceRuleOutcome.PASS),
                    new DeviceComplianceRuleResultInternal(DeviceComplianceRuleKey.FIREWALL,
                            DeviceComplianceRuleOutcome.PASS),
                    new DeviceComplianceRuleResultInternal(DeviceComplianceRuleKey.OS_UPDATE,
                            DeviceComplianceRuleOutcome.PASS),
                    new DeviceComplianceRuleResultInternal(DeviceComplianceRuleKey.BASELINE_PROFILES,
                            DeviceComplianceRuleOutcome.PASS));
        }

        @Test
        @DisplayName("FileVault off fails the FileVault rule")
        void fileVaultOff_failsFileVault() {
            // Arrange: a Mac with FileVault off.
            DeviceComplianceObservationInternal observation = aMac(false, true, "15.2.1", BASELINE_PROFILES);

            // Act: the Mac is checked.
            List<DeviceComplianceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    aRelease("15.2.1", TODAY), TODAY);

            // Assert: the FileVault rule fails.
            assertThat(outcomeOf(results, DeviceComplianceRuleKey.FILEVAULT))
                    .isEqualTo(DeviceComplianceRuleOutcome.FAIL);
        }

        @Test
        @DisplayName("The firewall off fails the firewall rule")
        void firewallOff_failsFirewall() {
            // Arrange: a Mac with the firewall off.
            DeviceComplianceObservationInternal observation = aMac(true, false, "15.2.1", BASELINE_PROFILES);

            // Act: the Mac is checked.
            List<DeviceComplianceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    aRelease("15.2.1", TODAY), TODAY);

            // Assert: the firewall rule fails.
            assertThat(outcomeOf(results, DeviceComplianceRuleKey.FIREWALL))
                    .isEqualTo(DeviceComplianceRuleOutcome.FAIL);
        }

        @Test
        @DisplayName("FileVault and the firewall off fail even when the baseline no longer enforces them")
        void protectionsOffWithWeakenedBaseline_failFileVaultAndFirewall() {
            // Arrange: a Mac with both protections off and a baseline that requires neither.
            DeviceComplianceObservationInternal observation = aMac(false, false, "15.2.1", BASELINE_PROFILES);
            DeviceBaselineEntry weakenedBaseline = new DeviceBaselineEntry(false, false, 300, 12,
                    UPDATE_DEADLINE_DAYS, "14.0", false);

            // Act: the Mac is checked against the weakened baseline.
            List<DeviceComplianceRuleResultInternal> results = deviceRule.checkDevice(observation, weakenedBaseline,
                    BASELINE_PROFILES, aRelease("15.2.1", TODAY), TODAY);

            // Assert: both rules still fail, so a weakened baseline never certifies an unprotected Mac.
            assertThat(outcomeOf(results, DeviceComplianceRuleKey.FILEVAULT))
                    .isEqualTo(DeviceComplianceRuleOutcome.FAIL);
            assertThat(outcomeOf(results, DeviceComplianceRuleKey.FIREWALL))
                    .isEqualTo(DeviceComplianceRuleOutcome.FAIL);
        }

        @Test
        @DisplayName("A Mac that never reported its security state is unknown on FileVault and firewall, never passing")
        void securityNotReported_isUnknown() {
            // Arrange: a Mac that has not answered a security query yet.
            DeviceComplianceObservationInternal observation = aMac(null, null, "15.2.1", BASELINE_PROFILES);

            // Act: the Mac is checked.
            List<DeviceComplianceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    aRelease("15.2.1", TODAY), TODAY);

            // Assert: both protections are unknown.
            assertThat(outcomeOf(results, DeviceComplianceRuleKey.FILEVAULT))
                    .isEqualTo(DeviceComplianceRuleOutcome.UNKNOWN);
            assertThat(outcomeOf(results, DeviceComplianceRuleKey.FIREWALL))
                    .isEqualTo(DeviceComplianceRuleOutcome.UNKNOWN);
        }

        @Test
        @DisplayName("A Mac on a newer patch than the latest listed release is up to date")
        void newerThanRelease_passesUpdate() {
            // Arrange: a Mac on 15.3 while the listed release is 15.2.1, published long ago.
            DeviceComplianceObservationInternal observation = aMac(true, true, "15.3", BASELINE_PROFILES);

            // Act: the Mac is checked.
            List<DeviceComplianceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    aRelease("15.2.1", TODAY.minusDays(90)), TODAY);

            // Assert: the update rule passes.
            assertThat(outcomeOf(results, DeviceComplianceRuleKey.OS_UPDATE))
                    .isEqualTo(DeviceComplianceRuleOutcome.PASS);
        }

        @Test
        @DisplayName("A Mac behind a release published inside the update window still passes")
        void behindInsideWindow_passesUpdate() {
            // Arrange: a Mac on 15.2 while 15.2.1 came out one day before the window ends.
            DeviceComplianceObservationInternal observation = aMac(true, true, "15.2", BASELINE_PROFILES);
            LocalDate releaseDate = TODAY.minusDays(UPDATE_DEADLINE_DAYS - 1);

            // Act: the Mac is checked.
            List<DeviceComplianceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    aRelease("15.2.1", releaseDate), TODAY);

            // Assert: the update rule passes.
            assertThat(outcomeOf(results, DeviceComplianceRuleKey.OS_UPDATE))
                    .isEqualTo(DeviceComplianceRuleOutcome.PASS);
        }

        @Test
        @DisplayName("A Mac still behind on the day the update window ends fails")
        void behindWhenWindowEnds_failsUpdate() {
            // Arrange: a Mac on 15.2 while 15.2.1 came out exactly the window's days ago.
            DeviceComplianceObservationInternal observation = aMac(true, true, "15.2", BASELINE_PROFILES);
            LocalDate releaseDate = TODAY.minusDays(UPDATE_DEADLINE_DAYS);

            // Act: the Mac is checked.
            List<DeviceComplianceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    aRelease("15.2.1", releaseDate), TODAY);

            // Assert: the update rule fails.
            assertThat(outcomeOf(results, DeviceComplianceRuleKey.OS_UPDATE))
                    .isEqualTo(DeviceComplianceRuleOutcome.FAIL);
        }

        @Test
        @DisplayName("A release of another major version cannot judge the Mac")
        void releaseOfOtherMajor_isUnknownUpdate() {
            // Arrange: a Mac on macOS 14 compared with a macOS 15 release.
            DeviceComplianceObservationInternal observation = aMac(true, true, "14.7", BASELINE_PROFILES);

            // Act: the Mac is checked.
            List<DeviceComplianceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    aRelease("15.2.1", TODAY.minusDays(90)), TODAY);

            // Assert: the update rule is unknown.
            assertThat(outcomeOf(results, DeviceComplianceRuleKey.OS_UPDATE))
                    .isEqualTo(DeviceComplianceRuleOutcome.UNKNOWN);
        }

        @Test
        @DisplayName("Without a known release the update rule is unknown")
        void releaseUnknown_isUnknownUpdate() {
            // Arrange: a Mac and no release for its major version.
            DeviceComplianceObservationInternal observation = aMac(true, true, "15.2", BASELINE_PROFILES);

            // Act: the Mac is checked without a release.
            List<DeviceComplianceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    null, TODAY);

            // Assert: the update rule is unknown.
            assertThat(outcomeOf(results, DeviceComplianceRuleKey.OS_UPDATE))
                    .isEqualTo(DeviceComplianceRuleOutcome.UNKNOWN);
        }

        @Test
        @DisplayName("A macOS version in an unknown shape is unknown, never compared")
        void malformedVersion_isUnknownUpdate() {
            // Arrange: a Mac that reported a version that is not numbers and dots.
            DeviceComplianceObservationInternal observation = aMac(true, true, "15.x", BASELINE_PROFILES);

            // Act: the Mac is checked.
            List<DeviceComplianceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    aRelease("15.2.1", TODAY.minusDays(90)), TODAY);

            // Assert: the update rule is unknown.
            assertThat(outcomeOf(results, DeviceComplianceRuleKey.OS_UPDATE))
                    .isEqualTo(DeviceComplianceRuleOutcome.UNKNOWN);
        }

        @Test
        @DisplayName("A missing baseline profile fails the baseline profile rule")
        void profileMissing_failsBaselineProfiles() {
            // Arrange: a Mac with only the FileVault profile installed.
            DeviceComplianceObservationInternal observation = aMac(true, true, "15.2.1",
                    Set.of("com.korur.ulak.filevault", "com.example.other"));

            // Act: the Mac is checked.
            List<DeviceComplianceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    aRelease("15.2.1", TODAY), TODAY);

            // Assert: the baseline profile rule fails.
            assertThat(outcomeOf(results, DeviceComplianceRuleKey.BASELINE_PROFILES))
                    .isEqualTo(DeviceComplianceRuleOutcome.FAIL);
        }

        @Test
        @DisplayName("A Mac that never reported its profiles is unknown on the baseline profile rule")
        void profilesNotReported_isUnknownBaselineProfiles() {
            // Arrange: a Mac without a profile list.
            DeviceComplianceObservationInternal observation = aMac(true, true, "15.2.1", null);

            // Act: the Mac is checked.
            List<DeviceComplianceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    aRelease("15.2.1", TODAY), TODAY);

            // Assert: the baseline profile rule is unknown.
            assertThat(outcomeOf(results, DeviceComplianceRuleKey.BASELINE_PROFILES))
                    .isEqualTo(DeviceComplianceRuleOutcome.UNKNOWN);
        }

        @Test
        @DisplayName("A baseline that names no profile cannot make the profile rule pass")
        void baselineWithoutProfiles_isUnknownBaselineProfiles() {
            // Arrange: a Mac with profiles and a baseline that names none.
            DeviceComplianceObservationInternal observation = aMac(true, true, "15.2.1", BASELINE_PROFILES);

            // Act: the Mac is checked.
            List<DeviceComplianceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), new HashSet<>(),
                    aRelease("15.2.1", TODAY), TODAY);

            // Assert: the baseline profile rule is unknown.
            assertThat(outcomeOf(results, DeviceComplianceRuleKey.BASELINE_PROFILES))
                    .isEqualTo(DeviceComplianceRuleOutcome.UNKNOWN);
        }
    }

    @Nested
    @DisplayName("Linking a device rule to its controls")
    class GetControlCategory {

        @Test
        @DisplayName("Every device rule is evidence for the device controls")
        void everyRule_linksDeviceControls() {
            // Arrange: the control category of every rule key.
            List<ComplianceControlCategory> categories = new ArrayList<>();

            // Act: each rule is asked for its control category.
            for (DeviceComplianceRuleKey ruleKey : DeviceComplianceRuleKey.values()) {
                categories.add(ruleKey.getControlCategory());
            }

            // Assert: every rule names the device controls.
            assertThat(categories).hasSize(4).containsOnly(ComplianceControlCategory.DEVICES);
        }
    }

    // A Mac that reported the given security state, macOS version and installed profiles.
    private static DeviceComplianceObservationInternal aMac(Boolean fileVaultEnabled, Boolean firewallEnabled,
                                                            String osVersion, Set<String> installedProfiles) {
        return new DeviceComplianceObservationInternal(fileVaultEnabled, firewallEnabled, osVersion,
                installedProfiles);
    }

    // The baseline of the tests, with a 14-day update window.
    private static DeviceBaselineEntry aBaseline() {
        return new DeviceBaselineEntry(true, true, 300, 12, UPDATE_DEADLINE_DAYS, "14.0", true);
    }

    // A security release of the given version, published on the given day.
    private static DeviceComplianceSecurityReleaseInternal aRelease(String productVersion, LocalDate releaseDate) {
        return new DeviceComplianceSecurityReleaseInternal(productVersion, releaseDate);
    }

    // The outcome of one rule among the results.
    private static DeviceComplianceRuleOutcome outcomeOf(List<DeviceComplianceRuleResultInternal> results,
                                                         DeviceComplianceRuleKey ruleKey) {
        for (DeviceComplianceRuleResultInternal result : results) {
            if (result.ruleKey() == ruleKey) {
                return result.outcome();
            }
        }
        return null;
    }
}
