package com.korur.oba.apps.kazan.compliance.service.impl;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDevicePostureInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceRuleResultInternal;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleKey;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleOutcome;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceDeviceRule;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceDeviceVulnerabilityRule;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDeviceFindingService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDevicePostureEvidenceService;
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseEntry;
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseFixedCvesEntry;
import com.korur.oba.connect.apple.security.service.AppleSecurityReleaseQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;
import com.korur.oba.shrine.device.dto.DevicePostureEntry;
import com.korur.oba.shrine.device.service.DeviceBaselineQueryService;
import com.korur.oba.shrine.device.service.DeviceQueryService;

/**
 * Purpose:
 * Pins the device posture check: every enrolled Mac gets one result per rule from the real device rules, with the
 * baseline, every release of its major version with the CVEs each fixes, and one stamped moment.
 *
 * Bigger picture:
 * A missing input is UNKNOWN, never PASS, because a PASS closes the Mac's open finding.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-24
 */
@DisplayName("Checking an organization's Macs against the device rules")
class ComplianceDevicePostureServiceImplUnitTest {

    // The moment of every check of these tests.
    private static final Instant NOW = Instant.parse("2026-12-21T09:00:00Z");

    // The default baseline: macOS 14.0 at least, fourteen days to install a release.
    private static final DeviceBaselineEntry BASELINE = new DeviceBaselineEntry(true, true, 300, 12, 14, "14.0", true);

    private final UUID organizationId = UUID.randomUUID();

    private final DeviceQueryService deviceQueryService = mock(DeviceQueryService.class);

    private final DeviceBaselineQueryService deviceBaselineQueryService = mock(DeviceBaselineQueryService.class);

    private final AppleSecurityReleaseQueryService releaseQueryService = mock(AppleSecurityReleaseQueryService.class);

    private final ComplianceDevicePostureEvidenceService devicePostureEvidenceService =
            mock(ComplianceDevicePostureEvidenceService.class);

    private final ComplianceDeviceFindingService deviceFindingService = mock(ComplianceDeviceFindingService.class);

    private final LoggingService loggingService = mock(LoggingService.class);

    private final ComplianceDevicePostureServiceImpl service = new ComplianceDevicePostureServiceImpl(
            deviceQueryService, deviceBaselineQueryService, releaseQueryService, new ComplianceDeviceRule(),
            new ComplianceDeviceVulnerabilityRule(loggingService),
            devicePostureEvidenceService, deviceFindingService,
            new BusinessCalendar(Clock.fixed(NOW, ZoneOffset.UTC)), Clock.fixed(NOW, ZoneOffset.UTC),
            loggingService);

    @BeforeEach
    void setUp() {
        when(deviceBaselineQueryService.getEffectiveBaseline(organizationId)).thenReturn(BASELINE);
    }

    private static List<ComplianceDeviceRuleOutcome> outcomesOf(ComplianceDevicePostureInternal posture) {
        List<ComplianceDeviceRuleOutcome> outcomes = new ArrayList<>();
        // Keep each rule's outcome, in the order of the results.
        for (ComplianceDeviceRuleResultInternal ruleResult : posture.results()) {
            outcomes.add(ruleResult.outcome());
        }
        return outcomes;
    }

    private static ComplianceDeviceRuleResultInternal resultOf(ComplianceDevicePostureInternal posture,
                                                               ComplianceDeviceRuleKey ruleKey) {
        ComplianceDeviceRuleResultInternal found = null;
        // Look through the Mac's results for the asked rule.
        for (ComplianceDeviceRuleResultInternal ruleResult : posture.results()) {
            // Each rule has one result, so the match is the rule's result.
            if (ruleResult.ruleKey() == ruleKey) {
                found = ruleResult;
            }
        }
        return found;
    }

