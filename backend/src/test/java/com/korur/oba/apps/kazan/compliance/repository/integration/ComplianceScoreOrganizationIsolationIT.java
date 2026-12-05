package com.korur.oba.apps.kazan.compliance.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlQueryRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceScore;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceScoreSnapshot;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreSnapshotEventType;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceScoreRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceScoreSnapshotRepository;
import com.korur.oba.apps.kazan.compliance.specification.ComplianceControlSpecification;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Runs the compliance score queries with two organizations in one database, because what they protect
 * is the isolation of the score data: an organization lists, finds, counts and trends only its own
 * controls, score row and snapshots, even when both use the same control name, and the score row of one
 * organization is a separate row from the other's.
 *
 * Each test creates its own organizations and removes them in the cleanup (the rows go with them).
 */
class ComplianceScoreOrganizationIsolationIT extends ObaIntegrationTest {

    private static final String NAME = "Multi-factor sign-in";

    private final UUID orgA = UUID.randomUUID();
    private final UUID orgB = UUID.randomUUID();

    @Autowired
    private ComplianceControlRepository controlRepository;

    @Autowired
    private ComplianceScoreRepository complianceScoreRepository;

    @Autowired
    private ComplianceScoreSnapshotRepository snapshotRepository;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void insertOrganizations() {
        for (UUID id : List.of(orgA, orgB)) {
            jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                    id, "itest org " + id);
        }
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM shrine.organizations WHERE id IN (?, ?)", orgA, orgB);
    }

    // Numbers stay distinct within an organization, as the unique key on (organization_id, number) requires.
    private int lastNumber;

    private ComplianceControl saveControl(UUID organizationId, String name, ComplianceControlStatus status) {
        int number = ++lastNumber;
        return controlRepository.saveAndFlush(ComplianceControl.builder().organizationId(organizationId)
                .number(number).key("KCTL-" + number).name(name).expected("expected").weight(5)
                .category(ComplianceControlCategory.DEVICES).status(status).build());
    }

    @Test
    void controls_sameNameInBothOrganizations_areListedAndFoundOnlyInTheirOwn() {
        ComplianceControl controlA = saveControl(orgA, NAME, ComplianceControlStatus.IN_PROGRESS);
        ComplianceControl controlB = saveControl(orgB, NAME, ComplianceControlStatus.IN_PROGRESS);

        assertEquals(List.of(controlA.getId()), controlRepository
                .findByOrganizationIdOrderByCategoryAscSortOrderAscNameAsc(orgA).stream().map(ComplianceControl::getId).toList());
        ComplianceControlQueryRequest query = new ComplianceControlQueryRequest();
        query.setStatus(ComplianceControlStatus.IN_PROGRESS);
        query.setSearch(NAME);
        assertEquals(List.of(controlB.getId()), controlRepository
                .findAll(ComplianceControlSpecification.filterBy(orgB, query))
                .stream().map(ComplianceControl::getId).toList());
        assertTrue(controlRepository.findByIdAndOrganizationId(controlA.getId(), orgA).isPresent());
        assertTrue(controlRepository.findByIdAndOrganizationId(controlA.getId(), orgB).isEmpty());
    }

    @Test
    void existsByName_nameOnlyInOrganizationA_isFalseForB() {
        ComplianceControl controlA = saveControl(orgA, "only a", ComplianceControlStatus.NOT_STARTED);

        assertTrue(controlRepository.existsByOrganizationIdAndName(orgA, "only a"));
        assertFalse(controlRepository.existsByOrganizationIdAndName(orgB, "only a"));
        assertTrue(controlRepository.existsByOrganizationIdAndNameAndIdNot(orgA, "only a", UUID.randomUUID()));
        assertFalse(controlRepository.existsByOrganizationIdAndNameAndIdNot(orgB, "only a", controlA.getId()));
    }

    @Test
    void complianceScoreRow_eachOrganization_getsItsOwnRowAndScore() {
        new TransactionTemplate(transactionManager).execute(status -> {
            complianceScoreRepository.insertIfAbsent(orgA);
            complianceScoreRepository.insertIfAbsent(orgB);
            return null;
        });
        ComplianceScore rowA = complianceScoreRepository.findByOrganizationId(orgA).orElseThrow();
        rowA.setScorePercentage(90);
        rowA.setScoreLevel(ComplianceScoreLevel.MINIMAL);
        complianceScoreRepository.saveAndFlush(rowA);

        ComplianceScore rowB = complianceScoreRepository.findByOrganizationId(orgB).orElseThrow();

        assertEquals(orgB, rowB.getOrganizationId());
        assertEquals(0, rowB.getScorePercentage());
        assertEquals(ComplianceScoreLevel.UNKNOWN, rowB.getScoreLevel());
        assertFalse(rowA.getId().equals(rowB.getId()));
    }

    @Test
    void lockedRow_ofOrganizationA_isNeverTheRowOfB() {
        new TransactionTemplate(transactionManager).execute(status -> complianceScoreRepository.insertIfAbsent(orgA));

        assertTrue(new TransactionTemplate(transactionManager)
                .execute(status -> complianceScoreRepository.findByOrganizationIdForUpdate(orgB)).isEmpty());
    }

    @Test
    void snapshots_sameWindowInBothOrganizations_areReadPerOrganization() {
        Instant takenAt = Instant.parse("2026-11-10T10:00:00Z");
        UUID snapshotA = saveSnapshot(orgA, takenAt, 20);
        UUID snapshotB = saveSnapshot(orgB, takenAt, 70);
        Instant from = takenAt.minusSeconds(60);
        Instant before = takenAt.plusSeconds(60);

        assertEquals(List.of(snapshotA), snapshotRepository
                .findByOrganizationIdAndTakenAtGreaterThanEqualOrderByTakenAtAsc(orgA, from).stream()
                .map(ComplianceScoreSnapshot::getId).toList());
        assertEquals(snapshotB, snapshotRepository
                .findFirstByOrganizationIdAndTakenAtBeforeOrderByTakenAtDesc(orgB, before).orElseThrow().getId());
        assertEquals(70, snapshotRepository
                .findFirstByOrganizationIdAndTakenAtBeforeOrderByTakenAtDesc(orgB, before).orElseThrow()
                .getScorePercentage());
    }

    @Test
    void organizationDeleted_removesItsControlsScoreAndSnapshotsOnly() {
        saveControl(orgA, NAME, ComplianceControlStatus.NOT_STARTED);
        saveControl(orgB, NAME, ComplianceControlStatus.NOT_STARTED);
        new TransactionTemplate(transactionManager).execute(status -> complianceScoreRepository.insertIfAbsent(orgA));
        new TransactionTemplate(transactionManager).execute(status -> complianceScoreRepository.insertIfAbsent(orgB));
        saveSnapshot(orgA, Instant.parse("2026-11-10T10:00:00Z"), 20);
        saveSnapshot(orgB, Instant.parse("2026-11-10T10:00:00Z"), 20);

        jdbc.update("DELETE FROM shrine.organizations WHERE id = ?", orgA);

        assertEquals(0, count("SELECT count(*) FROM kazan.compliance_controls WHERE organization_id = ?", orgA));
        assertEquals(0, count("SELECT count(*) FROM kazan.compliance_scores WHERE organization_id = ?", orgA));
        assertEquals(0, count("SELECT count(*) FROM kazan.compliance_score_snapshots WHERE organization_id = ?", orgA));
        assertEquals(1, count("SELECT count(*) FROM kazan.compliance_controls WHERE organization_id = ?", orgB));
        assertEquals(1, count("SELECT count(*) FROM kazan.compliance_scores WHERE organization_id = ?", orgB));
        assertEquals(1, count("SELECT count(*) FROM kazan.compliance_score_snapshots WHERE organization_id = ?", orgB));
    }

    private UUID saveSnapshot(UUID organizationId, Instant takenAt, int percentage) {
        return snapshotRepository.saveAndFlush(ComplianceScoreSnapshot.builder().organizationId(organizationId)
                .scorePercentage(percentage).scoreLevel(ComplianceScoreLevel.fromPercentage(percentage))
                .eventType(ComplianceScoreSnapshotEventType.CONTROL_CREATED).takenAt(takenAt).build()).getId();
    }
}
