package com.korur.oba.apps.kazan.compliance.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.embedded.ComplianceDevicePostureBaselineEntry;
import com.korur.oba.apps.kazan.compliance.dto.embedded.ComplianceDevicePostureRuleEntry;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDevicePostureSnapshot;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleKey;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceDevicePostureSnapshotRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceEvidenceRepository;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Saves device posture snapshots and the evidence citing them against the Flyway-migrated PostgreSQL schema: the
 * results and the baseline round-trip as JSON, DEVICE_POSTURE evidence needs its snapshot and no other source, every
 * other type refuses one, a snapshot of another organization is refused, a cited snapshot cannot be deleted, and the
 * latest check of each device is found within its organization only, through the index built for that lookup.
 *
 * Bigger picture:
 * Device posture evidence is what an organization shows its auditor for its laptops, so it must cite a real check of
 * its own Macs. Each test creates its own organizations and removes them in the cleanup.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
class ComplianceDevicePostureSnapshotMigrationIT extends ObaIntegrationTest {

    // The organization of this test.
    private final UUID organizationId = UUID.randomUUID();

    // A second organization, whose snapshots the evidence of the first must not cite.
    private final UUID otherOrganizationId = UUID.randomUUID();

    @Autowired
    private ComplianceDevicePostureSnapshotRepository snapshotRepository;

    @Autowired
    private ComplianceEvidenceRepository evidenceRepository;

    // Inserts the organizations and writes rows past the application.
    @Autowired
    private JdbcTemplate jdbc;

    // Runs each step in its own transaction, as a sync would.
    @Autowired
    private PlatformTransactionManager transactionManager;