    private static List<ComplianceDeviceRuleKey> keysOf(ComplianceDevicePostureInternal posture) {
        List<ComplianceDeviceRuleKey> keys = new ArrayList<>();
        // Keep each result's rule key, in the order of the results.
        for (ComplianceDeviceRuleResultInternal ruleResult : posture.results()) {
            keys.add(ruleResult.ruleKey());
        }
        return keys;
    }

    @Nested
    @DisplayName("Checking every enrolled Mac of an organization")
    class CheckDevices {

        @Test
        @DisplayName("A protected, current Mac passes every rule it has data for; unreported Gatekeeper and profiles are UNKNOWN")
        void protectedCurrentMac_passesWhatCanBeJudged() {
            // Arrange: a Mac on the latest release of macOS 15 with every reported protection on.
            when(deviceQueryService.listPostureDevices(organizationId)).thenReturn(List.of(new DevicePostureEntry(
                    UUID.randomUUID(), "C02TEST0001", "15.2", NOW.minusSeconds(3600), true, true, true, null, null,
                    true)));
            when(releaseQueryService.listReleasesOfMajorVersions(Set.of(15))).thenReturn(List.of(
                    new AppleSecurityReleaseEntry("15.1", 15, LocalDate.of(2026, 10, 1), null),
                    new AppleSecurityReleaseEntry("15.2", 15, LocalDate.of(2026, 12, 1), null)));

            // Act
            List<ComplianceDevicePostureInternal> postures = service.checkDevices(organizationId);

            // Assert: one result per rule key, in key order.
            assertThat(postures).hasSize(1);
            assertThat(postures.get(0).serialNumber()).isEqualTo("C02TEST0001");
            assertThat(keysOf(postures.get(0))).containsExactly(ComplianceDeviceRuleKey.values());
            assertThat(outcomesOf(postures.get(0))).containsExactly(
                    ComplianceDeviceRuleOutcome.PASS, ComplianceDeviceRuleOutcome.PASS,
                    ComplianceDeviceRuleOutcome.PASS, ComplianceDeviceRuleOutcome.PASS,
                    ComplianceDeviceRuleOutcome.PASS, ComplianceDeviceRuleOutcome.PASS,
                    ComplianceDeviceRuleOutcome.UNKNOWN, ComplianceDeviceRuleOutcome.PASS,
                    ComplianceDeviceRuleOutcome.UNKNOWN, ComplianceDeviceRuleOutcome.UNKNOWN);
        }

        @Test
        @DisplayName("A Mac below a release that fixes CVEs fails the vulnerability rule, which lists those CVEs")
        void macBelowAFixingRelease_failsWithTheMissedCves() {
            // Arrange: a Mac on 15.1 while 15.2 fixes two CVEs.
            when(deviceQueryService.listPostureDevices(organizationId)).thenReturn(List.of(new DevicePostureEntry(
                    UUID.randomUUID(), "C02TEST0001", "15.1", NOW, true, true, true, true, null, true)));
            when(releaseQueryService.listFixedCvesOfMajorVersions(Set.of(15))).thenReturn(List.of(
                    new AppleSecurityReleaseFixedCvesEntry("15.1", true, List.of("CVE-2026-1000")),
                    new AppleSecurityReleaseFixedCvesEntry("15.2", true, List.of("CVE-2026-1001", "CVE-2026-1002"))));

            // Act: the organization's Macs are checked.
            List<ComplianceDevicePostureInternal> postures = service.checkDevices(organizationId);

            // Assert: the vulnerability rule fails with the CVEs 15.2 fixes.
            ComplianceDeviceRuleResultInternal vulnerabilities = resultOf(postures.get(0),
                    ComplianceDeviceRuleKey.MACOS_VULNERABILITIES);
            assertThat(vulnerabilities.outcome()).isEqualTo(ComplianceDeviceRuleOutcome.FAIL);
            assertThat(vulnerabilities.missingCveIds()).containsExactly("CVE-2026-1001", "CVE-2026-1002");
        }

