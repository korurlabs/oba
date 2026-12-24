package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceObservationInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceRuleResultInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceSecurityReleaseInternal;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleKey;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleOutcome;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;

/**
 * Purpose:
 * Pins how a Mac is judged on each device rule: FileVault, firewall, the update window, the minimum version, System
 * Integrity Protection, Gatekeeper, the last check-in and the baseline profiles.
 *
 * Bigger picture:
 * The results become evidence on the device controls, so a wrong PASS would certify an unprotected Mac and a wrong
 * FAIL would open a needless finding.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-21
 */
class ComplianceDeviceRuleUnitTest {

    // The business day the rule is asked on.
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);

    // The instant the rule is asked at, on the same day.
    private static final Instant NOW = Instant.parse("2026-12-20T10:00:00Z");

    // How long ago a Mac may have checked in and still pass.
    private static final Duration CHECK_IN_MAX_AGE = Duration.ofDays(7);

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
        @DisplayName("A compliant Mac passes every rule judged here, one result per rule in key order")
        void compliantMac_passesEveryRuleInKeyOrder() {
            // Arrange: a Mac with every protection on, on the latest release and with every baseline profile.
            ComplianceDeviceObservationInternal observation = aMac(true, true, "15.2.1", BASELINE_PROFILES);

            // Act: the Mac is checked against a release published yesterday.
            List<ComplianceDeviceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    releases(aRelease("15.2.1", TODAY.minusDays(1))), TODAY, NOW);

            // Assert: every rule passes, in the order of the rule keys.
            assertThat(results).containsExactly(
                    new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.FILEVAULT,
                            ComplianceDeviceRuleOutcome.PASS),
                    new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.FILEVAULT_KEY_ESCROW,
                            ComplianceDeviceRuleOutcome.PASS),
                    new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.FIREWALL,
                            ComplianceDeviceRuleOutcome.PASS),
                    new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.OS_UPDATE,
                            ComplianceDeviceRuleOutcome.PASS),
                    new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.OS_MINIMUM,
                            ComplianceDeviceRuleOutcome.PASS),
                    new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.SIP,
                            ComplianceDeviceRuleOutcome.PASS),
                    new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.GATEKEEPER,
                            ComplianceDeviceRuleOutcome.PASS),
                    new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.CHECK_IN,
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
                    releases(aRelease("15.2.1", TODAY)), TODAY, NOW);

            // Assert: the FileVault rule fails.
            assertThat(outcomeOf(results, ComplianceDeviceRuleKey.FILEVAULT))
                    .isEqualTo(ComplianceDeviceRuleOutcome.FAIL);
        }

        @Test
        @DisplayName("FileVault on without a recovery key escrowed in Ulak fails the key escrow rule")
        void fileVaultOnWithoutEscrowedKey_failsKeyEscrow() {
            // Arrange: a Mac encrypted before enrollment, so Ulak holds no recovery key for it.
            ComplianceDeviceObservationInternal observation = aMacWithKeyEscrow(true, false);

            // Act: the key escrow rule is judged.
            ComplianceDeviceRuleOutcome outcome = outcomeFor(observation, "14.0",
                    ComplianceDeviceRuleKey.FILEVAULT_KEY_ESCROW);

            // Assert: the rule fails, so an admin sees the Mac cannot be unlocked through Ulak.
            assertThat(outcome).isEqualTo(ComplianceDeviceRuleOutcome.FAIL);
        }

        @Test
        @DisplayName("FileVault off or not reported is unknown on the key escrow rule, never passing")
        void fileVaultOffOrNotReported_isUnknownKeyEscrow() {
            // Arrange: a Mac with FileVault off and one that never reported it, neither with a key.
            ComplianceDeviceObservationInternal fileVaultOff = aMacWithKeyEscrow(false, false);
            ComplianceDeviceObservationInternal fileVaultNotReported = aMacWithKeyEscrow(null, false);

            // Act: the key escrow rule is judged for both.
            ComplianceDeviceRuleOutcome offOutcome = outcomeFor(fileVaultOff, "14.0",
                    ComplianceDeviceRuleKey.FILEVAULT_KEY_ESCROW);
            ComplianceDeviceRuleOutcome notReportedOutcome = outcomeFor(fileVaultNotReported, "14.0",
                    ComplianceDeviceRuleKey.FILEVAULT_KEY_ESCROW);

            // Assert: both are unknown; the FileVault rule is the one that fails a Mac with FileVault off.
            assertThat(offOutcome).isEqualTo(ComplianceDeviceRuleOutcome.UNKNOWN);
            assertThat(notReportedOutcome).isEqualTo(ComplianceDeviceRuleOutcome.UNKNOWN);
        }

        @Test
        @DisplayName("The firewall off fails the firewall rule")
        void firewallOff_failsFirewall() {
            // Arrange: a Mac with the firewall off.
            ComplianceDeviceObservationInternal observation = aMac(true, false, "15.2.1", BASELINE_PROFILES);

            // Act: the Mac is checked.
            List<ComplianceDeviceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    releases(aRelease("15.2.1", TODAY)), TODAY, NOW);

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
                    BASELINE_PROFILES, releases(aRelease("15.2.1", TODAY)), TODAY, NOW);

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
                    releases(aRelease("15.2.1", TODAY)), TODAY, NOW);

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
                    releases(aRelease("15.2.1", TODAY.minusDays(90))), TODAY, NOW);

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
                    releases(aRelease("15.2.1", releaseDate)), TODAY, NOW);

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
                    releases(aRelease("15.2.1", releaseDate)), TODAY, NOW);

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
                    releases(aRelease("15.2.1", TODAY.minusDays(90))), TODAY, NOW);

            // Assert: the update rule is unknown.
            assertThat(outcomeOf(results, ComplianceDeviceRuleKey.OS_UPDATE))
                    .isEqualTo(ComplianceDeviceRuleOutcome.UNKNOWN);
        }

        @Test
        @DisplayName("Without a known release the update rule is unknown")
        void releaseUnknown_isUnknownUpdate() {
            // Arrange: a Mac and no release for its major version.
            ComplianceDeviceObservationInternal observation = aMac(true, true, "15.2", BASELINE_PROFILES);

            // Act: the Mac is checked against an empty release list.
            List<ComplianceDeviceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    new ArrayList<>(), TODAY, NOW);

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
                    releases(aRelease("15.2.1", TODAY.minusDays(90))), TODAY, NOW);

            // Assert: the update rule is unknown.
            assertThat(outcomeOf(results, ComplianceDeviceRuleKey.OS_UPDATE))
                    .isEqualTo(ComplianceDeviceRuleOutcome.UNKNOWN);
        }

        @Test
        @DisplayName("A Mac behind two releases fails once the oldest missed release is past the window, even when the latest is new")
        void behindTwoReleasesLatestInsideWindow_failsUpdate() {
            // Arrange: a Mac on 15.0 while 15.1 came out six months ago and 15.2.1 came out yesterday.
            ComplianceDeviceObservationInternal observation = aMac(true, true, "15.0", BASELINE_PROFILES);

            // Act: the Mac is checked against both releases.
            List<ComplianceDeviceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    releases(aRelease("15.2.1", TODAY.minusDays(1)), aRelease("15.1", TODAY.minusDays(180))), TODAY, NOW);

            // Assert: the update rule fails, because the window started when the Mac first fell behind.
            assertThat(outcomeOf(results, ComplianceDeviceRuleKey.OS_UPDATE))
                    .isEqualTo(ComplianceDeviceRuleOutcome.FAIL);
        }

        @Test
        @DisplayName("A Mac whose oldest missed release has no release day is unknown, even when a newer missed release is dated")
        void oldestMissedReleaseWithoutDate_isUnknownUpdate() {
            // Arrange: a Mac on 15.0 while 15.1 has no known release day and 15.2 came out yesterday.
            ComplianceDeviceObservationInternal observation = aMac(true, true, "15.0", BASELINE_PROFILES);

            // Act: the Mac is checked against both releases.
            List<ComplianceDeviceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    releases(aRelease("15.2", TODAY.minusDays(1)), aRelease("15.1", null)), TODAY, NOW);

            // Assert: the update rule is unknown, because the window of the oldest missed release cannot be placed.
            assertThat(outcomeOf(results, ComplianceDeviceRuleKey.OS_UPDATE))
                    .isEqualTo(ComplianceDeviceRuleOutcome.UNKNOWN);
        }

        @Test
        @DisplayName("A Mac that installed an older missed release is judged by the next release it misses")
        void installedOlderRelease_judgedByNextMissedRelease() {
            // Arrange: a Mac on 15.1 while 15.1 is old and 15.2.1 came out inside the window.
            ComplianceDeviceObservationInternal observation = aMac(true, true, "15.1", BASELINE_PROFILES);

            // Act: the Mac is checked against both releases.
            List<ComplianceDeviceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    releases(aRelease("15.1", TODAY.minusDays(180)), aRelease("15.2.1", TODAY.minusDays(1))), TODAY, NOW);

            // Assert: the update rule passes.
            assertThat(outcomeOf(results, ComplianceDeviceRuleKey.OS_UPDATE))
                    .isEqualTo(ComplianceDeviceRuleOutcome.PASS);
        }

        @Test
        @DisplayName("A Mac that never reported its macOS version is unknown on the update rule")
        void osVersionNotReported_isUnknownUpdate() {
            // Arrange: a Mac without a reported macOS version.
            ComplianceDeviceObservationInternal observation = aMac(true, true, null, BASELINE_PROFILES);

            // Act: the Mac is checked.
            List<ComplianceDeviceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    releases(aRelease("15.2.1", TODAY.minusDays(90))), TODAY, NOW);

            // Assert: the update rule is unknown.
            assertThat(outcomeOf(results, ComplianceDeviceRuleKey.OS_UPDATE))
                    .isEqualTo(ComplianceDeviceRuleOutcome.UNKNOWN);
        }

        @Test
        @DisplayName("A missed release without a release day is unknown on the update rule")
        void missedReleaseWithoutDate_isUnknownUpdate() {
            // Arrange: a Mac on 15.2 while the only newer release has no known release day.
            ComplianceDeviceObservationInternal observation = aMac(true, true, "15.2", BASELINE_PROFILES);

            // Act: the Mac is checked.
            List<ComplianceDeviceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(), BASELINE_PROFILES,
                    releases(aRelease("15.2.1", null)), TODAY, NOW);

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
                    releases(aRelease("15.2.1", TODAY)), TODAY, NOW);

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
                    releases(aRelease("15.2.1", TODAY)), TODAY, NOW);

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
                    releases(aRelease("15.2.1", TODAY)), TODAY, NOW);

            // Assert: the baseline profile rule is unknown.
            assertThat(outcomeOf(results, ComplianceDeviceRuleKey.BASELINE_PROFILES))
                    .isEqualTo(ComplianceDeviceRuleOutcome.UNKNOWN);
        }

        @Test
        @DisplayName("A version equal to the minimum passes, missing numbers counting as zero")
        void equalToMinimum_passesMinimum() {
            // Arrange: a Mac on 14.0.0 and a minimum of 14.0.
            ComplianceDeviceObservationInternal observation = aMac(true, true, "14.0.0", BASELINE_PROFILES);

            // Act: the minimum version rule is judged.
            ComplianceDeviceRuleOutcome outcome = outcomeFor(observation, "14.0", ComplianceDeviceRuleKey.OS_MINIMUM);

            // Assert: the rule passes.
            assertThat(outcome).isEqualTo(ComplianceDeviceRuleOutcome.PASS);
        }

        @Test
        @DisplayName("14.10 is above a minimum of 14.9, compared as numbers")
        void minorTenAboveNine_passesMinimum() {
            // Arrange: a Mac on 14.10 and a minimum of 14.9.
            ComplianceDeviceObservationInternal observation = aMac(true, true, "14.10", BASELINE_PROFILES);

            // Act: the minimum version rule is judged.
            ComplianceDeviceRuleOutcome outcome = outcomeFor(observation, "14.9", ComplianceDeviceRuleKey.OS_MINIMUM);

            // Assert: the rule passes.
            assertThat(outcome).isEqualTo(ComplianceDeviceRuleOutcome.PASS);
        }

        @Test
        @DisplayName("14.9 is below a minimum of 14.10, compared as numbers")
        void minorNineBelowTen_failsMinimum() {
            // Arrange: a Mac on 14.9 and a minimum of 14.10.
            ComplianceDeviceObservationInternal observation = aMac(true, true, "14.9", BASELINE_PROFILES);

            // Act: the minimum version rule is judged.
            ComplianceDeviceRuleOutcome outcome = outcomeFor(observation, "14.10", ComplianceDeviceRuleKey.OS_MINIMUM);

            // Assert: the rule fails.
            assertThat(outcome).isEqualTo(ComplianceDeviceRuleOutcome.FAIL);
        }

        @Test
        @DisplayName("A Mac on an older major version fails even though no release of its major version is known")
        void olderMajor_failsWhileUpdateIsUnknown() {
            // Arrange: a Mac on 13.7.2 and a minimum of 14.0, checked against a macOS 15 release.
            ComplianceDeviceObservationInternal observation = aMac(true, true, "13.7.2", BASELINE_PROFILES);

            // Act: the Mac is checked.
            List<ComplianceDeviceRuleResultInternal> results = deviceRule.checkDevice(observation, aBaseline(),
                    BASELINE_PROFILES, releases(aRelease("15.2.1", TODAY)), TODAY, NOW);

            // Assert: the update rule cannot judge the Mac, the minimum version rule fails it.
            assertThat(outcomeOf(results, ComplianceDeviceRuleKey.OS_UPDATE))
                    .isEqualTo(ComplianceDeviceRuleOutcome.UNKNOWN);
            assertThat(outcomeOf(results, ComplianceDeviceRuleKey.OS_MINIMUM))
                    .isEqualTo(ComplianceDeviceRuleOutcome.FAIL);
        }

        @Test
        @DisplayName("A Mac that never reported its version is unknown on the minimum version rule")
        void versionNotReported_isUnknownMinimum() {
            // Arrange: a Mac without a reported version.
            ComplianceDeviceObservationInternal observation = aMac(true, true, null, BASELINE_PROFILES);

            // Act: the minimum version rule is judged.
            ComplianceDeviceRuleOutcome outcome = outcomeFor(observation, "14.0", ComplianceDeviceRuleKey.OS_MINIMUM);

            // Assert: the rule is unknown.
            assertThat(outcome).isEqualTo(ComplianceDeviceRuleOutcome.UNKNOWN);
        }

        @Test
        @DisplayName("A version in an unknown shape is unknown on the minimum version rule")
        void malformedVersion_isUnknownMinimum() {
            // Arrange: a Mac that reported a version that is not numbers and dots.
            ComplianceDeviceObservationInternal observation = aMac(true, true, "14.x", BASELINE_PROFILES);

            // Act: the minimum version rule is judged.
            ComplianceDeviceRuleOutcome outcome = outcomeFor(observation, "14.0", ComplianceDeviceRuleKey.OS_MINIMUM);

            // Assert: the rule is unknown.
            assertThat(outcome).isEqualTo(ComplianceDeviceRuleOutcome.UNKNOWN);
        }

        @Test
        @DisplayName("System Integrity Protection off fails the SIP rule")
        void sipOff_failsSip() {
            // Arrange: a Mac with SIP off.
            ComplianceDeviceObservationInternal observation = aMacWith(false, true, NOW);

            // Act: the SIP rule is judged.
            ComplianceDeviceRuleOutcome outcome = outcomeFor(observation, "14.0", ComplianceDeviceRuleKey.SIP);

            // Assert: the rule fails.
            assertThat(outcome).isEqualTo(ComplianceDeviceRuleOutcome.FAIL);
        }

        @Test
        @DisplayName("Gatekeeper off fails the Gatekeeper rule")
        void gatekeeperOff_failsGatekeeper() {
            // Arrange: a Mac with Gatekeeper off.
            ComplianceDeviceObservationInternal observation = aMacWith(true, false, NOW);

            // Act: the Gatekeeper rule is judged.
            ComplianceDeviceRuleOutcome outcome = outcomeFor(observation, "14.0", ComplianceDeviceRuleKey.GATEKEEPER);

            // Assert: the rule fails.
            assertThat(outcome).isEqualTo(ComplianceDeviceRuleOutcome.FAIL);
        }

        @Test
        @DisplayName("A Mac that never reported SIP or Gatekeeper is unknown on both, never passing")
        void protectionsNotReported_isUnknownSipAndGatekeeper() {
            // Arrange: a Mac without a SIP or Gatekeeper state.
            ComplianceDeviceObservationInternal observation = aMacWith(null, null, NOW);

            // Act: both rules are judged.
            ComplianceDeviceRuleOutcome sip = outcomeFor(observation, "14.0", ComplianceDeviceRuleKey.SIP);
            ComplianceDeviceRuleOutcome gatekeeper = outcomeFor(observation, "14.0",
                    ComplianceDeviceRuleKey.GATEKEEPER);

            // Assert: both are unknown.
            assertThat(sip).isEqualTo(ComplianceDeviceRuleOutcome.UNKNOWN);
            assertThat(gatekeeper).isEqualTo(ComplianceDeviceRuleOutcome.UNKNOWN);
        }

        @Test
        @DisplayName("A check-in exactly seven days ago still passes")
        void exactlySevenDaysAgo_passesCheckIn() {
            // Arrange: a Mac that last checked in exactly the maximum age ago.
            ComplianceDeviceObservationInternal observation = aMacWith(true, true, NOW.minus(CHECK_IN_MAX_AGE));

            // Act: the check-in rule is judged.
            ComplianceDeviceRuleOutcome outcome = outcomeFor(observation, "14.0", ComplianceDeviceRuleKey.CHECK_IN);

            // Assert: the rule passes.
            assertThat(outcome).isEqualTo(ComplianceDeviceRuleOutcome.PASS);
        }

        @Test
        @DisplayName("A check-in one second older than seven days fails")
        void olderThanSevenDays_failsCheckIn() {
            // Arrange: a Mac that last checked in one second past the maximum age.
            ComplianceDeviceObservationInternal observation = aMacWith(true, true,
                    NOW.minus(CHECK_IN_MAX_AGE).minusSeconds(1));

            // Act: the check-in rule is judged.
            ComplianceDeviceRuleOutcome outcome = outcomeFor(observation, "14.0", ComplianceDeviceRuleKey.CHECK_IN);

            // Assert: the rule fails.
            assertThat(outcome).isEqualTo(ComplianceDeviceRuleOutcome.FAIL);
        }

        @Test
        @DisplayName("A Mac that never checked in is unknown on the check-in rule")
        void neverCheckedIn_isUnknownCheckIn() {
            // Arrange: a Mac without a check-in.
            ComplianceDeviceObservationInternal observation = aMacWith(true, true, null);

            // Act: the check-in rule is judged.
            ComplianceDeviceRuleOutcome outcome = outcomeFor(observation, "14.0", ComplianceDeviceRuleKey.CHECK_IN);

            // Assert: the rule is unknown.
            assertThat(outcome).isEqualTo(ComplianceDeviceRuleOutcome.UNKNOWN);
        }
    }

    // A Mac that reported the given FileVault and firewall state, macOS version and installed profiles, with SIP and
    // Gatekeeper on and a check-in an hour ago.
    private static ComplianceDeviceObservationInternal aMac(Boolean fileVaultEnabled, Boolean firewallEnabled,
                                                            String osVersion, Set<String> installedProfiles) {
        return new ComplianceDeviceObservationInternal(fileVaultEnabled, firewallEnabled, osVersion,
                installedProfiles, true, true, NOW.minus(Duration.ofHours(1)), true);
    }

    // A compliant Mac on 15.2.1 with the given FileVault state and whether Ulak holds its recovery key.
    private static ComplianceDeviceObservationInternal aMacWithKeyEscrow(Boolean fileVaultEnabled,
                                                                         boolean keyEscrowed) {
        return new ComplianceDeviceObservationInternal(fileVaultEnabled, true, "15.2.1", BASELINE_PROFILES, true,
                true, NOW.minus(Duration.ofHours(1)), keyEscrowed);
    }

    // A compliant Mac on 15.2.1 with the given SIP and Gatekeeper state and last check-in.
    private static ComplianceDeviceObservationInternal aMacWith(Boolean sipEnabled, Boolean gatekeeperEnabled,
                                                                Instant lastCheckInAt) {
        return new ComplianceDeviceObservationInternal(true, true, "15.2.1", BASELINE_PROFILES, sipEnabled,
                gatekeeperEnabled, lastCheckInAt, true);
    }

    // The outcome of one rule for the given Mac, checked against the given minimum macOS version.
    private ComplianceDeviceRuleOutcome outcomeFor(ComplianceDeviceObservationInternal observation,
                                                   String minimumMacosVersion, ComplianceDeviceRuleKey ruleKey) {
        DeviceBaselineEntry baseline = new DeviceBaselineEntry(true, true, 300, 12, UPDATE_DEADLINE_DAYS,
                minimumMacosVersion, false);
        List<ComplianceDeviceRuleResultInternal> results = deviceRule.checkDevice(observation, baseline,
                BASELINE_PROFILES, releases(aRelease("15.2.1", TODAY)), TODAY, NOW);
        return outcomeOf(results, ruleKey);
    }

    // The baseline of the tests, with a 14-day update window.
    private static DeviceBaselineEntry aBaseline() {
        return new DeviceBaselineEntry(true, true, 300, 12, UPDATE_DEADLINE_DAYS, "14.0", true);
    }

    // A security release of the given version, published on the given day.
    private static ComplianceDeviceSecurityReleaseInternal aRelease(String productVersion, LocalDate releaseDate) {
        return new ComplianceDeviceSecurityReleaseInternal(productVersion, releaseDate);
    }

    // A release list of the given releases, in the given order.
    private static List<ComplianceDeviceSecurityReleaseInternal> releases(
            ComplianceDeviceSecurityReleaseInternal... securityReleases) {
        return List.of(securityReleases);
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
