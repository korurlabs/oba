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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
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
import com.korur.oba.apps.kazan.compliance.helper.ComplianceDeviceAppVulnerabilityRule;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceDeviceRule;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceDeviceVulnerabilityRule;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDeviceFindingService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDevicePostureEvidenceService;
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseEntry;
import com.korur.oba.connect.apple.security.dto.AppleSecurityReleaseFixedCvesEntry;
import com.korur.oba.connect.apple.security.service.AppleSecurityReleaseQueryService;
import com.korur.oba.connect.nvd.dto.NvdAffectedVersion;
import com.korur.oba.connect.nvd.dto.NvdApplicationCveEntry;
import com.korur.oba.connect.nvd.dto.NvdApplicationCvesEntry;
import com.korur.oba.connect.nvd.service.NvdCveQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;
import com.korur.oba.shrine.device.dto.DeviceInstalledAppEntry;
import com.korur.oba.shrine.device.dto.DevicePostureEntry;
import com.korur.oba.shrine.device.service.DeviceBaselineQueryService;
import com.korur.oba.shrine.device.service.DeviceInstalledAppQueryService;
import com.korur.oba.shrine.device.service.DeviceQueryService;

/**
 * Purpose:
 * Pins the device posture check: every enrolled Mac gets one result per rule from the real device rules, with the
 * baseline, every release of its major version with the CVEs each fixes, the CVEs of the feed's apps with the
 * versions installed on each Mac, and one stamped moment.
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

    // The end of the newest window of a CVE list the last import run stored.
    private static final Instant SIX_HOURS_AGO = NOW.minus(Duration.ofHours(6));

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

    private final DeviceInstalledAppQueryService installedAppQueryService = mock(DeviceInstalledAppQueryService.class);

    private final NvdCveQueryService nvdCveQueryService = mock(NvdCveQueryService.class);

    private final ComplianceDevicePostureServiceImpl service = new ComplianceDevicePostureServiceImpl(
            deviceQueryService, deviceBaselineQueryService, releaseQueryService, installedAppQueryService,
            nvdCveQueryService, new ComplianceDeviceRule(), new ComplianceDeviceVulnerabilityRule(loggingService),
            new ComplianceDeviceAppVulnerabilityRule(loggingService),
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
        @DisplayName("A protected, current Mac passes every rule it has data for; unreported Gatekeeper, profiles and apps are UNKNOWN")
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
                    ComplianceDeviceRuleOutcome.UNKNOWN, ComplianceDeviceRuleOutcome.UNKNOWN,
                    ComplianceDeviceRuleOutcome.UNKNOWN);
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

    /**
     * Purpose:
     * Builds a Mac on the latest macOS 15 with every reported protection on, so only the app rule is in question.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private static DevicePostureEntry aCurrentMac(UUID deviceId, String serialNumber) {
        return new DevicePostureEntry(deviceId, serialNumber, "15.2", NOW, true, true, true, true, null, true);
    }

    /**
     * Purpose:
     * Builds the feed entry of Chrome, imported through the given time, with one CVE fixed in 120.0.6099.71.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private static NvdApplicationCvesEntry chromeFeed(Instant importedThrough) {
        return new NvdApplicationCvesEntry("com.google.Chrome", true, importedThrough, List.of(
                new NvdApplicationCveEntry("CVE-2026-2001",
                        new NvdAffectedVersion(null, null, null, null, "120.0.6099.71"))));
    }

    @Nested
    @DisplayName("Checking the apps of every enrolled Mac against the CVE feed")
    class CheckAppVulnerabilities {

        @Test
        @DisplayName("A Mac running a Chrome version a CVE affects fails the app rule, which lists that CVE")
        void vulnerableChrome_failsWithTheCve() {
            // Arrange: the Mac runs Chrome 120.0.6099.9, below the fix 120.0.6099.71.
            UUID macId = UUID.randomUUID();
            when(deviceQueryService.listPostureDevices(organizationId)).thenReturn(List.of(
                    aCurrentMac(macId, "C02TEST0001")));
            when(nvdCveQueryService.listApplicationCves()).thenReturn(List.of(chromeFeed(SIX_HOURS_AGO)));
            when(installedAppQueryService.listDevicesWithInstalledApps(organizationId)).thenReturn(Set.of(macId));
            when(installedAppQueryService.listInstalledAppVersions(organizationId, Set.of("com.google.Chrome")))
                    .thenReturn(List.of(new DeviceInstalledAppEntry(macId, "com.google.Chrome", "120.0.6099.9")));

            // Act: the organization's Macs are checked.
            List<ComplianceDevicePostureInternal> postures = service.checkDevices(organizationId);

            // Assert: the app rule fails with the CVE, so a finding is opened for it.
            ComplianceDeviceRuleResultInternal appVulnerabilities = resultOf(postures.get(0),
                    ComplianceDeviceRuleKey.APP_VULNERABILITIES);
            assertThat(appVulnerabilities.outcome()).isEqualTo(ComplianceDeviceRuleOutcome.FAIL);
            assertThat(appVulnerabilities.missingCveIds()).containsExactly("CVE-2026-2001");
        }

        @Test
        @DisplayName("A Mac whose Chrome is updated past the fix passes the app rule, so its open finding can close")
        void updatedChrome_passesTheAppRule() {
            // Arrange: the same Mac after updating Chrome to 120.0.6099.71.
            UUID macId = UUID.randomUUID();
            when(deviceQueryService.listPostureDevices(organizationId)).thenReturn(List.of(
                    aCurrentMac(macId, "C02TEST0001")));
            when(nvdCveQueryService.listApplicationCves()).thenReturn(List.of(chromeFeed(SIX_HOURS_AGO)));
            when(installedAppQueryService.listDevicesWithInstalledApps(organizationId)).thenReturn(Set.of(macId));
            when(installedAppQueryService.listInstalledAppVersions(organizationId, Set.of("com.google.Chrome")))
                    .thenReturn(List.of(new DeviceInstalledAppEntry(macId, "com.google.Chrome", "120.0.6099.71")));

            // Act: the organization's Macs are checked.
            List<ComplianceDevicePostureInternal> postures = service.checkDevices(organizationId);

            // Assert: the app rule passes and lists nothing.
            ComplianceDeviceRuleResultInternal appVulnerabilities = resultOf(postures.get(0),
                    ComplianceDeviceRuleKey.APP_VULNERABILITIES);
            assertThat(appVulnerabilities.outcome()).isEqualTo(ComplianceDeviceRuleOutcome.PASS);
            assertThat(appVulnerabilities.missingCveIds()).isEmpty();
        }

        @Test
        @DisplayName("A CVE list exactly 48 hours old still clears an updated Chrome")
        void chromeListAtTheAgeLimit_passes() {
            // Arrange: Chrome is updated past the fix and its list reaches exactly 48 hours before the check.
            UUID macId = UUID.randomUUID();
            when(deviceQueryService.listPostureDevices(organizationId)).thenReturn(List.of(
                    aCurrentMac(macId, "C02TEST0001")));
            when(nvdCveQueryService.listApplicationCves()).thenReturn(List.of(
                    chromeFeed(NOW.minus(Duration.ofHours(48)))));
            when(installedAppQueryService.listDevicesWithInstalledApps(organizationId)).thenReturn(Set.of(macId));
            when(installedAppQueryService.listInstalledAppVersions(organizationId, Set.of("com.google.Chrome")))
                    .thenReturn(List.of(new DeviceInstalledAppEntry(macId, "com.google.Chrome", "120.0.6099.71")));

            // Act: the organization's Macs are checked.
            List<ComplianceDevicePostureInternal> postures = service.checkDevices(organizationId);

            // Assert: the list is still current, so the Mac passes.
            assertThat(resultOf(postures.get(0), ComplianceDeviceRuleKey.APP_VULNERABILITIES).outcome())
                    .isEqualTo(ComplianceDeviceRuleOutcome.PASS);
        }

        @Test
        @DisplayName("A CVE list older than 48 hours cannot clear an updated Chrome, so the Mac is UNKNOWN")
        void chromeListOlderThanTheAgeLimit_isUnknownNotPass() {
            // Arrange: the same Mac, but imports failed since and the list reaches one second past the limit.
            UUID macId = UUID.randomUUID();
            when(deviceQueryService.listPostureDevices(organizationId)).thenReturn(List.of(
                    aCurrentMac(macId, "C02TEST0001")));
            when(nvdCveQueryService.listApplicationCves()).thenReturn(List.of(
                    chromeFeed(NOW.minus(Duration.ofHours(48)).minusSeconds(1))));
            when(installedAppQueryService.listDevicesWithInstalledApps(organizationId)).thenReturn(Set.of(macId));
            when(installedAppQueryService.listInstalledAppVersions(organizationId, Set.of("com.google.Chrome")))
                    .thenReturn(List.of(new DeviceInstalledAppEntry(macId, "com.google.Chrome", "120.0.6099.71")));

            // Act: the organization's Macs are checked.
            List<ComplianceDevicePostureInternal> postures = service.checkDevices(organizationId);

            // Assert: the old list may miss newer CVEs, so the Mac is not called safe.
            ComplianceDeviceRuleResultInternal appVulnerabilities = resultOf(postures.get(0),
                    ComplianceDeviceRuleKey.APP_VULNERABILITIES);
            assertThat(appVulnerabilities.outcome()).isEqualTo(ComplianceDeviceRuleOutcome.UNKNOWN);
            assertThat(appVulnerabilities.missingCveIds()).isEmpty();
        }

        @Test
        @DisplayName("A Mac that listed its apps but none the feed covers passes, one that never listed them is UNKNOWN")
        void macWithoutFeedApps_passesWhileUnlistedMacIsUnknown() {
            // Arrange: the first Mac listed its apps, without Chrome; the second never answered.
            UUID listedMac = UUID.randomUUID();
            UUID silentMac = UUID.randomUUID();
            when(deviceQueryService.listPostureDevices(organizationId)).thenReturn(List.of(
                    aCurrentMac(listedMac, "C02TEST0001"), aCurrentMac(silentMac, "C02TEST0002")));
            when(nvdCveQueryService.listApplicationCves()).thenReturn(List.of(chromeFeed(SIX_HOURS_AGO)));
            when(installedAppQueryService.listDevicesWithInstalledApps(organizationId)).thenReturn(Set.of(listedMac));

            // Act: the organization's Macs are checked.
            List<ComplianceDevicePostureInternal> postures = service.checkDevices(organizationId);

            // Assert: the listed Mac passes, the silent one cannot be judged.
            assertThat(resultOf(postures.get(0), ComplianceDeviceRuleKey.APP_VULNERABILITIES).outcome())
                    .isEqualTo(ComplianceDeviceRuleOutcome.PASS);
            assertThat(resultOf(postures.get(1), ComplianceDeviceRuleKey.APP_VULNERABILITIES).outcome())
                    .isEqualTo(ComplianceDeviceRuleOutcome.UNKNOWN);
        }

        @Test
        @DisplayName("An app filed under several names gets the CVEs of all of them and is UNKNOWN while one is not imported")
        void appUnderSeveralNames_isUnknownWhileOneNameIsNotImported() {
            // Arrange: Zoom is filed under two names, the first imported without a CVE for 6.2.11, the second never
            // imported; the Mac runs Zoom 6.2.11.
            UUID macId = UUID.randomUUID();
            when(deviceQueryService.listPostureDevices(organizationId)).thenReturn(List.of(
                    aCurrentMac(macId, "C02TEST0001")));
            when(nvdCveQueryService.listApplicationCves()).thenReturn(List.of(
                    new NvdApplicationCvesEntry("us.zoom.xos", true, SIX_HOURS_AGO, List.of(new NvdApplicationCveEntry(
                            "CVE-2026-3001", new NvdAffectedVersion(null, null, null, null, "6.0.0")))),
                    new NvdApplicationCvesEntry("us.zoom.xos", false, null, List.of())));
            when(installedAppQueryService.listDevicesWithInstalledApps(organizationId)).thenReturn(Set.of(macId));
            when(installedAppQueryService.listInstalledAppVersions(organizationId, Set.of("us.zoom.xos")))
                    .thenReturn(List.of(new DeviceInstalledAppEntry(macId, "us.zoom.xos", "6.2.11 (43613)")));

            // Act: the organization's Macs are checked.
            List<ComplianceDevicePostureInternal> postures = service.checkDevices(organizationId);

            // Assert: no CVE is found, and the name not yet imported keeps the Mac from passing.
            ComplianceDeviceRuleResultInternal appVulnerabilities = resultOf(postures.get(0),
                    ComplianceDeviceRuleKey.APP_VULNERABILITIES);
            assertThat(appVulnerabilities.outcome()).isEqualTo(ComplianceDeviceRuleOutcome.UNKNOWN);
            assertThat(appVulnerabilities.missingCveIds()).isEmpty();
        }

        @Test
        @DisplayName("The feed and the installed apps are read once for the whole organization, not per Mac")
        void twoMacs_readTheFeedAndAppsOnce() {
            // Arrange: two Macs of the organization.
            when(deviceQueryService.listPostureDevices(organizationId)).thenReturn(List.of(
                    aCurrentMac(UUID.randomUUID(), "C02TEST0001"), aCurrentMac(UUID.randomUUID(), "C02TEST0002")));
            when(nvdCveQueryService.listApplicationCves()).thenReturn(List.of(chromeFeed(SIX_HOURS_AGO)));

            // Act: the organization's Macs are checked.
            service.checkDevices(organizationId);

            // Assert: one read each, the apps asked for by the feed's bundle ids.
            verify(nvdCveQueryService, times(1)).listApplicationCves();
            verify(installedAppQueryService, times(1)).listDevicesWithInstalledApps(organizationId);
            verify(installedAppQueryService, times(1)).listInstalledAppVersions(organizationId,
                    Set.of("com.google.Chrome"));
        }
    }
}
