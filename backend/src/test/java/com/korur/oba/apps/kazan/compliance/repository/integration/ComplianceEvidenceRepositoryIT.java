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
 * Purpose:
 * Saves and loads evidence and its control links against the Flyway-migrated PostgreSQL schema: the type, the dates
 * and the sources round-trip, a delete is soft and leaves the row, its number and its control links in place while
 * every read leaves the evidence out, the link query reads the controls with their fields, the checks and the
 * composite source keys of the migration refuse rows that break their rules, a backup source whose run is evidence
 * cannot be deleted, and an organization delete removes its evidence together with the sources it points to.
 *
 * Bigger picture:
 * Evidence is what an organization shows its auditor for a control, so it may only point at a source of its own
 * organization, and a deleted item keeps its row and its key for the audit trail. Each test creates its own
 * organizations and removes them in the cleanup, and the rows go with them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
class ComplianceEvidenceRepositoryIT extends ObaIntegrationTest {

    // The organization of this test; a fresh one per test keeps tests independent.
    private final UUID organizationId = UUID.randomUUID();

    // A second organization, whose sources the evidence of the first must not point at.
    private final UUID otherOrganizationId = UUID.randomUUID();

    // The author of the pull request shares; a share needs a user.
    private final UUID authorId = UUID.randomUUID();

    // Repository under test.
    @Autowired
    private ComplianceEvidenceRepository evidenceRepository;

    // Saves the controls that evidence supports.
    @Autowired
    private ComplianceControlRepository controlRepository;

    // Resolves backup runs as evidence sources.
    @Autowired
    private BackupRunRepository backupRunRepository;

    // Resolves pull request shares as evidence sources.
    @Autowired
    private PullRequestShareRepository shareRepository;

    // Inserts fixtures of other domains and reads rows past the soft-delete filter of the JPA layer.
    @Autowired
    private JdbcTemplate jdbc;

    // Runs each step in its own transaction, as a request would.
    @Autowired
    private PlatformTransactionManager transactionManager;

    /**
     * Purpose:
     * Inserts the two organizations of this test and the author of its pull request shares.
     *
     * Bigger picture:
     * Evidence and its sources reference their organization by foreign key, and the second organization lets tests try
     * a foreign source.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @BeforeEach
    void insertOrganizations() {
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                organizationId, "itest org " + organizationId);
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                otherOrganizationId, "itest org " + otherOrganizationId);
        jdbc.update("INSERT INTO shrine.users (id, email, first_name, last_name) VALUES (?, ?, ?, ?)",
                authorId, "author-" + authorId + "@example.com", "Ada", "Lovelace");
    }

    /**
     * Purpose:
     * Deletes the two organizations and the author of this test.
     *
     * Bigger picture:
     * The foreign keys cascade, so evidence, sources and links go with the organizations; the user is not owned by
     * them and is removed on its own.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM shrine.organizations WHERE id IN (?, ?)", organizationId, otherOrganizationId);
        jdbc.update("DELETE FROM shrine.users WHERE id = ?", authorId);
    }

    /**
     * Purpose:
     * Runs an action in a new transaction and returns its result.
     *
     * Bigger picture:
     * Lazy links and sources can only be read and written inside a transaction, and committing each step proves what
     * the database stored.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param action the work to run
     * @param <T> the type of the result
     * @return the result of the action
     */
    private <T> T inTransaction(Supplier<T> action) {
        return new TransactionTemplate(transactionManager).execute(status -> action.get());
    }

    /**
     * Purpose:
     * Saves a file evidence item with the given number, valid for a year.
     *
     * Bigger picture:
     * File evidence has no source row, so it is the simplest valid item.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param number the evidence number, which also forms its key
     * @return the saved evidence
     */
    private ComplianceEvidence saveEvidence(int number) {
        return evidenceRepository.saveAndFlush(ComplianceEvidence.builder().organizationId(organizationId)
                .number(number).key("KEVD-" + number).title("Evidence " + number).type(ComplianceEvidenceType.FILE)
                .collectedAt(LocalDate.of(2026, 12, 1)).validUntil(LocalDate.of(2027, 12, 1)).build());
    }

    /**
     * Purpose:
     * Builds, without saving, evidence number 1 that points at a backup run.
     *
     * Bigger picture:
     * Tests save it themselves, some expecting the database to refuse it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param runId the id of the backup run
     * @return the unsaved evidence
     */
    private ComplianceEvidence backupRunEvidence(UUID runId) {
        return ComplianceEvidence.builder().organizationId(organizationId).number(1).key("KEVD-1").title("Backup")
                .type(ComplianceEvidenceType.BACKUP_RUN).backupRun(backupRunRepository.getReferenceById(runId))
                .collectedAt(LocalDate.of(2026, 12, 1)).build();
    }

    /**
     * Purpose:
     * Adds a control to an evidence item through its collection.
     *
     * Bigger picture:
     * The evidence owns the link, so links are written the way the service writes them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param evidence the evidence to link
     * @param control the control the evidence supports
     */
    private void linkControl(ComplianceEvidence evidence, ComplianceControl control) {
        inTransaction(() -> {
            ComplianceEvidence managed = evidenceRepository.findByIdAndOrganizationId(evidence.getId(),
                    organizationId).get();
            managed.getControls().add(controlRepository.getReferenceById(control.getId()));
            return evidenceRepository.saveAndFlush(managed);
        });
    }

