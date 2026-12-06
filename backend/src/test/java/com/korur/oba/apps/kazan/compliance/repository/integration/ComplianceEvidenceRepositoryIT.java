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
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 3. Java SDK
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceEvidenceRepository;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Saves and loads evidence and its control links against the Flyway-migrated PostgreSQL
 * schema: the type and the dates round-trip, delete is soft, the link query reads the
 * controls with their fields, and the checks of the migration refuse rows that break
 * their rules.
 *
 * Each test creates its own organization and removes it in the cleanup (the rows go with it).
 */
class ComplianceEvidenceRepositoryIT extends ObaIntegrationTest {

    private final UUID organizationId = UUID.randomUUID();

    @Autowired
    private ComplianceEvidenceRepository evidenceRepository;

    @Autowired
    private ComplianceControlRepository controlRepository;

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

    private <T> T inTransaction(Supplier<T> action) {
        return new TransactionTemplate(transactionManager).execute(status -> action.get());
    }

    private ComplianceEvidence saveEvidence(int number) {
        return evidenceRepository.saveAndFlush(ComplianceEvidence.builder().organizationId(organizationId)
                .number(number).key("BW-" + number).title("Evidence " + number).type(ComplianceEvidenceType.FILE)
                .collectedAt(LocalDate.of(2026, 12, 1)).validUntil(LocalDate.of(2027, 12, 1)).build());
    }

    private ComplianceControl saveControl(int number) {
        return controlRepository.saveAndFlush(ComplianceControl.builder().organizationId(organizationId)
                .number(number).key("KCTL-" + number).name("Control " + number).expected("expected").weight(5)
                .status(ComplianceControlStatus.DONE).build());
    }

    @Test
    void evidence_savedAndLoaded_roundTripsTypeAndDates() {
        ComplianceEvidence saved = inTransaction(() -> saveEvidence(1));

        Optional<ComplianceEvidence> loaded = evidenceRepository.findByIdAndOrganizationId(saved.getId(),
                organizationId);

        assertTrue(loaded.isPresent());
        assertEquals("BW-1", loaded.get().getKey());
        assertEquals(ComplianceEvidenceType.FILE, loaded.get().getType());
        assertEquals(LocalDate.of(2026, 12, 1), loaded.get().getCollectedAt());
        assertEquals(LocalDate.of(2027, 12, 1), loaded.get().getValidUntil());
        assertNull(loaded.get().getTicket());
        assertNull(loaded.get().getCollectedBy());
        assertTrue(evidenceRepository.findByIdAndOrganizationId(saved.getId(), UUID.randomUUID()).isEmpty());
    }

    @Test
    void evidence_deleted_isSoftDeleted() {
        ComplianceEvidence saved = inTransaction(() -> saveEvidence(1));

        inTransaction(() -> {
            evidenceRepository.delete(evidenceRepository.findByIdAndOrganizationId(saved.getId(), organizationId)
                    .get());
            return null;
        });

        assertTrue(evidenceRepository.findByIdAndOrganizationId(saved.getId(), organizationId).isEmpty());
        assertEquals(Boolean.TRUE, jdbc.queryForObject("SELECT deleted FROM kazan.compliance_evidence WHERE id = ?",
                Boolean.class, saved.getId()));
    }

    @Test
    void evidence_ticketTypeWithoutTicket_isRefusedByTheDatabase() {
        assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() ->
                evidenceRepository.saveAndFlush(ComplianceEvidence.builder().organizationId(organizationId)
                        .number(1).key("BW-1").title("Ticket").type(ComplianceEvidenceType.TICKET)
                        .collectedAt(LocalDate.of(2026, 12, 1)).build())));
    }

    @Test
    void evidence_validUntilBeforeCollectedAt_isRefusedByTheDatabase() {
        assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() ->
                evidenceRepository.saveAndFlush(ComplianceEvidence.builder().organizationId(organizationId)
                        .number(1).key("BW-1").title("File").type(ComplianceEvidenceType.FILE)
                        .collectedAt(LocalDate.of(2026, 12, 1)).validUntil(LocalDate.of(2026, 11, 30)).build())));
    }

    @Test
    void controlLinks_savedThroughTheCollection_carryTheControl() {
        ComplianceEvidence evidence = inTransaction(() -> saveEvidence(1));
        ComplianceControl control = inTransaction(() -> saveControl(1));
        inTransaction(() -> {
            ComplianceEvidence managed = evidenceRepository.findByIdAndOrganizationId(evidence.getId(),
                    organizationId).get();
            managed.getControls().add(controlRepository.getReferenceById(control.getId()));
            return evidenceRepository.saveAndFlush(managed);
        });

        List<ComplianceControlLinkProjection> links = evidenceRepository.findControlLinksByEvidenceIds(
                organizationId, List.of(evidence.getId()));

        assertEquals(1, links.size());
        assertEquals(evidence.getId(), links.get(0).getOwnerId());
        assertEquals(control.getId(), links.get(0).getControlId());
        assertEquals("KCTL-1", links.get(0).getControlKey());
        assertTrue(evidenceRepository.findControlLinksByEvidenceIds(UUID.randomUUID(), List.of(evidence.getId()))
                .isEmpty());
    }

    @Test
    void controlDelete_removesItsEvidenceLinks() {
        ComplianceEvidence evidence = inTransaction(() -> saveEvidence(1));
        ComplianceControl control = inTransaction(() -> saveControl(1));
        inTransaction(() -> {
            ComplianceEvidence managed = evidenceRepository.findByIdAndOrganizationId(evidence.getId(),
                    organizationId).get();
            managed.getControls().add(controlRepository.getReferenceById(control.getId()));
            return evidenceRepository.saveAndFlush(managed);
        });

        jdbc.update("DELETE FROM kazan.compliance_controls WHERE id = ?", control.getId());

        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM kazan.compliance_evidence_controls "
                + "WHERE evidence_id = ?", Integer.class, evidence.getId()));
    }
}