        @Test
        @DisplayName("A Mac updated to the release that fixes the CVEs passes the vulnerability rule")
        void updatedMac_passesTheVulnerabilityRule() {
            // Arrange: the same Mac after updating to 15.2.
            when(deviceQueryService.listPostureDevices(organizationId)).thenReturn(List.of(new DevicePostureEntry(
                    UUID.randomUUID(), "C02TEST0001", "15.2", NOW, true, true, true, true, null, true)));
            when(releaseQueryService.listFixedCvesOfMajorVersions(Set.of(15))).thenReturn(List.of(
                    new AppleSecurityReleaseFixedCvesEntry("15.2", true, List.of("CVE-2026-1001"))));

            // Act: the organization's Macs are checked.
            List<ComplianceDevicePostureInternal> postures = service.checkDevices(organizationId);

            // Assert: the vulnerability rule passes and lists nothing, so its open finding can close.
            ComplianceDeviceRuleResultInternal vulnerabilities = resultOf(postures.get(0),
                    ComplianceDeviceRuleKey.MACOS_VULNERABILITIES);
            assertThat(vulnerabilities.outcome()).isEqualTo(ComplianceDeviceRuleOutcome.PASS);
            assertThat(vulnerabilities.missingCveIds()).isEmpty();
        }

        @Test
        @DisplayName("An encrypted Mac whose recovery key Ulak does not hold fails the key escrow rule")
        void encryptedMacWithoutEscrowedKey_failsKeyEscrow() {
            // Arrange: a Mac with FileVault on, encrypted before enrollment, so Ulak holds no key for it.
            when(deviceQueryService.listPostureDevices(organizationId)).thenReturn(List.of(new DevicePostureEntry(
                    UUID.randomUUID(), "C02TEST0001", "15.2", NOW, true, true, true, null, null, false)));
            when(releaseQueryService.listReleasesOfMajorVersions(Set.of(15))).thenReturn(List.of());

            // Act: the organization's Macs are checked.
            List<ComplianceDevicePostureInternal> postures = service.checkDevices(organizationId);

            // Assert: the key escrow rule fails while the FileVault rule passes.
            assertThat(outcomesOf(postures.get(0)).get(ComplianceDeviceRuleKey.FILEVAULT_KEY_ESCROW.ordinal()))
                    .isEqualTo(ComplianceDeviceRuleOutcome.FAIL);
            assertThat(outcomesOf(postures.get(0)).get(ComplianceDeviceRuleKey.FILEVAULT.ordinal()))
                    .isEqualTo(ComplianceDeviceRuleOutcome.PASS);
        }

        @Test
        @DisplayName("A Mac reporting every delivered baseline profile passes the baseline profile rule")
        void macWithEveryBaselineProfile_passesTheProfileRule() {
            // Arrange: a Mac that reported every profile Ulak delivers from the baseline.
            when(deviceQueryService.listPostureDevices(organizationId)).thenReturn(List.of(new DevicePostureEntry(
                    UUID.randomUUID(), "C02TEST0001", "15.2", NOW, true, true, true, true,
                    DeviceConstant.BASELINE_PROFILE_IDENTIFIERS, true)));
            when(releaseQueryService.listReleasesOfMajorVersions(Set.of(15))).thenReturn(List.of());

            // Act
            List<ComplianceDevicePostureInternal> postures = service.checkDevices(organizationId);

            // Assert: the baseline profile rule passes.
            assertThat(resultOf(postures.getFirst(), ComplianceDeviceRuleKey.BASELINE_PROFILES).outcome()).isEqualTo(
                    ComplianceDeviceRuleOutcome.PASS);
        }