    /**
     * Purpose:
     * Inserts an Azure connection with a listed subscription, a backup source on it and one run of that source, all of
     * the given organization.
     *
     * Bigger picture:
     * Backup runs belong to another domain and need this whole chain of rows, so the test writes them directly instead
     * of syncing from Azure.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param owner the organization that owns the chain
     * @return the id of the run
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

    /**
     * Purpose:
     * Inserts an open pull request share of the given organization.
     *
     * Bigger picture:
     * Shares belong to another domain, so the test writes the row directly instead of going through GitHub.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param owner the organization that owns the share
     * @return the id of the share
     */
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

    /**
     * Purpose:
     * Saves a done control with the given number.
     *
     * Bigger picture:
     * Control links need a real control of the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param number the control number, which also forms its key
     * @return the saved control
     */
    private ComplianceControl saveControl(int number) {
        return controlRepository.saveAndFlush(ComplianceControl.builder().organizationId(organizationId)
                .number(number).key("KCTL-" + number).name("Control " + number).expected("expected").weight(5)
                .status(ComplianceControlStatus.DONE).build());
    }

    /**
     * Purpose:
     * Checks that the type and the dates survive a save and a load, that a file has no source or collector, and that
     * another organization cannot read it.
     *
     * Bigger picture:
     * The type maps to a PostgreSQL enum type and the dates to DATE columns, so a mismatch shows only against the real
     * schema.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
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
     * Purpose:
     * Saves a live and a deleted evidence item, both linked to the control, and returns the deleted one; the live one
     * is KEVD-2.
     *
     * Bigger picture:
     * Every soft-delete test compares the two, so a read that leaves the deleted item out but keeps the live one
     * proves the filter rather than an empty result.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param control the control both items support
     * @return the deleted evidence
     */
    private ComplianceEvidence saveLiveAndDeletedEvidence(ComplianceControl control) {
        ComplianceEvidence deleted = inTransaction(() -> saveEvidence(1));
        ComplianceEvidence live = inTransaction(() -> saveEvidence(2));
        linkControl(deleted, control);
        linkControl(live, control);
        deleteEvidence(deleted);
        return deleted;
    }

    /**
     * Purpose:
     * Soft deletes an evidence item and keeps its control links.
     *
     * Bigger picture:
     * This is the delete the service uses; a delete through the entity would remove the join rows.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param evidence the evidence to delete
     */
    private void deleteEvidence(ComplianceEvidence evidence) {
        evidenceRepository.deleteByIdWithoutRelations(evidence.getId());
    }

    /**
     * Purpose:
     * Lists the keys of the evidence the list filter returns for the request.
     *
     * Bigger picture:
     * The list endpoint reads through this specification, so the soft-delete tests check it directly.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param request the list filters
     * @return the keys of the listed evidence
     */
    private List<String> listedEvidenceKeys(ComplianceEvidenceQueryRequest request) {
        List<String> keys = new ArrayList<>();
        for (ComplianceEvidence evidence : evidenceRepository.findAll(ComplianceEvidenceSpecification.filterBy(
                organizationId, request))) {
            keys.add(evidence.getKey());
        }
        return keys;
    }

