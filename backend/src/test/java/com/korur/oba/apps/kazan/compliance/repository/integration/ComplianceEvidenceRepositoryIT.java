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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

// 4. Internal
import com.korur.oba.apps.kazan.backup.repository.BackupRunRepository;
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceQueryRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceEvidenceRepository;
import com.korur.oba.apps.kazan.compliance.specification.ComplianceEvidenceSpecification;
import com.korur.oba.apps.kazan.pullrequest.repository.PullRequestShareRepository;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Saves and loads evidence and its control links against the Flyway-migrated PostgreSQL
 * schema: the type, the dates and the sources round-trip, a delete is soft and leaves
 * the row, its number and its control links in place while every read leaves the
 * evidence out, the link query reads the controls with their fields, the checks and the
 * composite source keys of the migration refuse rows that break their rules, a backup
 * source whose run is evidence cannot be deleted, and an organization delete removes its
 * evidence together with the sources it points to.
 *
 * Each test creates its own organization and removes it in the cleanup (the rows go with it).
 */
class ComplianceEvidenceRepositoryIT extends ObaIntegrationTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID otherOrganizationId = UUID.randomUUID();
    private final UUID authorId = UUID.randomUUID();

    @Autowired
    private ComplianceEvidenceRepository evidenceRepository;

    @Autowired
    private ComplianceControlRepository controlRepository;

    @Autowired
    private BackupRunRepository backupRunRepository;

    @Autowired
    private PullRequestShareRepository shareRepository;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void insertOrganizations() {
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                organizationId, "itest org " + organizationId);
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                otherOrganizationId, "itest org " + otherOrganizationId);
        jdbc.update("INSERT INTO shrine.users (id, email, first_name, last_name) VALUES (?, ?, ?, ?)",
                authorId, "author-" + authorId + "@example.com", "Ada", "Lovelace");
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM shrine.organizations WHERE id IN (?, ?)", organizationId, otherOrganizationId);
        jdbc.update("DELETE FROM shrine.users WHERE id = ?", authorId);
    }

    private <T> T inTransaction(Supplier<T> action) {
        return new TransactionTemplate(transactionManager).execute(status -> action.get());
    }

    private ComplianceEvidence saveEvidence(int number) {
        return evidenceRepository.saveAndFlush(ComplianceEvidence.builder().organizationId(organizationId)
                .number(number).key("KEVD-" + number).title("Evidence " + number).type(ComplianceEvidenceType.FILE)
                .collectedAt(LocalDate.of(2026, 12, 1)).validUntil(LocalDate.of(2027, 12, 1)).build());
    }

    private ComplianceEvidence backupRunEvidence(UUID runId) {
        return ComplianceEvidence.builder().organizationId(organizationId).number(1).key("KEVD-1").title("Backup")
                .type(ComplianceEvidenceType.BACKUP_RUN).backupRun(backupRunRepository.getReferenceById(runId))
                .collectedAt(LocalDate.of(2026, 12, 1)).build();
    }

    private void linkControl(ComplianceEvidence evidence, ComplianceControl control) {
        inTransaction(() -> {
            ComplianceEvidence managed = evidenceRepository.findByIdAndOrganizationId(evidence.getId(),
                    organizationId).get();
            managed.getControls().add(controlRepository.getReferenceById(control.getId()));
            return evidenceRepository.saveAndFlush(managed);
        });
    }

    /**
     * Inserts an Azure connection with a listed subscription, a backup source on it and
     * one run of that source, all of the organization, and returns the run's ID.
     */
    private UUID insertRun(UUID owner) {
        UUID connectionId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO shrine.azure_connections (id, name, tenant_id, client_id, subject, status, organization_id)
                VALUES (?, ?, ?, ?, ?, 'CONNECTED'::shrine_azure_connection_status_enum, ?)
                """, connectionId, "Connection " + connectionId, UUID.randomUUID(), UUID.randomUUID(),
                "subject-" + connectionId, owner);
        UUID subscriptionId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO shrine.azure_connection_subscriptions (subscription_id, display_name, state, connection_id)
                VALUES (?, 'Production', 'Enabled', ?)
                """, subscriptionId, connectionId);
        UUID sourceId = UUID.randomUUID();
        String server = "srv-" + sourceId.toString().substring(0, 8);
        jdbc.update("""
                INSERT INTO kazan.backup_sources (id, organization_id, connection_id, system, resource_id,
                    subscription_id, resource_group, server_name, name)
                VALUES (?, ?, ?, 'AZURE_POSTGRESQL_FLEXIBLE'::kazan_backup_system_enum, ?, ?, 'prod', ?, ?)
                """, sourceId, owner, connectionId, "/subscriptions/" + subscriptionId
                + "/resourceGroups/prod/providers/Microsoft.DBforPostgreSQL/flexibleServers/" + server,
                subscriptionId, server, "Source " + server);
        UUID runId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.backup_runs (id, organization_id, source_id, external_name, kind, completed_at,
                    synced_at)
                VALUES (?, ?, ?, 'run-1', 'FULL'::kazan_backup_run_kind_enum, now(), now())
                """, runId, owner, sourceId);
        return runId;
    }

    /** Inserts an open pull request share of the organization and returns its ID. */
    private UUID insertShare(UUID owner) {
        UUID shareId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.pull_request_shares (id, organization_id, author_id, github_repository_id,
                    repository_full_name, number, title, github_author_login, head_ref, base_ref, status)
                VALUES (?, ?, ?, 1, 'acme/app', 7, 'A change', 'octo', 'feature', 'main',
                    'OPEN'::kazan_pull_request_share_status_enum)
                """, shareId, owner, authorId);
        return shareId;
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
        assertEquals("KEVD-1", loaded.get().getKey());
        assertEquals(ComplianceEvidenceType.FILE, loaded.get().getType());
        assertEquals(LocalDate.of(2026, 12, 1), loaded.get().getCollectedAt());
        assertEquals(LocalDate.of(2027, 12, 1), loaded.get().getValidUntil());
        assertNull(loaded.get().getTicket());
        assertNull(loaded.get().getCollectedBy());
        assertTrue(evidenceRepository.findByIdAndOrganizationId(saved.getId(), UUID.randomUUID()).isEmpty());
    }

    /**
     * Saves a live and a deleted evidence item, both linked to the control, and returns
     * the deleted one; the live one is KEVD-2.
     */
    private ComplianceEvidence saveLiveAndDeletedEvidence(ComplianceControl control) {
        ComplianceEvidence deleted = inTransaction(() -> saveEvidence(1));
        ComplianceEvidence live = inTransaction(() -> saveEvidence(2));
        linkControl(deleted, control);
        linkControl(live, control);
        deleteEvidence(deleted);
        return deleted;
    }

    private void deleteEvidence(ComplianceEvidence evidence) {
        evidenceRepository.deleteByIdWithoutRelations(evidence.getId());
    }

    private List<String> listedEvidenceKeys(ComplianceEvidenceQueryRequest request) {
        List<String> keys = new ArrayList<>();
        for (ComplianceEvidence evidence : evidenceRepository.findAll(ComplianceEvidenceSpecification.filterBy(
                organizationId, request))) {
            keys.add(evidence.getKey());
        }
        return keys;
    }

    @Test
    void evidence_deleted_keepsItsRowAndControlLinks() {
        ComplianceControl control = inTransaction(() -> saveControl(1));

        ComplianceEvidence deleted = saveLiveAndDeletedEvidence(control);

        assertEquals(Boolean.TRUE, jdbc.queryForObject("SELECT deleted FROM kazan.compliance_evidence WHERE id = ?",
                Boolean.class, deleted.getId()));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM kazan.compliance_evidence_controls "
                + "WHERE evidence_id = ?", Integer.class, deleted.getId()));
    }

    @Test
    void evidence_deleted_isLeftOutOfTheLookupByIdAndTheControlLinks() {
        ComplianceControl control = inTransaction(() -> saveControl(1));
        ComplianceEvidence deleted = saveLiveAndDeletedEvidence(control);
        UUID liveId = evidenceRepository.findAll(ComplianceEvidenceSpecification.filterBy(organizationId,
                new ComplianceEvidenceQueryRequest())).get(0).getId();

        List<ComplianceControlLinkProjection> links = evidenceRepository.findControlLinksByEvidenceIds(organizationId,
                List.of(deleted.getId(), liveId));

        assertTrue(evidenceRepository.findByIdAndOrganizationId(deleted.getId(), organizationId).isEmpty());
        assertEquals(1, links.size());
        assertEquals(liveId, links.get(0).getOwnerId());
    }

    @Test
    void evidence_deleted_isLeftOutOfTheListAndTheEvidenceOfAControl() {
        ComplianceControl control = inTransaction(() -> saveControl(1));
        saveLiveAndDeletedEvidence(control);
        ComplianceEvidenceQueryRequest byKey = new ComplianceEvidenceQueryRequest();
        byKey.setKey("KEVD-1");
        ComplianceEvidenceQueryRequest byControl = new ComplianceEvidenceQueryRequest();
        byControl.setControlId(control.getId());

        assertEquals(List.of("KEVD-2"), listedEvidenceKeys(new ComplianceEvidenceQueryRequest()));
        assertTrue(listedEvidenceKeys(byKey).isEmpty());
        assertEquals(List.of("KEVD-2"), listedEvidenceKeys(byControl));
    }

    @Test
    void evidence_afterADelete_neverGetsTheFreedNumberOrKeyAgain() {
        ComplianceEvidence deleted = inTransaction(() -> saveEvidence(1));
        deleteEvidence(deleted);

        assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() -> saveEvidence(1)));
        ComplianceEvidence next = inTransaction(() -> saveEvidence(2));

        assertEquals(2, next.getNumber());
        assertEquals("KEVD-2", evidenceRepository.findByIdAndOrganizationId(next.getId(), organizationId).get()
                .getKey());
    }

    @Test
    void evidence_ofABackupRun_roundTripsTheRun() {
        UUID runId = insertRun(organizationId);

        ComplianceEvidence saved = inTransaction(() -> evidenceRepository.saveAndFlush(backupRunEvidence(runId)));

        ComplianceEvidence loaded = evidenceRepository.findByIdAndOrganizationId(saved.getId(), organizationId).get();
        assertEquals(runId, loaded.getBackupRun().getId());
        assertEquals("run-1", loaded.getBackupRun().getExternalName());
    }

    @Test
    void evidence_ofAPullRequestShare_roundTripsTheShare() {
        UUID shareId = insertShare(organizationId);

        ComplianceEvidence saved = inTransaction(() -> evidenceRepository.saveAndFlush(ComplianceEvidence.builder()
                .organizationId(organizationId).number(1).key("KEVD-1").title("Pull request")
                .type(ComplianceEvidenceType.PULL_REQUEST).pullRequest(shareRepository.getReferenceById(shareId))
                .collectedAt(LocalDate.of(2026, 12, 1)).build()));

        ComplianceEvidence loaded = evidenceRepository.findByIdAndOrganizationId(saved.getId(), organizationId).get();
        assertEquals(shareId, loaded.getPullRequest().getId());
        assertEquals("acme/app", loaded.getPullRequest().getRepositoryFullName());
    }

    @Test
    void evidence_ofAnotherOrganizationsBackupRun_isRefusedByTheDatabase() {
        UUID runId = insertRun(otherOrganizationId);

        assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() ->
                evidenceRepository.saveAndFlush(backupRunEvidence(runId))));
    }

    @Test
    void evidence_ofAnotherOrganizationsPullRequestShare_isRefusedByTheDatabase() {
        UUID shareId = insertShare(otherOrganizationId);

        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                INSERT INTO kazan.compliance_evidence (organization_id, number, key, title, type, pull_request_id,
                    collected_at)
                VALUES (?, 1, 'KEVD-1', 'Pull request', 'PULL_REQUEST', ?, DATE '2026-12-01')
                """, organizationId, shareId));
    }

    @Test
    void evidence_fileWithASource_isRefusedByTheDatabase() {
        UUID runId = insertRun(organizationId);

        assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() ->
                evidenceRepository.saveAndFlush(ComplianceEvidence.builder().organizationId(organizationId)
                        .number(1).key("KEVD-1").title("File").type(ComplianceEvidenceType.FILE)
                        .backupRun(backupRunRepository.getReferenceById(runId))
                        .collectedAt(LocalDate.of(2026, 12, 1)).build())));
    }

    @Test
    void backupSourceDelete_whileItsRunIsEvidence_isRefusedByTheDatabase() {
        UUID runId = insertRun(organizationId);
        inTransaction(() -> evidenceRepository.saveAndFlush(backupRunEvidence(runId)));
        UUID sourceId = jdbc.queryForObject("SELECT source_id FROM kazan.backup_runs WHERE id = ?", UUID.class,
                runId);

        assertThrows(DataIntegrityViolationException.class, () ->
                jdbc.update("DELETE FROM kazan.backup_sources WHERE id = ?", sourceId));
    }

    @Test
    void organizationDelete_withEvidenceOfItsSources_deletesEverything() {
        UUID runId = insertRun(organizationId);
        UUID shareId = insertShare(organizationId);
        inTransaction(() -> evidenceRepository.saveAndFlush(backupRunEvidence(runId)));
        jdbc.update("""
                INSERT INTO kazan.compliance_evidence (organization_id, number, key, title, type, pull_request_id,
                    collected_at)
                VALUES (?, 2, 'KEVD-2', 'Pull request', 'PULL_REQUEST', ?, DATE '2026-12-01')
                """, organizationId, shareId);

        jdbc.update("DELETE FROM shrine.organizations WHERE id = ?", organizationId);

        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM kazan.compliance_evidence WHERE organization_id = ?",
                Integer.class, organizationId));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM kazan.backup_runs WHERE id = ?", Integer.class,
                runId));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM kazan.pull_request_shares WHERE id = ?",
                Integer.class, shareId));
    }

    @Test
    void evidence_ticketTypeWithoutTicket_isRefusedByTheDatabase() {
        assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() ->
                evidenceRepository.saveAndFlush(ComplianceEvidence.builder().organizationId(organizationId)
                        .number(1).key("KEVD-1").title("Ticket").type(ComplianceEvidenceType.TICKET)
                        .collectedAt(LocalDate.of(2026, 12, 1)).build())));
    }

    @Test
    void evidence_validUntilBeforeCollectedAt_isRefusedByTheDatabase() {
        assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() ->
                evidenceRepository.saveAndFlush(ComplianceEvidence.builder().organizationId(organizationId)
                        .number(1).key("KEVD-1").title("File").type(ComplianceEvidenceType.FILE)
                        .collectedAt(LocalDate.of(2026, 12, 1)).validUntil(LocalDate.of(2026, 11, 30)).build())));
    }

    @Test
    void controlLinks_savedThroughTheCollection_carryTheControl() {
        ComplianceEvidence evidence = inTransaction(() -> saveEvidence(1));
        ComplianceControl control = inTransaction(() -> saveControl(1));
        linkControl(evidence, control);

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
        linkControl(evidence, control);

        jdbc.update("DELETE FROM kazan.compliance_controls WHERE id = ?", control.getId());

        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM kazan.compliance_evidence_controls "
                + "WHERE evidence_id = ?", Integer.class, evidence.getId()));
    }
}
