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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlQueryRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceScore;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceScoreSnapshot;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreSnapshotEventType;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceScoreRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceScoreSnapshotRepository;
import com.korur.oba.apps.kazan.compliance.specification.ComplianceControlSpecification;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Runs the compliance score queries against the Flyway-migrated PostgreSQL schema, because what they
 * protect lives in the database: the display order is the PostgreSQL enum order with the
 * uncategorized controls last, the score row is created without a unique violation when two writers
 * start together, and the PostgreSQL enum and timestamp columns round-trip unchanged. The Spring Data
 * derived queries are also parsed when the application context starts, which this class loads.
 *
 * Each test creates its own organization and removes it in the cleanup (the rows go with it).
 */
class ComplianceScoreRepositoryIT extends ObaIntegrationTest {

    private final UUID organizationId = UUID.randomUUID();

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
    void insertOrganization() {
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                organizationId, "itest org " + organizationId);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM shrine.organizations WHERE id = ?", organizationId);
    }

    private <T> T inTransaction(java.util.function.Supplier<T> action) {
        return new TransactionTemplate(transactionManager).execute(status -> action.get());
    }

    // Numbers stay distinct within an organization, as the unique key on (organization_id, number) requires.
    private int lastNumber;

    private ComplianceControl saveControl(String name, ComplianceControlCategory category, int sortOrder, ComplianceControlStatus status) {
        int number = ++lastNumber;
        return controlRepository.saveAndFlush(ComplianceControl.builder().organizationId(organizationId)
                .number(number).key("KCTL-" + number).name(name).expected("expected").weight(5).sortOrder(sortOrder)
                .category(category).status(status).build());
    }

    @Test
    void insertIfAbsent_calledTwice_insertsOnceAndKeepsTheColumnDefaults() {
        Integer first = inTransaction(() -> complianceScoreRepository.insertIfAbsent(organizationId));
        Integer second = inTransaction(() -> complianceScoreRepository.insertIfAbsent(organizationId));

        assertEquals(1, first);
        assertEquals(0, second);
        ComplianceScore row = complianceScoreRepository.findByOrganizationId(organizationId).orElseThrow();
        assertEquals(0, row.getScorePercentage());
        assertEquals(ComplianceScoreLevel.UNKNOWN, row.getScoreLevel());
        assertEquals(null, row.getLastCalculatedAt());
        assertEquals(1, count("SELECT count(*) FROM kazan.compliance_scores WHERE organization_id = ?", organizationId));
    }

    @Test
    void findByOrganizationIdForUpdate_rowExists_returnsItInsideATransaction() {
        inTransaction(() -> complianceScoreRepository.insertIfAbsent(organizationId));

        Optional<ComplianceScore> locked = inTransaction(() -> complianceScoreRepository.findByOrganizationIdForUpdate(organizationId));

        assertTrue(locked.isPresent());
        assertEquals(organizationId, locked.get().getOrganizationId());
    }

    @Test
    void findByOrganizationIdForUpdate_noRow_isEmpty() {
        assertTrue(inTransaction(() -> complianceScoreRepository.findByOrganizationIdForUpdate(organizationId)).isEmpty());
    }

    @Test
    void scoreRow_savedAndReloaded_keepsPercentageLevelAndCalculationTime() {
        ComplianceScore saved = complianceScoreRepository.saveAndFlush(ComplianceScore.builder().organizationId(organizationId)
                .scorePercentage(61).scoreLevel(ComplianceScoreLevel.LOW)
                .lastCalculatedAt(Instant.parse("2026-11-25T10:00:00Z")).build());

        ComplianceScore reloaded = complianceScoreRepository.findByOrganizationId(organizationId).orElseThrow();

        assertEquals(saved.getId(), reloaded.getId());
        assertEquals(61, reloaded.getScorePercentage());
        assertEquals(ComplianceScoreLevel.LOW, reloaded.getScoreLevel());
        assertEquals(Instant.parse("2026-11-25T10:00:00Z"), reloaded.getLastCalculatedAt());
    }

    @Test
    void listControls_mixedCategories_sortsByEnumOrderThenSortOrderThenNameWithUncategorizedLast() {
        saveControl("z uncategorized", null, 0, ComplianceControlStatus.NOT_STARTED);
        saveControl("b compliance", ComplianceControlCategory.COMPLIANCE, 0, ComplianceControlStatus.NOT_STARTED);
        saveControl("b identity", ComplianceControlCategory.IDENTITY, 1, ComplianceControlStatus.NOT_STARTED);
        saveControl("c identity", ComplianceControlCategory.IDENTITY, 0, ComplianceControlStatus.NOT_STARTED);
        saveControl("a identity", ComplianceControlCategory.IDENTITY, 1, ComplianceControlStatus.NOT_STARTED);
        saveControl("a uncategorized", null, 0, ComplianceControlStatus.NOT_STARTED);

        List<String> names = controlRepository.findByOrganizationIdOrderByCategoryAscSortOrderAscNameAsc(organizationId)
                .stream().map(ComplianceControl::getName).toList();

        assertEquals(List.of("c identity", "a identity", "b identity", "b compliance", "a uncategorized", "z uncategorized"),
                names);
    }

    @Test
    void listControls_statusFilter_returnsOnlyThatStatus() {
        saveControl("one", ComplianceControlCategory.DEVICES, 0, ComplianceControlStatus.IN_PROGRESS);
        saveControl("two", ComplianceControlCategory.DEVICES, 1, ComplianceControlStatus.DONE);

        ComplianceControlQueryRequest query = new ComplianceControlQueryRequest();
        query.setStatus(ComplianceControlStatus.IN_PROGRESS);
        List<ComplianceControl> inProgress = controlRepository
                .findAll(ComplianceControlSpecification.filterBy(organizationId, query));

        assertEquals(List.of("one"), inProgress.stream().map(ComplianceControl::getName).toList());
    }

    @Test
    void saveControl_withoutOutcomeAndStatus_appliesTheDefaults() {
        ComplianceControl saved = saveControl("defaults", null, 0, ComplianceControlStatus.NOT_STARTED);

        ComplianceControl reloaded = controlRepository.findById(saved.getId()).orElseThrow();

        assertEquals(ComplianceControlOutcome.TODO, reloaded.getOutcome());
        assertEquals(ComplianceControlStatus.NOT_STARTED, reloaded.getStatus());
        assertNotNull(reloaded.getCreatedAt());
    }

    @Test
    void existsByName_sameAndOtherControl_distinguishesTheEditedControl() {
        ComplianceControl first = saveControl("taken", null, 0, ComplianceControlStatus.NOT_STARTED);
        ComplianceControl second = saveControl("other", null, 0, ComplianceControlStatus.NOT_STARTED);

        assertTrue(controlRepository.existsByOrganizationIdAndName(organizationId, "taken"));
        assertFalse(controlRepository.existsByOrganizationIdAndNameAndIdNot(organizationId, "taken", first.getId()));
        assertTrue(controlRepository.existsByOrganizationIdAndNameAndIdNot(organizationId, "taken", second.getId()));
    }

    @Test
    void snapshotQueries_windowAndCarryIn_returnTheExpectedRows() {
        UUID early = saveSnapshot("2026-11-01T10:00:00Z", 10);
        UUID middle = saveSnapshot("2026-11-10T10:00:00Z", 20);
        UUID late = saveSnapshot("2026-11-20T10:00:00Z", 30);
        Instant windowStart = Instant.parse("2026-11-10T10:00:00Z");

        List<UUID> inWindow = snapshotRepository
                .findByOrganizationIdAndTakenAtGreaterThanEqualOrderByTakenAtAsc(organizationId, windowStart)
                .stream().map(ComplianceScoreSnapshot::getId).toList();
        Optional<ComplianceScoreSnapshot> carried = snapshotRepository
                .findFirstByOrganizationIdAndTakenAtBeforeOrderByTakenAtDesc(organizationId, windowStart);

        assertEquals(List.of(middle, late), inWindow);
        assertEquals(early, carried.orElseThrow().getId());
    }

    @Test
    void snapshot_saved_keepsScoreEventAndNullablePerformer() {
        UUID id = saveSnapshot("2026-11-10T10:00:00Z", 20);

        ComplianceScoreSnapshot reloaded = snapshotRepository.findById(id).orElseThrow();

        assertEquals(20, reloaded.getScorePercentage());
        assertEquals(ComplianceScoreLevel.CRITICAL, reloaded.getScoreLevel());
        assertEquals(ComplianceScoreSnapshotEventType.CONTROL_CREATED, reloaded.getEventType());
        assertEquals(null, reloaded.getPerformedById());
        assertEquals(Instant.parse("2026-11-10T10:00:00Z"), reloaded.getTakenAt());
    }

    private UUID saveSnapshot(String takenAt, int percentage) {
        return snapshotRepository.saveAndFlush(ComplianceScoreSnapshot.builder().organizationId(organizationId)
                .scorePercentage(percentage).scoreLevel(ComplianceScoreLevel.fromPercentage(percentage))
                .eventType(ComplianceScoreSnapshotEventType.CONTROL_CREATED).takenAt(Instant.parse(takenAt)).build()).getId();
    }
}
