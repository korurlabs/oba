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
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceObservationInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceRuleResultInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceSecurityReleaseInternal;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleKey;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleOutcome;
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
class ComplianceDeviceRuleUnitTest {

    // The business day the rule is asked on.
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);

    // The update window of the baseline in the tests.
    private static final int UPDATE_DEADLINE_DAYS = 14;

    // The profiles the baseline installs on every Mac in the tests.
    private static final Set<String> BASELINE_PROFILES = Set.of("com.korur.ulak.filevault", "com.korur.ulak.firewall");

    // The rule has no dependencies, so the test builds it directly.
    private final ComplianceDeviceRule deviceRule = new ComplianceDeviceRule();

    @Nested
    @DisplayName("Checking a Mac against the device rules")
    class CheckDevice {

        @Test
        @DisplayName("A compliant Mac passes every rule, one result per rule in key order")
        void compliantMac_passesEveryRuleInKeyOrder() {
            // Arrange: a Mac with every protection on, on the latest release and with every baseline profile.
            ComplianceDeviceObservationInternal observation = aMac(true, true, "15.2.1", BASELINE_PROFILES);

            // Act: the Mac is checked against a release published yesterday.
            List<ComplianceDeviceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    aRelease("15.2.1", TODAY.minusDays(1)), TODAY);

            // Assert: every rule passes, in the order of the rule keys.
            assertThat(results).containsExactly(
                    new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.FILEVAULT,
                            ComplianceDeviceRuleOutcome.PASS),
                    new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.FIREWALL,
                            ComplianceDeviceRuleOutcome.PASS),
                    new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.OS_UPDATE,
                            ComplianceDeviceRuleOutcome.PASS),
                    new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.BASELINE_PROFILES,
                            ComplianceDeviceRuleOutcome.PASS));
        }

        @Test
        @DisplayName("FileVault off fails the FileVault rule")
        void fileVaultOff_failsFileVault() {
            // Arrange: a Mac with FileVault off.
            ComplianceDeviceObservationInternal observation = aMac(false, true, "15.2.1", BASELINE_PROFILES);

            // Act: the Mac is checked.
            List<ComplianceDeviceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    aRelease("15.2.1", TODAY), TODAY);

            // Assert: the FileVault rule fails.
            assertThat(outcomeOf(results, ComplianceDeviceRuleKey.FILEVAULT))
                    .isEqualTo(ComplianceDeviceRuleOutcome.FAIL);
        }

        @Test
        @DisplayName("The firewall off fails the firewall rule")
        void firewallOff_failsFirewall() {
            // Arrange: a Mac with the firewall off.
            ComplianceDeviceObservationInternal observation = aMac(true, false, "15.2.1", BASELINE_PROFILES);

            // Act: the Mac is checked.
            List<ComplianceDeviceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    aRelease("15.2.1", TODAY), TODAY);

            // Assert: the firewall rule fails.
            assertThat(outcomeOf(results, ComplianceDeviceRuleKey.FIREWALL))
                    .isEqualTo(ComplianceDeviceRuleOutcome.FAIL);
        }

        @Test
        @DisplayName("FileVault and the firewall off fail even when the baseline no longer enforces them")
        void protectionsOffWithWeakenedBaseline_failFileVaultAndFirewall() {
            // Arrange: a Mac with both protections off and a baseline that requires neither.
            ComplianceDeviceObservationInternal observation = aMac(false, false, "15.2.1", BASELINE_PROFILES);
            DeviceBaselineEntry weakenedBaseline = new DeviceBaselineEntry(false, false, 300, 12,
                    UPDATE_DEADLINE_DAYS, "14.0", false);

            // Act: the Mac is checked against the weakened baseline.
            List<ComplianceDeviceRuleResultInternal> results = deviceRule.checkDevice(observation, weakenedBaseline,
                    BASELINE_PROFILES, aRelease("15.2.1", TODAY), TODAY);

            // Assert: both rules still fail, so a weakened baseline never certifies an unprotected Mac.
            assertThat(outcomeOf(results, ComplianceDeviceRuleKey.FILEVAULT))
                    .isEqualTo(ComplianceDeviceRuleOutcome.FAIL);
            assertThat(outcomeOf(results, ComplianceDeviceRuleKey.FIREWALL))
                    .isEqualTo(ComplianceDeviceRuleOutcome.FAIL);
        }

        @Test
        @DisplayName("A Mac that never reported its security state is unknown on FileVault and firewall, never passing")
        void securityNotReported_isUnknown() {
            // Arrange: a Mac that has not answered a security query yet.
            ComplianceDeviceObservationInternal observation = aMac(null, null, "15.2.1", BASELINE_PROFILES);

            // Act: the Mac is checked.
            List<ComplianceDeviceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    aRelease("15.2.1", TODAY), TODAY);

            // Assert: both protections are unknown.
            assertThat(outcomeOf(results, ComplianceDeviceRuleKey.FILEVAULT))
                    .isEqualTo(ComplianceDeviceRuleOutcome.UNKNOWN);
            assertThat(outcomeOf(results, ComplianceDeviceRuleKey.FIREWALL))
                    .isEqualTo(ComplianceDeviceRuleOutcome.UNKNOWN);
        }

        @Test
        @DisplayName("A Mac on a newer patch than the latest listed release is up to date")
        void newerThanRelease_passesUpdate() {
            // Arrange: a Mac on 15.3 while the listed release is 15.2.1, published long ago.
            ComplianceDeviceObservationInternal observation = aMac(true, true, "15.3", BASELINE_PROFILES);

            // Act: the Mac is checked.
            List<ComplianceDeviceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    aRelease("15.2.1", TODAY.minusDays(90)), TODAY);

            // Assert: the update rule passes.
            assertThat(outcomeOf(results, ComplianceDeviceRuleKey.OS_UPDATE))
                    .isEqualTo(ComplianceDeviceRuleOutcome.PASS);
        }

        @Test
        @DisplayName("A Mac behind a release published inside the update window still passes")
        void behindInsideWindow_passesUpdate() {
            // Arrange: a Mac on 15.2 while 15.2.1 came out one day before the window ends.
            ComplianceDeviceObservationInternal observation = aMac(true, true, "15.2", BASELINE_PROFILES);
            LocalDate releaseDate = TODAY.minusDays(UPDATE_DEADLINE_DAYS - 1);

            // Act: the Mac is checked.
            List<ComplianceDeviceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    aRelease("15.2.1", releaseDate), TODAY);

            // Assert: the update rule passes.
            assertThat(outcomeOf(results, ComplianceDeviceRuleKey.OS_UPDATE))
                    .isEqualTo(ComplianceDeviceRuleOutcome.PASS);
        }

        @Test
        @DisplayName("A Mac still behind on the day the update window ends fails")
        void behindWhenWindowEnds_failsUpdate() {
            // Arrange: a Mac on 15.2 while 15.2.1 came out exactly the window's days ago.
            ComplianceDeviceObservationInternal observation = aMac(true, true, "15.2", BASELINE_PROFILES);
            LocalDate releaseDate = TODAY.minusDays(UPDATE_DEADLINE_DAYS);

            // Act: the Mac is checked.
            List<ComplianceDeviceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    aRelease("15.2.1", releaseDate), TODAY);

            // Assert: the update rule fails.
            assertThat(outcomeOf(results, ComplianceDeviceRuleKey.OS_UPDATE))
                    .isEqualTo(ComplianceDeviceRuleOutcome.FAIL);
        }

        @Test
        @DisplayName("A release of another major version cannot judge the Mac")
        void releaseOfOtherMajor_isUnknownUpdate() {
            // Arrange: a Mac on macOS 14 compared with a macOS 15 release.
            ComplianceDeviceObservationInternal observation = aMac(true, true, "14.7", BASELINE_PROFILES);

            // Act: the Mac is checked.
            List<ComplianceDeviceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    aRelease("15.2.1", TODAY.minusDays(90)), TODAY);

            // Assert: the update rule is unknown.
            assertThat(outcomeOf(results, ComplianceDeviceRuleKey.OS_UPDATE))
                    .isEqualTo(ComplianceDeviceRuleOutcome.UNKNOWN);
        }

        @Test
        @DisplayName("Without a known release the update rule is unknown")
        void releaseUnknown_isUnknownUpdate() {
            // Arrange: a Mac and no release for its major version.
            ComplianceDeviceObservationInternal observation = aMac(true, true, "15.2", BASELINE_PROFILES);

            // Act: the Mac is checked without a release.
            List<ComplianceDeviceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    null, TODAY);

            // Assert: the update rule is unknown.
            assertThat(outcomeOf(results, ComplianceDeviceRuleKey.OS_UPDATE))
                    .isEqualTo(ComplianceDeviceRuleOutcome.UNKNOWN);
        }

        @Test
        @DisplayName("A macOS version in an unknown shape is unknown, never compared")
        void malformedVersion_isUnknownUpdate() {
            // Arrange: a Mac that reported a version that is not numbers and dots.
            ComplianceDeviceObservationInternal observation = aMac(true, true, "15.x", BASELINE_PROFILES);

            // Act: the Mac is checked.
            List<ComplianceDeviceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    aRelease("15.2.1", TODAY.minusDays(90)), TODAY);

            // Assert: the update rule is unknown.
            assertThat(outcomeOf(results, ComplianceDeviceRuleKey.OS_UPDATE))
                    .isEqualTo(ComplianceDeviceRuleOutcome.UNKNOWN);
        }

        @Test
        @DisplayName("A missing baseline profile fails the baseline profile rule")
        void profileMissing_failsBaselineProfiles() {
            // Arrange: a Mac with only the FileVault profile installed.
            ComplianceDeviceObservationInternal observation = aMac(true, true, "15.2.1",
                    Set.of("com.korur.ulak.filevault", "com.example.other"));

            // Act: the Mac is checked.
            List<ComplianceDeviceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    aRelease("15.2.1", TODAY), TODAY);

            // Assert: the baseline profile rule fails.
            assertThat(outcomeOf(results, ComplianceDeviceRuleKey.BASELINE_PROFILES))
                    .isEqualTo(ComplianceDeviceRuleOutcome.FAIL);
        }

        @Test
        @DisplayName("A Mac that never reported its profiles is unknown on the baseline profile rule")
        void profilesNotReported_isUnknownBaselineProfiles() {
            // Arrange: a Mac without a profile list.
            ComplianceDeviceObservationInternal observation = aMac(true, true, "15.2.1", null);

            // Act: the Mac is checked.
            List<ComplianceDeviceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    aRelease("15.2.1", TODAY), TODAY);

            // Assert: the baseline profile rule is unknown.
            assertThat(outcomeOf(results, ComplianceDeviceRuleKey.BASELINE_PROFILES))
                    .isEqualTo(ComplianceDeviceRuleOutcome.UNKNOWN);
        }

        @Test
        @DisplayName("A baseline that names no profile cannot make the profile rule pass")
        void baselineWithoutProfiles_isUnknownBaselineProfiles() {
            // Arrange: a Mac with profiles and a baseline that names none.
            ComplianceDeviceObservationInternal observation = aMac(true, true, "15.2.1", BASELINE_PROFILES);

            // Act: the Mac is checked.
            List<ComplianceDeviceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), new HashSet<>(),
                    aRelease("15.2.1", TODAY), TODAY);

            // Assert: the baseline profile rule is unknown.
            assertThat(outcomeOf(results, ComplianceDeviceRuleKey.BASELINE_PROFILES))
                    .isEqualTo(ComplianceDeviceRuleOutcome.UNKNOWN);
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
            for (ComplianceDeviceRuleKey ruleKey : ComplianceDeviceRuleKey.values()) {
                categories.add(ruleKey.getControlCategory());
            }

            // Assert: every rule names the device controls.
            assertThat(categories).hasSize(4).containsOnly(ComplianceControlCategory.DEVICES);
        }
    }

    // A Mac that reported the given security state, macOS version and installed profiles.
    private static ComplianceDeviceObservationInternal aMac(Boolean fileVaultEnabled, Boolean firewallEnabled,
                                                            String osVersion, Set<String> installedProfiles) {
        return new ComplianceDeviceObservationInternal(fileVaultEnabled, firewallEnabled, osVersion,
                installedProfiles);
    }

    // The baseline of the tests, with a 14-day update window.
    private static DeviceBaselineEntry aBaseline() {
        return new DeviceBaselineEntry(true, true, 300, 12, UPDATE_DEADLINE_DAYS, "14.0", true);
    }

    // A security release of the given version, published on the given day.
    private static ComplianceDeviceSecurityReleaseInternal aRelease(String productVersion, LocalDate releaseDate) {
        return new ComplianceDeviceSecurityReleaseInternal(productVersion, releaseDate);
    }

    // The outcome of one rule among the results.
    private static ComplianceDeviceRuleOutcome outcomeOf(List<ComplianceDeviceRuleResultInternal> results,
                                                         ComplianceDeviceRuleKey ruleKey) {
        for (ComplianceDeviceRuleResultInternal result : results) {
            if (result.ruleKey() == ruleKey) {
                return result.outcome();
            }
        }
        return null;
    }
}
