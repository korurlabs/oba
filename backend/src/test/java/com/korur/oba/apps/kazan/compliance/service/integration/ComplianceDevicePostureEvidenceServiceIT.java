package com.korur.oba.apps.kazan.compliance.service.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceObservationInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDevicePostureInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceRuleResultInternal;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleKey;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleOutcome;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDevicePostureEvidenceService;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Records a device check against the real schema: the snapshot and its DEVICE_POSTURE evidence are stored, the
 * evidence takes the next key of the evidence counter and proves exactly the organization's DEVICES controls, never a
 * control of another category or another organization.
 *
 * Bigger picture:
 * This is what makes a check visible on a DEVICES control, through the evidence list of that control. Each test
 * creates its own organizations and removes them in the cleanup.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@DisplayName("Recording device checks as evidence, against the database")
class ComplianceDevicePostureEvidenceServiceIT extends ObaIntegrationTest {

    // The organization of this test.
    private final UUID organizationId = UUID.randomUUID();

    // A second organization, whose DEVICES control the evidence must not prove.
    private final UUID otherOrganizationId = UUID.randomUUID();

    @Autowired
    private ComplianceDevicePostureEvidenceService devicePostureEvidenceService;

    @Autowired
    private ComplianceControlRepository controlRepository;

    // Inserts the organizations and reads what the service stored.
    @Autowired
    private JdbcTemplate jdbc;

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
     * Deletes the two organizations; controls, evidence, snapshots and key sequences go with them.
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
     * Saves a control of the organization in the category, with the given number.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    private ComplianceControl aSavedControl(UUID owner, int number, ComplianceControlCategory category) {
        return controlRepository.saveAndFlush(ComplianceControl.builder().organizationId(owner)
                .number(number).key("KCTL-" + number).name("Control " + number).expected("expected").weight(5)
                .status(ComplianceControlStatus.DONE).category(category).build());
    }

    /**
     * A Mac of the organization that failed FileVault, checked against the default baseline.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    private static ComplianceDevicePostureInternal aCheckedMac() {
        return ComplianceDevicePostureInternal.builder()
                .deviceId(UUID.randomUUID())
                .serialNumber("C02TEST0001")
                .results(List.of(new ComplianceDeviceRuleResultInternal(ComplianceDeviceRuleKey.FILEVAULT,
                        ComplianceDeviceRuleOutcome.FAIL)))
                .observation(new ComplianceDeviceObservationInternal(false, true, "15.2", null, true, null,
                        Instant.parse("2026-12-21T08:00:00Z"), false))
                .baseline(new DeviceBaselineEntry(true, true, 300, 12, 14, "14.0", true))
                .checkedAt(Instant.parse("2026-12-21T09:00:00Z"))
                .build();
    }

    @Nested
    @DisplayName("Recording the checks of an organization's Macs")
    class RecordPostures {

        @Test
        @DisplayName("A check is stored as a snapshot and evidence that proves exactly the organization's DEVICES controls")
        void check_provesExactlyTheDevicesControlsOfTheOrganization() {
            // Arrange: two DEVICES controls, one other control, and a DEVICES control of another organization.
            ComplianceControl laptops = aSavedControl(organizationId, 1, ComplianceControlCategory.DEVICES);
            ComplianceControl encryption = aSavedControl(organizationId, 2, ComplianceControlCategory.DEVICES);
            aSavedControl(organizationId, 3, ComplianceControlCategory.APPLICATIONS);
            aSavedControl(otherOrganizationId, 1, ComplianceControlCategory.DEVICES);

            // Act
            devicePostureEvidenceService.recordPostures(organizationId, List.of(aCheckedMac()));

            // Assert: one snapshot with its FileVault result as JSON.
            String results = jdbc.queryForObject("SELECT results::text FROM kazan.compliance_device_posture_snapshots "
                    + "WHERE organization_id = ?", String.class, organizationId);
            assertThat(results).contains("\"ruleKey\": \"FILEVAULT\"").contains("\"outcome\": \"FAIL\"")
                    .contains("\"observed\": \"false\"");
            // Assert: one DEVICE_POSTURE evidence item with the first key, citing that snapshot.
            String key = jdbc.queryForObject("SELECT e.key FROM kazan.compliance_evidence e "
                    + "JOIN kazan.compliance_device_posture_snapshots s ON s.id = e.device_posture_snapshot_id "
                    + "WHERE e.organization_id = ? AND e.type::text = 'DEVICE_POSTURE'", String.class, organizationId);
            assertThat(key).endsWith("-01");
            // Assert: it proves the two DEVICES controls and nothing else.
            List<UUID> provedControls = jdbc.queryForList("SELECT ec.control_id FROM kazan.compliance_evidence_controls ec "
                    + "JOIN kazan.compliance_evidence e ON e.id = ec.evidence_id WHERE e.organization_id = ?",
                    UUID.class, organizationId);
            assertThat(provedControls).containsExactlyInAnyOrder(laptops.getId(), encryption.getId());
        }

        @Test
        @DisplayName("A second check records new evidence with the next key, keeping the first")
        void secondCheck_recordsNewEvidenceWithTheNextKey() {
            // Arrange
            aSavedControl(organizationId, 1, ComplianceControlCategory.DEVICES);
            devicePostureEvidenceService.recordPostures(organizationId, List.of(aCheckedMac()));

            // Act
            devicePostureEvidenceService.recordPostures(organizationId, List.of(aCheckedMac()));

            // Assert
            List<Integer> numbers = jdbc.queryForList("SELECT number FROM kazan.compliance_evidence "
                    + "WHERE organization_id = ? ORDER BY number", Integer.class, organizationId);
            assertThat(numbers).containsExactly(1, 2);
        }
    }
}