    /**
     * Purpose:
     * Checks that a deleted evidence item keeps its row, marked deleted, and its control links.
     *
     * Bigger picture:
     * The audit trail keeps what a piece of evidence supported, and a restore stays possible.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void evidence_deleted_keepsItsRowAndControlLinks() {
        ComplianceControl control = inTransaction(() -> saveControl(1));

        ComplianceEvidence deleted = saveLiveAndDeletedEvidence(control);

        assertEquals(Boolean.TRUE, jdbc.queryForObject("SELECT deleted FROM kazan.compliance_evidence WHERE id = ?",
                Boolean.class, deleted.getId()));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM kazan.compliance_evidence_controls "
                + "WHERE evidence_id = ?", Integer.class, deleted.getId()));
    }

    /**
     * Purpose:
     * Checks that a deleted evidence item is not found by id and is left out of the control link query, while the live
     * one is read.
     *
     * Bigger picture:
     * The evidence detail and the control views read through these queries, and deleted evidence must not count for a
     * control.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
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

    /**
     * Purpose:
     * Checks that the list, its key filter and the evidence of a control leave the deleted item out.
     *
     * Bigger picture:
     * The register and the control detail show only live evidence.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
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

    /**
     * Purpose:
     * Checks that the number of a deleted evidence item is refused for a new item and the next number works.
     *
     * Bigger picture:
     * A key quoted in an earlier audit must always point at the same evidence.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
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

    /**
     * Purpose:
     * Checks that evidence pointing at a backup run loads the run.
     *
     * Bigger picture:
     * A restore or backup run proves the backup control, and the evidence detail shows which run.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void evidence_ofABackupRun_roundTripsTheRun() {
        UUID runId = insertRun(organizationId);

        ComplianceEvidence saved = inTransaction(() -> evidenceRepository.saveAndFlush(backupRunEvidence(runId)));

        ComplianceEvidence loaded = evidenceRepository.findByIdAndOrganizationId(saved.getId(), organizationId).get();
        assertEquals(runId, loaded.getBackupRun().getId());
        assertEquals("run-1", loaded.getBackupRun().getExternalName());
    }

    /**
     * Purpose:
     * Checks that evidence pointing at a pull request share loads the share.
     *
     * Bigger picture:
     * A reviewed change proves the change management control, and the evidence detail shows which pull request.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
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

    /**
     * Purpose:
     * Checks that evidence cannot point at a backup run of another organization.
     *
     * Bigger picture:
     * The composite foreign key keeps one tenant from citing another tenant's records, even if the service check is
     * missed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void evidence_ofAnotherOrganizationsBackupRun_isRefusedByTheDatabase() {
        UUID runId = insertRun(otherOrganizationId);

        assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() ->
                evidenceRepository.saveAndFlush(backupRunEvidence(runId))));
    }

    /**
     * Purpose:
     * Checks that evidence cannot point at a pull request share of another organization.
     *
     * Bigger picture:
     * The composite foreign key keeps one tenant from citing another tenant's records; the row is written in SQL to
     * bypass every application check.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void evidence_ofAnotherOrganizationsPullRequestShare_isRefusedByTheDatabase() {
        UUID shareId = insertShare(otherOrganizationId);

        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                INSERT INTO kazan.compliance_evidence (organization_id, number, key, title, type, pull_request_id,
                    collected_at)
                VALUES (?, 1, 'KEVD-1', 'Pull request', 'PULL_REQUEST', ?, DATE '2026-12-01')
                """, organizationId, shareId));
    }

    /**
     * Purpose:
     * Checks that file evidence pointing at a backup run is refused.
     *
     * Bigger picture:
     * Each type carries exactly its own source, so a file never claims a run it does not hold.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void evidence_fileWithASource_isRefusedByTheDatabase() {
        UUID runId = insertRun(organizationId);

        assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() ->
                evidenceRepository.saveAndFlush(ComplianceEvidence.builder().organizationId(organizationId)
                        .number(1).key("KEVD-1").title("File").type(ComplianceEvidenceType.FILE)
                        .backupRun(backupRunRepository.getReferenceById(runId))
                        .collectedAt(LocalDate.of(2026, 12, 1)).build())));
    }

    /**
     * Purpose:
     * Checks that a backup source cannot be deleted while one of its runs is evidence.
     *
     * Bigger picture:
     * Deleting the source would cascade to its runs and leave the evidence pointing at nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void backupSourceDelete_whileItsRunIsEvidence_isRefusedByTheDatabase() {
        UUID runId = insertRun(organizationId);
        inTransaction(() -> evidenceRepository.saveAndFlush(backupRunEvidence(runId)));
        UUID sourceId = jdbc.queryForObject("SELECT source_id FROM kazan.backup_runs WHERE id = ?", UUID.class,
                runId);

        assertThrows(DataIntegrityViolationException.class, () ->
                jdbc.update("DELETE FROM kazan.backup_sources WHERE id = ?", sourceId));
    }

    /**
     * Purpose:
     * Checks that deleting an organization removes its evidence and the runs and shares the evidence points at.
     *
     * Bigger picture:
     * An organization that leaves takes its whole register with it, and its own evidence must not block that delete.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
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

    /**
     * Purpose:
     * Checks that ticket evidence without a ticket is refused.
     *
     * Bigger picture:
     * Evidence of a source type is worthless without the source it names.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void evidence_ticketTypeWithoutTicket_isRefusedByTheDatabase() {
        assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() ->
                evidenceRepository.saveAndFlush(ComplianceEvidence.builder().organizationId(organizationId)
                        .number(1).key("KEVD-1").title("Ticket").type(ComplianceEvidenceType.TICKET)
                        .collectedAt(LocalDate.of(2026, 12, 1)).build())));
    }

    /**
     * Purpose:
     * Checks that a validity end before the collection date is refused.
     *
     * Bigger picture:
     * Evidence cannot expire before it was collected.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void evidence_validUntilBeforeCollectedAt_isRefusedByTheDatabase() {
        assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() ->
                evidenceRepository.saveAndFlush(ComplianceEvidence.builder().organizationId(organizationId)
                        .number(1).key("KEVD-1").title("File").type(ComplianceEvidenceType.FILE)
                        .collectedAt(LocalDate.of(2026, 12, 1)).validUntil(LocalDate.of(2026, 11, 30)).build())));
    }

    /**
     * Purpose:
     * Checks that a control link saved through the evidence is read with the control's id and key, and not by another
     * organization.
     *
     * Bigger picture:
     * The evidence detail lists the controls it supports, scoped to the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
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

    /**
     * Purpose:
     * Checks that deleting a control removes its evidence links.
     *
     * Bigger picture:
     * Evidence must not keep supporting a control that no longer exists; the evidence itself stays.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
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
