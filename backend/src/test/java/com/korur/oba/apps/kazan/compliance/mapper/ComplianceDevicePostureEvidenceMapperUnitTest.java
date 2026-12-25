package com.korur.oba.apps.kazan.compliance.mapper;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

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
import com.korur.oba.apps.kazan.compliance.dto.embedded.ComplianceDevicePostureBaselineEntry;
import com.korur.oba.apps.kazan.compliance.dto.embedded.ComplianceDevicePostureRuleEntry;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceObservationInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDevicePostureInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceRuleResultInternal;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDevicePostureSnapshot;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleKey;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.time.BusinessCalendar;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;

/**
 * Pins the snapshot and the evidence of one Mac's check: every rule keeps its outcome and the value it was judged on,
 * the baseline is copied value by value, and the evidence cites the snapshot with a title and a table that show the
 * check on the control.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@DisplayName("Putting together the snapshot and the evidence of a device check")
class ComplianceDevicePostureEvidenceMapperUnitTest {

    // The moment of the check, after 21:00 UTC: already 22 December in Istanbul while still 21 December in UTC, so
    // the collection day proves the business day is taken in the team's zone.
    private static final Instant CHECKED_AT = Instant.parse("2026-12-21T22:00:00Z");

    // The Mac's last check-in, an hour before the check.
    private static final Instant LAST_CHECK_IN = Instant.parse("2026-12-21T21:00:00Z");

    // A weakened baseline: FileVault not required, firewall off.
    private static final DeviceBaselineEntry BASELINE = new DeviceBaselineEntry(false, false, 600, 10, 7, "15.0",
            false);

    private final UUID organizationId = UUID.randomUUID();

    private final BusinessCalendar businessCalendar = new BusinessCalendar(Clock.fixed(CHECKED_AT, ZoneOffset.UTC));

    private final ComplianceDevicePostureEvidenceMapper mapper =
            new ComplianceDevicePostureEvidenceMapper(businessCalendar, mock(LoggingService.class));

    /**
     * A Mac with FileVault off, the firewall on, macOS 15.2, SIP on, Gatekeeper unreported, two profiles, and one
     * result per rule key.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    private ComplianceDevicePostureInternal aCheckedMac(UUID deviceId) {
        List<ComplianceDeviceRuleResultInternal> results = new ArrayList<>();
        for (ComplianceDeviceRuleKey ruleKey : ComplianceDeviceRuleKey.values()) {
            results.add(new ComplianceDeviceRuleResultInternal(ruleKey, ComplianceDeviceRuleOutcome.PASS));
        }
        results.set(ComplianceDeviceRuleKey.FILEVAULT.ordinal(),
                new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.FILEVAULT,
                        ComplianceDeviceRuleOutcome.FAIL));
        results.set(ComplianceDeviceRuleKey.GATEKEEPER.ordinal(),
                new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.GATEKEEPER,
                        ComplianceDeviceRuleOutcome.UNKNOWN));
        return ComplianceDevicePostureInternal.builder()
                .deviceId(deviceId)
                .serialNumber("C02TEST0001")
                .results(results)
                .observation(new ComplianceDeviceObservationInternal(false, true, "15.2",
                        Set.of("com.korur.wifi", "com.korur.baseline"), true, null, LAST_CHECK_IN, true))
                .baseline(BASELINE)
                .checkedAt(CHECKED_AT)
                .build();
    }

    /**
     * The value the snapshot observed for one rule.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    private static String observedFor(ComplianceDevicePostureSnapshot snapshot, ComplianceDeviceRuleKey ruleKey) {
        return snapshot.getResults().get(ruleKey.ordinal()).observed();
    }

    @Nested
    @DisplayName("Building the snapshot of a check")
    class ToSnapshot {

        @Test
        @DisplayName("The snapshot names the Mac, the moment, every outcome and the six baseline values")
        void checkedMac_isRecordedWithItsOutcomesAndBaseline() {
            // Arrange
            UUID deviceId = UUID.randomUUID();

            // Act
            ComplianceDevicePostureSnapshot snapshot = mapper.toSnapshot(organizationId, aCheckedMac(deviceId));

            // Assert: the Mac and the moment.
            assertThat(snapshot.getOrganizationId()).isEqualTo(organizationId);
            assertThat(snapshot.getDeviceId()).isEqualTo(deviceId);
            assertThat(snapshot.getSerialNumber()).isEqualTo("C02TEST0001");
            assertThat(snapshot.getCheckedAt()).isEqualTo(CHECKED_AT);
            // Assert: one entry per rule, in key order, with its outcome.
            assertThat(snapshot.getResults()).hasSize(ComplianceDeviceRuleKey.values().length);
            assertThat(snapshot.getResults().get(0)).isEqualTo(ComplianceDevicePostureRuleEntry.builder()
                    .ruleKey(ComplianceDeviceRuleKey.FILEVAULT)
                    .outcome(ComplianceDeviceRuleOutcome.FAIL)
                    .observed("false")
                    .build());
            // Assert: the weakened baseline is kept as it was.
            assertThat(snapshot.getBaseline()).isEqualTo(ComplianceDevicePostureBaselineEntry.builder()
                    .fileVaultRequired(false)
                    .firewallEnabled(false)
                    .screenLockSeconds(600)
                    .minimumPasswordLength(10)
                    .updateDeadlineDays(7)
                    .minimumMacosVersion("15.0")
                    .build());
        }

        @Test
        @DisplayName("Each rule keeps the value it read from the Mac; profiles are sorted and an unreported value is null")
        void everyRule_keepsTheValueItWasJudgedOn() {
            // Act
            ComplianceDevicePostureSnapshot snapshot = mapper.toSnapshot(organizationId,
                    aCheckedMac(UUID.randomUUID()));

            // Assert
            assertThat(observedFor(snapshot, ComplianceDeviceRuleKey.FILEVAULT)).isEqualTo("false");
            assertThat(observedFor(snapshot, ComplianceDeviceRuleKey.FILEVAULT_KEY_ESCROW)).isEqualTo("true");
            assertThat(observedFor(snapshot, ComplianceDeviceRuleKey.FIREWALL)).isEqualTo("true");
            assertThat(observedFor(snapshot, ComplianceDeviceRuleKey.OS_UPDATE)).isEqualTo("15.2");
            assertThat(observedFor(snapshot, ComplianceDeviceRuleKey.OS_MINIMUM)).isEqualTo("15.2");
            assertThat(observedFor(snapshot, ComplianceDeviceRuleKey.SIP)).isEqualTo("true");
            assertThat(observedFor(snapshot, ComplianceDeviceRuleKey.GATEKEEPER)).isNull();
            assertThat(observedFor(snapshot, ComplianceDeviceRuleKey.CHECK_IN)).isEqualTo("2026-12-21T21:00:00Z");
            assertThat(observedFor(snapshot, ComplianceDeviceRuleKey.BASELINE_PROFILES))
                    .isEqualTo("com.korur.baseline, com.korur.wifi");
            assertThat(observedFor(snapshot, ComplianceDeviceRuleKey.MACOS_VULNERABILITIES)).isEqualTo("15.2");
            // A PASS of the app rule counted its CVEs, so zero is a real count.
            assertThat(observedFor(snapshot, ComplianceDeviceRuleKey.APP_VULNERABILITIES)).isEqualTo("0");
        }

        @Test
        @DisplayName("The app vulnerability rule keeps how many CVEs the Mac's apps carry")
        void appVulnerabilities_keepTheCountOfOpenCves() {
            // Arrange: a Mac whose apps carry two CVEs.
            ComplianceDevicePostureInternal vulnerableMac = ComplianceDevicePostureInternal.builder()
                    .deviceId(UUID.randomUUID())
                    .serialNumber("C02TEST0003")
                    .results(List.of(new ComplianceDeviceRuleResultInternal(
                            ComplianceDeviceRuleKey.APP_VULNERABILITIES, ComplianceDeviceRuleOutcome.FAIL,
                            List.of("CVE-2026-2001", "CVE-2026-2002"))))
                    .observation(new ComplianceDeviceObservationInternal(null, null, null, null, null, null, null,
                            false))
                    .baseline(BASELINE)
                    .checkedAt(CHECKED_AT)
                    .build();

            // Act
            ComplianceDevicePostureSnapshot snapshot = mapper.toSnapshot(organizationId, vulnerableMac);

            // Assert: the count, not the versions, is the observed value.
            assertThat(snapshot.getResults().getFirst().observed()).isEqualTo("2");
        }

        @Test
        @DisplayName("An UNKNOWN app vulnerability rule counted nothing, so its observed value is null, not zero")
        void unknownAppVulnerabilities_isNull() {
            // Arrange: a Mac whose apps could not be judged.
            ComplianceDevicePostureInternal unjudgedMac = ComplianceDevicePostureInternal.builder()
                    .deviceId(UUID.randomUUID())
                    .serialNumber("C02TEST0004")
                    .results(List.of(new ComplianceDeviceRuleResultInternal(
                            ComplianceDeviceRuleKey.APP_VULNERABILITIES, ComplianceDeviceRuleOutcome.UNKNOWN)))
                    .observation(new ComplianceDeviceObservationInternal(null, null, null, null, null, null, null,
                            false))
                    .baseline(BASELINE)
                    .checkedAt(CHECKED_AT)
                    .build();

            // Act
            ComplianceDevicePostureSnapshot snapshot = mapper.toSnapshot(organizationId, unjudgedMac);

            // Assert
            assertThat(snapshot.getResults().getFirst().observed()).isNull();
        }

        @Test
        @DisplayName("A Mac that never reported its profiles has no observed profiles")
        void unreportedProfiles_areNull() {
            // Arrange: a Mac that reported nothing at all.
            ComplianceDevicePostureInternal silentMac = ComplianceDevicePostureInternal.builder()
                    .deviceId(UUID.randomUUID())
                    .serialNumber("C02TEST0002")
                    .results(List.of(new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.BASELINE_PROFILES,
                            ComplianceDeviceRuleOutcome.UNKNOWN)))
                    .observation(new ComplianceDeviceObservationInternal(null, null, null, null, null, null, null,
                            false))
                    .baseline(BASELINE)
                    .checkedAt(CHECKED_AT)
                    .build();

            // Act
            ComplianceDevicePostureSnapshot snapshot = mapper.toSnapshot(organizationId, silentMac);

            // Assert: the profile rule observed nothing.
            assertThat(snapshot.getResults().getFirst().observed()).isNull();
        }
    }

    @Nested
    @DisplayName("Building the evidence of a stored snapshot")
    class ToEvidence {

        @Test
        @DisplayName("The evidence cites the snapshot, names the Mac and was collected on the business day of the check")
        void storedSnapshot_isCitedByDevicePostureEvidence() {
            // Arrange: the stored snapshot of a check.
            ComplianceDevicePostureSnapshot snapshot = mapper.toSnapshot(organizationId,
                    aCheckedMac(UUID.randomUUID()));
            snapshot.setId(UUID.randomUUID());

            // Act
            ComplianceEvidence evidence = mapper.toEvidence(snapshot);

            // Assert: the snapshot is the only source; no member collected or created it.
            assertThat(evidence.getOrganizationId()).isEqualTo(organizationId);
            assertThat(evidence.getType()).isEqualTo(ComplianceEvidenceType.DEVICE_POSTURE);
            assertThat(evidence.getDevicePostureSnapshotId()).isEqualTo(snapshot.getId());
            assertThat(evidence.getPullRequestShareId()).isNull();
            assertThat(evidence.getTicketId()).isNull();
            assertThat(evidence.getBackupRunId()).isNull();
            assertThat(evidence.getTitle()).isEqualTo("Device posture of Mac C02TEST0001");
            assertThat(evidence.getCollectedAt()).isEqualTo(LocalDate.of(2026, 12, 22));
            assertThat(evidence.getValidUntil()).isNull();
            assertThat(evidence.getCollectedById()).isNull();
            assertThat(evidence.getCreatedById()).isNull();
            assertThat(evidence.getControls()).isEmpty();
        }

        @Test
        @DisplayName("The description lists every rule with its outcome and observed value, then the baseline")
        void description_showsTheRulesAndTheBaseline() {
            // Arrange
            ComplianceDevicePostureSnapshot snapshot = mapper.toSnapshot(organizationId,
                    aCheckedMac(UUID.randomUUID()));

            // Act
            ComplianceEvidence evidence = mapper.toEvidence(snapshot);

            // Assert
            assertThat(evidence.getDescription())
                    .startsWith("Device posture of Mac C02TEST0001, checked at 2026-12-21T22:00:00Z.")
                    .contains("| Rule | Outcome | Observed |")
                    .contains("| FILEVAULT | FAIL | false |")
                    .contains("| GATEKEEPER | UNKNOWN | not reported |")
                    .contains("| CHECK_IN | PASS | 2026-12-21T21:00:00Z |")
                    .endsWith("Checked against the baseline: FileVault required false, firewall enabled false, "
                            + "screen lock after 600 seconds, password length at least 10, update deadline 7 days, "
                            + "minimum macOS 15.0.");
        }

        @Test
        @DisplayName("A pipe in a value the Mac reported is escaped, so it cannot break the table")
        void pipeInReportedValue_isEscaped() {
            // Arrange: a snapshot whose reported version holds a pipe.
            ComplianceDevicePostureSnapshot snapshot = ComplianceDevicePostureSnapshot.builder()
                    .organizationId(organizationId)
                    .serialNumber("C02TEST0001")
                    .checkedAt(CHECKED_AT)
                    .results(List.of(ComplianceDevicePostureRuleEntry.builder()
                            .ruleKey(ComplianceDeviceRuleKey.OS_MINIMUM)
                            .outcome(ComplianceDeviceRuleOutcome.UNKNOWN)
                            .observed("15|2")
                            .build()))
                    .baseline(ComplianceDevicePostureBaselineEntry.builder().minimumMacosVersion("14.0").build())
                    .build();

            // Act
            ComplianceEvidence evidence = mapper.toEvidence(snapshot);

            // Assert
            assertThat(evidence.getDescription()).contains("| OS_MINIMUM | UNKNOWN | 15\\|2 |");
        }

        @Test
        @DisplayName("A line break in a value the Mac reported becomes a space, so the row stays one table row")
        void lineBreakInReportedValue_isReplacedBySpace() {
            // Arrange: a snapshot whose reported version holds a CRLF, a CR, an LF and a pipe.
            ComplianceDevicePostureSnapshot snapshot = ComplianceDevicePostureSnapshot.builder()
                    .organizationId(organizationId)
                    .serialNumber("C02TEST0001")
                    .checkedAt(CHECKED_AT)
                    .results(List.of(ComplianceDevicePostureRuleEntry.builder()
                            .ruleKey(ComplianceDeviceRuleKey.OS_MINIMUM)
                            .outcome(ComplianceDeviceRuleOutcome.UNKNOWN)
                            .observed("a\r\nb\rc\nd|e")
                            .build()))
                    .baseline(ComplianceDevicePostureBaselineEntry.builder().minimumMacosVersion("14.0").build())
                    .build();

            // Act: build the evidence of the snapshot.
            ComplianceEvidence evidence = mapper.toEvidence(snapshot);

            // Assert: the value stays on its row with one space per line break and its pipe escaped.
            assertThat(evidence.getDescription()).contains("\n| OS_MINIMUM | UNKNOWN | a b c d\\|e |\n");
        }
    }
}
