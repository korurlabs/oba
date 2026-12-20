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
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceEvidenceQueryRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceEvidence;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceEvidenceType;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceEvidenceRepository;
import com.korur.oba.apps.kazan.compliance.specification.ComplianceEvidenceSpecification;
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
 * @updated 2026-12-07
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
     * @updated 2026-12-07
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
     * @updated 2026-12-07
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
     * @updated 2026-12-07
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
     * @updated 2026-12-07
     * @param number the evidence number, which also forms its key
     * @return the saved evidence
     */
    private ComplianceEvidence aSavedFileEvidence(int number) {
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
     * @updated 2026-12-07
     * @param runId the id of the backup run
     * @return the unsaved evidence
     */
    private ComplianceEvidence anUnsavedBackupRunEvidence(UUID runId) {
        return ComplianceEvidence.builder().organizationId(organizationId).number(1).key("KEVD-1").title("Backup")
                .type(ComplianceEvidenceType.BACKUP_RUN).backupRunId(runId)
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
     * @updated 2026-12-07
     * @param evidence the evidence to link
     * @param control the control the evidence supports
     */
    private void linkTheEvidenceToTheControl(ComplianceEvidence evidence, ComplianceControl control) {
        inTransaction(() -> {
            ComplianceEvidence managedEvidence = evidenceRepository.findByIdAndOrganizationId(evidence.getId(),
                    organizationId).get();
            managedEvidence.getControls().add(controlRepository.getReferenceById(control.getId()));
            return evidenceRepository.saveAndFlush(managedEvidence);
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
     * @updated 2026-12-07
     * @param owner the organization that owns the chain
     * @return the id of the run
     */
    private UUID aBackupRunOwnedBy(UUID owner) {
        UUID connectionId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO connect.azure_connections (id, name, tenant_id, client_id, subject, status, organization_id)
                VALUES (?, ?, ?, ?, ?, 'CONNECTED'::shrine_azure_connection_status_enum, ?)
                """, connectionId, "Connection " + connectionId, UUID.randomUUID(), UUID.randomUUID(),
                "subject-" + connectionId, owner);
        UUID subscriptionId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO connect.azure_connection_subscriptions (subscription_id, display_name, state, connection_id)
                VALUES (?, 'Production', 'Enabled', ?)
                """, subscriptionId, connectionId);
        UUID sourceId = UUID.randomUUID();
        String server = "srv-" + sourceId.toString().substring(0, 8);
        jdbc.update("""
                INSERT INTO kazan.backup_sources (id, organization_id, connection_id, system, resource_id,
                    subscription_id, resource_group, resource_name, name)
                VALUES (?, ?, ?, 'AZURE_POSTGRESQL_FLEXIBLE'::kazan_backup_system_enum, ?, ?, 'prod', ?, ?)
                """, sourceId, owner, connectionId, "/subscriptions/" + subscriptionId
                + "/resourceGroups/prod/providers/Microsoft.DBforPostgreSQL/flexibleServers/" + server,
                subscriptionId, server, "Source " + server);
        UUID runId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.backup_runs (id, organization_id, source_id, external_name, status, started_by,
                    started_at, finished_at, synced_at)
                VALUES (?, ?, ?, 'run-1', 'COMPLETED'::kazan_backup_run_status_enum,
                    'SCHEDULED'::kazan_backup_run_started_by_enum, now(), now(), now())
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
     * @updated 2026-12-07
     * @param owner the organization that owns the share
     * @return the id of the share
     */
    private UUID aPullRequestShareOwnedBy(UUID owner) {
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
     * @updated 2026-12-07
     * @param number the control number, which also forms its key
     * @return the saved control
     */
    private ComplianceControl aSavedDoneControl(int number) {
        return controlRepository.saveAndFlush(ComplianceControl.builder().organizationId(organizationId)
                .number(number).key("KCTL-" + number).name("Control " + number).expected("expected").weight(5)
                .status(ComplianceControlStatus.DONE).build());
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
     * @updated 2026-12-07
     * @param control the control both items support
     * @return the deleted evidence
     */
    private ComplianceEvidence aLiveAndADeletedEvidenceOfTheControl(ComplianceControl control) {
        ComplianceEvidence deletedEvidence = inTransaction(() -> aSavedFileEvidence(1));
        ComplianceEvidence liveEvidence = inTransaction(() -> aSavedFileEvidence(2));
        linkTheEvidenceToTheControl(deletedEvidence, control);
        linkTheEvidenceToTheControl(liveEvidence, control);
        deleteTheEvidenceKeepingItsLinks(deletedEvidence);
        return deletedEvidence;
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
     * @updated 2026-12-07
     * @param evidence the evidence to delete
     */
    private void deleteTheEvidenceKeepingItsLinks(ComplianceEvidence evidence) {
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
     * @updated 2026-12-07
     * @param request the list filters
     * @return the keys of the listed evidence
     */
    private List<String> keysTheListShows(ComplianceEvidenceQueryRequest request) {
        List<String> listedKeys = new ArrayList<>();
        // Note the key of every item the list filter returns, in the order it returns them.
        for (ComplianceEvidence evidence : evidenceRepository.findAll(ComplianceEvidenceSpecification.filterBy(
                organizationId, request))) {
            listedKeys.add(evidence.getKey());
        }
        return listedKeys;
    }

    @Nested
    @DisplayName("Saving and loading evidence")
    class SaveAndLoad {

        @Test
        @DisplayName("The type and the dates survive a save and a load, a file has no source or collector, and another organization cannot read it")
        void fileEvidence_roundTripsTypeAndDates() {
            // Arrange: a file evidence item collected on 1 December 2026 and valid for a year.
            ComplianceEvidence storedEvidence = inTransaction(() -> aSavedFileEvidence(1));

            // Act: the organization loads it.
            Optional<ComplianceEvidence> evidenceAsLoaded = evidenceRepository.findByIdAndOrganizationId(
                    storedEvidence.getId(), organizationId);

            // Assert: key, type and dates are read back, no source or collector is set, and another organization
            // finds nothing.
            assertTrue(evidenceAsLoaded.isPresent());
            assertEquals("KEVD-1", evidenceAsLoaded.get().getKey());
            assertEquals(ComplianceEvidenceType.FILE, evidenceAsLoaded.get().getType());
            assertEquals(LocalDate.of(2026, 12, 1), evidenceAsLoaded.get().getCollectedAt());
            assertEquals(LocalDate.of(2027, 12, 1), evidenceAsLoaded.get().getValidUntil());
            assertNull(evidenceAsLoaded.get().getTicketId());
            assertNull(evidenceAsLoaded.get().getCollectedById());
            assertTrue(evidenceRepository.findByIdAndOrganizationId(storedEvidence.getId(), UUID.randomUUID())
                    .isEmpty());
        }

        @Test
        @DisplayName("Evidence of a backup run keeps the run's id, so the evidence detail can link to the run")
        void backupRunEvidence_roundTripsTheRunId() {
            // Arrange: a backup run of the organization.
            UUID runId = aBackupRunOwnedBy(organizationId);

            // Act: evidence pointing at the run is saved and loaded again.
            ComplianceEvidence storedEvidence = inTransaction(() -> evidenceRepository.saveAndFlush(
                    anUnsavedBackupRunEvidence(runId)));
            ComplianceEvidence evidenceAsLoaded = evidenceRepository.findByIdAndOrganizationId(storedEvidence.getId(),
                    organizationId).get();

            // Assert: the loaded evidence names the run.
            assertEquals(runId, evidenceAsLoaded.getBackupRunId());
        }

        @Test
        @DisplayName("Evidence of a pull request share keeps the share's id, so the evidence detail can link to the pull request")
        void pullRequestEvidence_roundTripsTheShareId() {
            // Arrange: a pull request share of the organization.
            UUID shareId = aPullRequestShareOwnedBy(organizationId);

            // Act: evidence pointing at the share is saved and loaded again.
            ComplianceEvidence storedEvidence = inTransaction(() -> evidenceRepository.saveAndFlush(
                    ComplianceEvidence.builder().organizationId(organizationId).number(1).key("KEVD-1")
                            .title("Pull request").type(ComplianceEvidenceType.PULL_REQUEST).pullRequestShareId(shareId)
                            .collectedAt(LocalDate.of(2026, 12, 1)).build()));
            ComplianceEvidence evidenceAsLoaded = evidenceRepository.findByIdAndOrganizationId(storedEvidence.getId(),
                    organizationId).get();

            // Assert: the loaded evidence names the share.
            assertEquals(shareId, evidenceAsLoaded.getPullRequestShareId());
        }
    }

    @Nested
    @DisplayName("Deleting evidence")
    class SoftDelete {

        @Test
        @DisplayName("A deleted evidence item keeps its row, marked deleted, and its control links, for the audit trail and a restore")
        void deletedEvidence_keepsItsRowAndControlLinks() {
            // Arrange: a control of the organization.
            ComplianceControl control = inTransaction(() -> aSavedDoneControl(1));

            // Act: one of two evidence items of the control is deleted.
            ComplianceEvidence deletedEvidence = aLiveAndADeletedEvidenceOfTheControl(control);

            // Assert: the row is marked deleted and still has its control link.
            assertEquals(Boolean.TRUE, jdbc.queryForObject("SELECT deleted FROM kazan.compliance_evidence WHERE id = ?",
                    Boolean.class, deletedEvidence.getId()));
            assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM kazan.compliance_evidence_controls "
                    + "WHERE evidence_id = ?", Integer.class, deletedEvidence.getId()));
        }

        @Test
        @DisplayName("A deleted evidence item is not found by id and does not count for its control, while the live one does")
        void deletedEvidence_isLeftOutOfTheLookupByIdAndTheControlLinks() {
            // Arrange: a control with a live and a deleted evidence item.
            ComplianceControl control = inTransaction(() -> aSavedDoneControl(1));
            ComplianceEvidence deletedEvidence = aLiveAndADeletedEvidenceOfTheControl(control);
            UUID liveEvidenceId = evidenceRepository.findAll(ComplianceEvidenceSpecification.filterBy(organizationId,
                    new ComplianceEvidenceQueryRequest())).get(0).getId();

            // Act: the control links of both items are read.
            List<ComplianceControlLinkProjection> controlLinks = evidenceRepository.findControlLinksByEvidenceIds(
                    organizationId, List.of(deletedEvidence.getId(), liveEvidenceId));

            // Assert: the deleted item is not found by id and only the live item's link is read.
            assertTrue(evidenceRepository.findByIdAndOrganizationId(deletedEvidence.getId(), organizationId).isEmpty());
            assertEquals(1, controlLinks.size());
            assertEquals(liveEvidenceId, controlLinks.get(0).getOwnerId());
        }

        @Test
        @DisplayName("The register, its key filter and the evidence of a control show only live evidence")
        void deletedEvidence_isLeftOutOfTheListAndTheEvidenceOfAControl() {
            // Arrange: a control with a live item KEVD-2 and a deleted item KEVD-1, and filters by key and by control.
            ComplianceControl control = inTransaction(() -> aSavedDoneControl(1));
            aLiveAndADeletedEvidenceOfTheControl(control);
            ComplianceEvidenceQueryRequest byKey = new ComplianceEvidenceQueryRequest();
            byKey.setKey("KEVD-1");
            ComplianceEvidenceQueryRequest byControl = new ComplianceEvidenceQueryRequest();
            byControl.setControlId(control.getId());

            // Act and Assert: every list leaves the deleted item out.
            assertEquals(List.of("KEVD-2"), keysTheListShows(new ComplianceEvidenceQueryRequest()));
            assertTrue(keysTheListShows(byKey).isEmpty());
            assertEquals(List.of("KEVD-2"), keysTheListShows(byControl));
        }

        @Test
        @DisplayName("The number of a deleted item is never given to a new item, so a key quoted in an earlier audit keeps pointing at the same evidence")
        void freedNumber_isNeverGivenAgain() {
            // Arrange: evidence number 1 is deleted.
            ComplianceEvidence deletedEvidence = inTransaction(() -> aSavedFileEvidence(1));
            deleteTheEvidenceKeepingItsLinks(deletedEvidence);

            // Act and Assert: number 1 is refused for a new item.
            assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() -> aSavedFileEvidence(1)));

            // Act: the next number is used instead.
            ComplianceEvidence nextEvidence = inTransaction(() -> aSavedFileEvidence(2));

            // Assert: the new item has number 2 and key KEVD-2.
            assertEquals(2, nextEvidence.getNumber());
            assertEquals("KEVD-2", evidenceRepository.findByIdAndOrganizationId(nextEvidence.getId(), organizationId)
                    .get().getKey());
        }
    }

    @Nested
    @DisplayName("Refusing evidence that breaks the rules of its source")
    class SourceRules {

        @Test
        @DisplayName("Evidence cannot point at another organization's backup run, even if the service check is missed")
        void backupRunOfAnotherOrganization_isRefusedByTheDatabase() {
            // Arrange: a backup run of the other organization.
            UUID runId = aBackupRunOwnedBy(otherOrganizationId);

            // Act and Assert: saving evidence that points at it is refused.
            assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() ->
                    evidenceRepository.saveAndFlush(anUnsavedBackupRunEvidence(runId))));
        }

        @Test
        @DisplayName("Evidence cannot point at another organization's pull request share, even when written past every application check")
        void pullRequestShareOfAnotherOrganization_isRefusedByTheDatabase() {
            // Arrange: a pull request share of the other organization.
            UUID shareId = aPullRequestShareOwnedBy(otherOrganizationId);

            // Act and Assert: inserting evidence that points at it in SQL is refused.
            assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
                    INSERT INTO kazan.compliance_evidence (organization_id, number, key, title, type, pull_request_id,
                        collected_at)
                    VALUES (?, 1, 'KEVD-1', 'Pull request', 'PULL_REQUEST', ?, DATE '2026-12-01')
                    """, organizationId, shareId));
        }

        @Test
        @DisplayName("A file never claims a source, so file evidence pointing at a backup run is refused")
        void fileWithASource_isRefusedByTheDatabase() {
            // Arrange: a backup run of the organization.
            UUID runId = aBackupRunOwnedBy(organizationId);

            // Act and Assert: saving file evidence that points at the run is refused.
            assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() ->
                    evidenceRepository.saveAndFlush(ComplianceEvidence.builder().organizationId(organizationId)
                            .number(1).key("KEVD-1").title("File").type(ComplianceEvidenceType.FILE)
                            .backupRunId(runId)
                            .collectedAt(LocalDate.of(2026, 12, 1)).build())));
        }

        @Test
        @DisplayName("Evidence of a source type is worthless without its source, so ticket evidence without a ticket is refused")
        void ticketEvidenceWithoutTicket_isRefusedByTheDatabase() {
            // Act and Assert: saving ticket evidence without a ticket is refused.
            assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() ->
                    evidenceRepository.saveAndFlush(ComplianceEvidence.builder().organizationId(organizationId)
                            .number(1).key("KEVD-1").title("Ticket").type(ComplianceEvidenceType.TICKET)
                            .collectedAt(LocalDate.of(2026, 12, 1)).build())));
        }

        @Test
        @DisplayName("Evidence cannot expire before it was collected")
        void validUntilBeforeCollectedAt_isRefusedByTheDatabase() {
            // Act and Assert: saving evidence valid until the day before its collection is refused.
            assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() ->
                    evidenceRepository.saveAndFlush(ComplianceEvidence.builder().organizationId(organizationId)
                            .number(1).key("KEVD-1").title("File").type(ComplianceEvidenceType.FILE)
                            .collectedAt(LocalDate.of(2026, 12, 1)).validUntil(LocalDate.of(2026, 11, 30)).build())));
        }
    }

    @Nested
    @DisplayName("Reading and removing the control links of evidence")
    class ControlLinks {

        @Test
        @DisplayName("A control link saved through the evidence is read with the control's id and key, and never by another organization")
        void linkSavedThroughTheEvidence_carriesTheControl() {
            // Arrange: an evidence item linked to control KCTL-1.
            ComplianceEvidence evidence = inTransaction(() -> aSavedFileEvidence(1));
            ComplianceControl control = inTransaction(() -> aSavedDoneControl(1));
            linkTheEvidenceToTheControl(evidence, control);

            // Act: the organization reads the control links of the evidence.
            List<ComplianceControlLinkProjection> controlLinks = evidenceRepository.findControlLinksByEvidenceIds(
                    organizationId, List.of(evidence.getId()));

            // Assert: one link names the evidence, the control and its key; another organization reads none.
            assertEquals(1, controlLinks.size());
            assertEquals(evidence.getId(), controlLinks.get(0).getOwnerId());
            assertEquals(control.getId(), controlLinks.get(0).getControlId());
            assertEquals("KCTL-1", controlLinks.get(0).getControlKey());
            assertTrue(evidenceRepository.findControlLinksByEvidenceIds(UUID.randomUUID(), List.of(evidence.getId()))
                    .isEmpty());
        }

        @Test
        @DisplayName("Evidence stops supporting a control that is deleted: the link goes, the evidence stays")
        void deletedControl_losesItsEvidenceLinks() {
            // Arrange: an evidence item linked to a control.
            ComplianceEvidence evidence = inTransaction(() -> aSavedFileEvidence(1));
            ComplianceControl control = inTransaction(() -> aSavedDoneControl(1));
            linkTheEvidenceToTheControl(evidence, control);

            // Act: the control row is deleted.
            jdbc.update("DELETE FROM kazan.compliance_controls WHERE id = ?", control.getId());

            // Assert: the evidence has no control link left.
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM kazan.compliance_evidence_controls "
                    + "WHERE evidence_id = ?", Integer.class, evidence.getId()));
        }
    }

    @Nested
    @DisplayName("Deleting the records evidence points at")
    class DeleteSources {

        @Test
        @DisplayName("A backup source cannot be deleted while one of its runs is evidence, so the evidence never points at nothing")
        void backupSourceWithARunThatIsEvidence_isRefusedByTheDatabase() {
            // Arrange: evidence of a backup run, and the source of that run.
            UUID runId = aBackupRunOwnedBy(organizationId);
            inTransaction(() -> evidenceRepository.saveAndFlush(anUnsavedBackupRunEvidence(runId)));
            UUID sourceId = jdbc.queryForObject("SELECT source_id FROM kazan.backup_runs WHERE id = ?", UUID.class,
                    runId);

            // Act and Assert: deleting the source is refused.
            assertThrows(DataIntegrityViolationException.class, () ->
                    jdbc.update("DELETE FROM kazan.backup_sources WHERE id = ?", sourceId));
        }

        @Test
        @DisplayName("An organization that leaves takes its evidence and the runs and shares it points at with it, unblocked by its own evidence")
        void organizationWithEvidenceOfItsSources_isDeletedWithEverything() {
            // Arrange: evidence of a backup run and of a pull request share of the organization.
            UUID runId = aBackupRunOwnedBy(organizationId);
            UUID shareId = aPullRequestShareOwnedBy(organizationId);
            inTransaction(() -> evidenceRepository.saveAndFlush(anUnsavedBackupRunEvidence(runId)));
            jdbc.update("""
                    INSERT INTO kazan.compliance_evidence (organization_id, number, key, title, type, pull_request_id,
                        collected_at)
                    VALUES (?, 2, 'KEVD-2', 'Pull request', 'PULL_REQUEST', ?, DATE '2026-12-01')
                    """, organizationId, shareId);

            // Act: the organization is deleted.
            jdbc.update("DELETE FROM shrine.organizations WHERE id = ?", organizationId);

            // Assert: its evidence, the run and the share are gone.
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM kazan.compliance_evidence "
                    + "WHERE organization_id = ?", Integer.class, organizationId));
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM kazan.backup_runs WHERE id = ?", Integer.class,
                    runId));
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM kazan.pull_request_shares WHERE id = ?",
                    Integer.class, shareId));
        }
    }
}