    /**
     * Inserts the two organizations of this test.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @BeforeEach
    void insertOrganizations() {
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                organizationId, "itest org " + organizationId);
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                otherOrganizationId, "itest org " + otherOrganizationId);
    }

    /**
     * Deletes the two organizations; their evidence and snapshots go with them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM shrine.organizations WHERE id IN (?, ?)", organizationId, otherOrganizationId);
    }

    /**
     * Runs an action in a new transaction and returns its result.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    private <T> T inTransaction(Supplier<T> action) {
        return new TransactionTemplate(transactionManager).execute(status -> action.get());
    }

    /**
     * Saves a snapshot of the given organization: FileVault failed with false observed, a weakened baseline.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    private ComplianceDevicePostureSnapshot aSavedSnapshotOf(UUID owner) {
        return aSavedSnapshotOf(owner, UUID.randomUUID(), Instant.parse("2026-12-21T09:00:00Z"));
    }

    /**
     * Saves a snapshot of the given organization's device at the given check time, shaped as the one above.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private ComplianceDevicePostureSnapshot aSavedSnapshotOf(UUID owner, UUID deviceId, Instant checkedAt) {
        return inTransaction(() -> snapshotRepository.saveAndFlush(ComplianceDevicePostureSnapshot.builder()
                .organizationId(owner)
                .deviceId(deviceId)
                .serialNumber("C02TEST0001")
                .checkedAt(checkedAt)
                .results(List.of(ComplianceDevicePostureRuleEntry.builder()
                        .ruleKey(ComplianceDeviceRuleKey.FILEVAULT)
                        .outcome(ComplianceDeviceRuleOutcome.FAIL)
                        .observed("false")
                        .build()))
                .baseline(ComplianceDevicePostureBaselineEntry.builder()
                        .fileVaultRequired(false)
                        .firewallEnabled(true)
                        .screenLockSeconds(300)
                        .minimumPasswordLength(12)
                        .updateDeadlineDays(14)
                        .minimumMacosVersion("14.0")
                        .build())
                .build()));
    }

    /**
     * Builds, without saving, evidence number 1 of the given type that cites the snapshot.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    private ComplianceEvidence anUnsavedEvidence(ComplianceEvidenceType type, UUID snapshotId) {
        return ComplianceEvidence.builder().organizationId(organizationId).number(1).key("KEVD-1")
                .title("Device posture of Mac C02TEST0001").type(type).devicePostureSnapshotId(snapshotId)
                .collectedAt(LocalDate.of(2026, 12, 21)).build();
    }

    @Nested
    @DisplayName("Saving and loading a snapshot and its evidence")
    class SaveAndLoad {

        @Test
        @DisplayName("A snapshot keeps its results and baseline, and DEVICE_POSTURE evidence keeps the snapshot it cites")
        void snapshotAndEvidence_roundTrip() {
            // Arrange: a saved snapshot of the organization with one failed rule and a weakened baseline.
            ComplianceDevicePostureSnapshot snapshot = aSavedSnapshotOf(organizationId);

            // Act: save DEVICE_POSTURE evidence citing it, then load both back.
            ComplianceEvidence evidence = inTransaction(() -> evidenceRepository.saveAndFlush(
                    anUnsavedEvidence(ComplianceEvidenceType.DEVICE_POSTURE, snapshot.getId())));
            ComplianceDevicePostureSnapshot loaded = snapshotRepository.findById(snapshot.getId()).orElseThrow();
            ComplianceEvidence loadedEvidence = evidenceRepository
                    .findByIdAndOrganizationId(evidence.getId(), organizationId).orElseThrow();

            // Assert: the results, the baseline and the check time survive the JSON columns, and the evidence still
            // cites the snapshot.
            assertThat(loaded.getResults()).containsExactly(snapshot.getResults().getFirst());
            assertThat(loaded.getBaseline()).isEqualTo(snapshot.getBaseline());
            assertThat(loaded.getCheckedAt()).isEqualTo(Instant.parse("2026-12-21T09:00:00Z"));
            assertThat(loadedEvidence.getType()).isEqualTo(ComplianceEvidenceType.DEVICE_POSTURE);
            assertThat(loadedEvidence.getDevicePostureSnapshotId()).isEqualTo(snapshot.getId());
        }
    }

    @Nested
    @DisplayName("Refusing device posture evidence that breaks its source rules")
    class SourceRules {

        @Test
        @DisplayName("DEVICE_POSTURE evidence without a snapshot is refused")
        void devicePostureWithoutSnapshot_isRefusedByTheDatabase() {
            // Act and Assert: DEVICE_POSTURE evidence that cites no snapshot is refused by the type check.
            assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() ->
                    evidenceRepository.saveAndFlush(anUnsavedEvidence(ComplianceEvidenceType.DEVICE_POSTURE, null))));
        }

        @Test
        @DisplayName("A file never claims a source, so file evidence citing a snapshot is refused")
        void fileWithASnapshot_isRefusedByTheDatabase() {
            // Arrange: a snapshot of the organization that file evidence will wrongly cite.
            ComplianceDevicePostureSnapshot snapshot = aSavedSnapshotOf(organizationId);

            // Act and Assert: file evidence citing the snapshot is refused by the type check.
            assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() ->
                    evidenceRepository.saveAndFlush(anUnsavedEvidence(ComplianceEvidenceType.FILE,
                            snapshot.getId()))));
        }

        @Test
        @DisplayName("Evidence cannot cite another organization's snapshot, even when written past every application check")
        void snapshotOfAnotherOrganization_isRefusedByTheDatabase() {
            // Arrange: a snapshot that belongs to the other organization.
            ComplianceDevicePostureSnapshot snapshot = aSavedSnapshotOf(otherOrganizationId);

            // Act and Assert: evidence of this organization citing it, inserted past the application, is refused by
            // the composite foreign key.
            assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                    INSERT INTO kazan.compliance_evidence (organization_id, number, key, title, type,
                        device_posture_snapshot_id, collected_at)
                    VALUES (?, 1, 'KEVD-1', 'Device posture', 'DEVICE_POSTURE', ?, DATE '2026-12-21')
                    """, organizationId, snapshot.getId()));
        }

        @Test
        @DisplayName("A snapshot that evidence cites cannot be deleted")
        void citedSnapshot_cannotBeDeleted() {
            // Arrange: a snapshot of the organization that DEVICE_POSTURE evidence cites.
            ComplianceDevicePostureSnapshot snapshot = aSavedSnapshotOf(organizationId);
            inTransaction(() -> evidenceRepository.saveAndFlush(
                    anUnsavedEvidence(ComplianceEvidenceType.DEVICE_POSTURE, snapshot.getId())));

            // Act and Assert: deleting the cited snapshot is refused, so the evidence keeps its source.
            assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                    "DELETE FROM kazan.compliance_device_posture_snapshots WHERE id = ?", snapshot.getId()));
        }

        @Test
        @DisplayName("A blank serial number is refused")
        void blankSerialNumber_isRefusedByTheDatabase() {
            // Act and Assert: a snapshot whose serial number is only a space is refused by the serial number check.
            assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                    INSERT INTO kazan.compliance_device_posture_snapshots (organization_id, device_id, serial_number,
                        checked_at, results, baseline)
                    VALUES (?, ?, ' ', now(), '[]'::jsonb, '{}'::jsonb)
                    """, organizationId, UUID.randomUUID()));
        }
    }

    @Nested
    @DisplayName("Finding the latest check of each device")
    class FindLatestByDeviceIds {

        @Test
        @DisplayName("Only the latest snapshot of each of the organization's devices is found, never one of another "
                + "organization")
        void ownAndOtherOrganizationSnapshots_findOwnLatestOnly() {
            // Arrange: two checks of the organization's device, and a later one of another organization under the
            // same device id.
            UUID deviceId = UUID.randomUUID();
            aSavedSnapshotOf(organizationId, deviceId, Instant.parse("2026-12-20T09:00:00Z"));
            ComplianceDevicePostureSnapshot latest = aSavedSnapshotOf(organizationId, deviceId,
                    Instant.parse("2026-12-21T09:00:00Z"));
            aSavedSnapshotOf(otherOrganizationId, deviceId, Instant.parse("2026-12-22T09:00:00Z"));

            // Act: find the latest checks of that device and of one never checked.
            List<ComplianceDevicePostureSnapshot> found = snapshotRepository.findLatestByDeviceIds(organizationId,
                    List.of(deviceId, UUID.randomUUID()));

            // Assert: only the organization's latest check of its device.
            assertThat(found).extracting(ComplianceDevicePostureSnapshot::getId).containsExactly(latest.getId());
        }

        @Test
        @DisplayName("Another organization's snapshot of a device is never found for the organization")
        void otherOrganizationSnapshotOnly_findsNothing() {
            // Arrange: only another organization has checked the device.
            ComplianceDevicePostureSnapshot foreign = aSavedSnapshotOf(otherOrganizationId);

            // Act: the organization asks for that device.
            List<ComplianceDevicePostureSnapshot> found = snapshotRepository.findLatestByDeviceIds(organizationId,
                    List.of(foreign.getDeviceId()));

            // Assert: nothing.
            assertThat(found).isEmpty();
        }

        @Test
        @DisplayName("No device id finds no snapshot")
        void noDeviceIds_findNothing() {
            // Arrange: a snapshot of the organization.
            aSavedSnapshotOf(organizationId);

            // Act: find the latest checks of no device.
            List<ComplianceDevicePostureSnapshot> found = snapshotRepository.findLatestByDeviceIds(organizationId,
                    List.of());

            // Assert: none.
            assertThat(found).isEmpty();
        }

        @Test
        @DisplayName("The latest check is read through the organization, device and check time index, and the "
                + "organization-only index is gone")
        void snapshotIndexes_serveTheLatestCheckLookup() {
            // Act: read the indexes of the snapshot table.
            List<String> indexes = jdbc.queryForList("SELECT indexname FROM pg_indexes WHERE schemaname = 'kazan' "
                    + "AND tablename = 'compliance_device_posture_snapshots'", String.class);

            // Assert: the composite index exists and the index it replaces does not.
            assertThat(indexes).contains("compliance_device_posture_snapshots_org_device_checked_idx")
                    .doesNotContain("compliance_device_posture_snapshots_organization_id_idx");
        }
    }
}