        @Test
        @DisplayName("A Mac missing a delivered baseline profile fails the baseline profile rule")
        void macMissingABaselineProfile_failsTheProfileRule() {
            // Arrange: a Mac that reported only the firewall profile.
            when(deviceQueryService.listPostureDevices(organizationId)).thenReturn(List.of(new DevicePostureEntry(
                    UUID.randomUUID(), "C02TEST0001", "15.2", NOW, true, true, true, true,
                    Set.of(DeviceConstant.BASELINE_FIREWALL_PROFILE_IDENTIFIER), true)));
            when(releaseQueryService.listReleasesOfMajorVersions(Set.of(15))).thenReturn(List.of());

            // Act
            List<ComplianceDevicePostureInternal> postures = service.checkDevices(organizationId);

            // Assert: the missing profiles fail the rule.
            assertThat(resultOf(postures.getFirst(), ComplianceDeviceRuleKey.BASELINE_PROFILES).outcome()).isEqualTo(
                    ComplianceDeviceRuleOutcome.FAIL);
        }

        @Test
        @DisplayName("A Mac behind on its major fails the update rule from the oldest release it misses")
        void macBehind_failsFromTheOldestMissedRelease() {
            // Arrange: a Mac on 15.0 misses 15.1 (past the window) and 15.2 (inside it).
            when(deviceQueryService.listPostureDevices(organizationId)).thenReturn(List.of(new DevicePostureEntry(
                    UUID.randomUUID(), "C02TEST0001", "15.0", NOW, true, true, true, null, null, true)));
            when(releaseQueryService.listReleasesOfMajorVersions(Set.of(15))).thenReturn(List.of(
                    new AppleSecurityReleaseEntry("15.2", 15, LocalDate.of(2026, 12, 20), null),
                    new AppleSecurityReleaseEntry("15.1", 15, LocalDate.of(2026, 11, 1), null)));

            // Act
            List<ComplianceDevicePostureInternal> postures = service.checkDevices(organizationId);

            // Assert: the update rule fails although the latest release is inside the window.
            assertThat(outcomesOf(postures.get(0)).get(ComplianceDeviceRuleKey.OS_UPDATE.ordinal()))
                    .isEqualTo(ComplianceDeviceRuleOutcome.FAIL);
        }

        @Test
        @DisplayName("A Mac whose major version has no known release is UNKNOWN on the update rule")
        void unknownRelease_isUnknownOnTheUpdateRule() {
            // Arrange: a Mac on macOS 26, for which no release is stored.
            when(deviceQueryService.listPostureDevices(organizationId)).thenReturn(List.of(new DevicePostureEntry(
                    UUID.randomUUID(), "C02TEST0001", "26.1", NOW, true, true, true, null, null, true)));
            when(releaseQueryService.listReleasesOfMajorVersions(Set.of(26))).thenReturn(List.of());

            // Act
            List<ComplianceDevicePostureInternal> postures = service.checkDevices(organizationId);

            // Assert
            assertThat(outcomesOf(postures.get(0)).get(ComplianceDeviceRuleKey.OS_UPDATE.ordinal()))
                    .isEqualTo(ComplianceDeviceRuleOutcome.UNKNOWN);
        }

        @Test
        @DisplayName("A Mac with an unreadable version asks for no release and is UNKNOWN on the update rule")
        void unreadableVersion_asksForNoReleaseAndIsUnknown() {
            // Arrange: a Mac that reported a version without a readable major.
            when(deviceQueryService.listPostureDevices(organizationId)).thenReturn(List.of(new DevicePostureEntry(
                    UUID.randomUUID(), "C02TEST0001", "beta", NOW, true, true, true, null, null, true)));
            when(releaseQueryService.listReleasesOfMajorVersions(Set.of())).thenReturn(List.of());

            // Act
            List<ComplianceDevicePostureInternal> postures = service.checkDevices(organizationId);

            // Assert: no major version is looked up, and the update rule cannot be judged.
            verify(releaseQueryService).listReleasesOfMajorVersions(Set.of());
            assertThat(outcomesOf(postures.get(0)).get(ComplianceDeviceRuleKey.OS_UPDATE.ordinal()))
                    .isEqualTo(ComplianceDeviceRuleOutcome.UNKNOWN);
        }

        @Test
        @DisplayName("A Mac that reported nothing is UNKNOWN on every rule and passes none")
        void silentMac_isUnknownOnEveryRule() {
            // Arrange: an enrolled Mac without inventory or check-in.
            when(deviceQueryService.listPostureDevices(organizationId)).thenReturn(List.of(new DevicePostureEntry(
                    UUID.randomUUID(), "C02TEST0001", null, null, null, null, null, null, null, false)));
            when(releaseQueryService.listReleasesOfMajorVersions(Set.of())).thenReturn(List.of());

            // Act
            List<ComplianceDevicePostureInternal> postures = service.checkDevices(organizationId);

            // Assert
            assertThat(outcomesOf(postures.get(0))).containsOnly(ComplianceDeviceRuleOutcome.UNKNOWN);
        }

        @Test
        @DisplayName("An organization without enrolled Macs gives no posture")
        void noEnrolledMac_givesNoPosture() {
            // Arrange
            when(deviceQueryService.listPostureDevices(organizationId)).thenReturn(List.of());
            when(releaseQueryService.listReleasesOfMajorVersions(Set.of())).thenReturn(List.of());

            // Act
            List<ComplianceDevicePostureInternal> postures = service.checkDevices(organizationId);

            // Assert
            assertThat(postures).isEmpty();
        }

        @Test
        @DisplayName("The postures of the check are handed on, so every rule a Mac fails is reported")
        void failingMac_isHandedOnForItsFindings() {
            // Arrange: a Mac with FileVault off.
            UUID deviceId = UUID.randomUUID();
            when(deviceQueryService.listPostureDevices(organizationId)).thenReturn(List.of(new DevicePostureEntry(
                    deviceId, "C02TEST0001", "15.2", NOW, false, true, true, null, null, true)));
            when(releaseQueryService.listReleasesOfMajorVersions(Set.of(15))).thenReturn(List.of());

            // Act
            List<ComplianceDevicePostureInternal> postures = service.checkDevices(organizationId);

            // Assert: the very postures the check returns, with the Mac's device ID, go to the findings, both to
            // report the failed rules and to close the findings of the passed ones.
            verify(deviceFindingService).reportFailedRules(organizationId, postures);
            verify(deviceFindingService).closePassedRules(organizationId, postures);
            assertThat(postures.getFirst().deviceId()).isEqualTo(deviceId);
        }

        @Test
        @DisplayName("Each check is recorded as evidence with what the Mac reported, the baseline and the moment, before any finding is reported")
        void check_isRecordedAsEvidenceBeforeTheFindings() {
            // Arrange: a Mac with FileVault off.
            when(deviceQueryService.listPostureDevices(organizationId)).thenReturn(List.of(new DevicePostureEntry(
                    UUID.randomUUID(), "C02TEST0001", "15.2", NOW, false, true, true, null, null, true)));
            when(releaseQueryService.listReleasesOfMajorVersions(Set.of(15))).thenReturn(List.of());

            // Act
            List<ComplianceDevicePostureInternal> postures = service.checkDevices(organizationId);

            // Assert: the evidence gets the postures first, each carrying its inputs, then the findings.
            InOrder order = inOrder(devicePostureEvidenceService, deviceFindingService);
            order.verify(devicePostureEvidenceService).recordPostures(organizationId, postures);
            order.verify(deviceFindingService).reportFailedRules(organizationId, postures);
            order.verify(deviceFindingService).closePassedRules(organizationId, postures);
            ComplianceDevicePostureInternal posture = postures.getFirst();
            assertThat(posture.observation().fileVaultEnabled()).isFalse();
            assertThat(posture.observation().osVersion()).isEqualTo("15.2");
            assertThat(posture.baseline()).isEqualTo(BASELINE);
            assertThat(posture.checkedAt()).isEqualTo(NOW);
        }
    }
}
