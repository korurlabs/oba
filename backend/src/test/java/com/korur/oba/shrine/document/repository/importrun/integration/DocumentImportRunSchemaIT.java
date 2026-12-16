package com.korur.oba.shrine.document.repository.importrun.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.document.dto.embedded.importrun.DocumentImportFailure;
import com.korur.oba.shrine.document.dto.embedded.importrun.DocumentImportReport;
import com.korur.oba.shrine.document.entity.importrun.DocumentImportRun;
import com.korur.oba.shrine.document.enums.importrun.DocumentImportMode;
import com.korur.oba.shrine.document.enums.importrun.DocumentImportStatus;
import com.korur.oba.shrine.document.repository.importrun.DocumentImportRunRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Proves on Postgres that the import runs migration and the DocumentImportRun entity agree, and
 * that the table rules hold: the report round-trips as jsonb, a run of another organization is not
 * found, at most one run per organization is RUNNING, and deleting an organization deletes its runs.
 *
 * Bigger picture:
 * The partial unique index is what turns a race of two starts into a refusal, so it is proven on
 * the real database and not on a mock.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-16
 * @updated 2026-12-16
 */
class DocumentImportRunSchemaIT extends ObaIntegrationTest {

    @Autowired
    private DocumentImportRunRepository documentImportRunRepository;

    private Organization organization;
    private Organization otherOrganization;
    private final UUID starterId = UUID.randomUUID();

    /**
     * Purpose:
     * Creates two organizations for every test.
     *
     * Bigger picture:
     * The second organization lets each test prove that runs stay within their own organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @BeforeEach
    void setUp() {
        organization = createOrganization();
        otherOrganization = createOrganization();
    }

    /**
     * Purpose:
     * Builds a run of an organization with the status given and no report.
     *
     * Bigger picture:
     * Tests save it to prove the one-RUNNING-run rule and the mapping.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    private DocumentImportRun run(Organization owner, DocumentImportStatus status) {
        return DocumentImportRun.builder().organizationId(owner.getId()).startedById(starterId)
                .mode(DocumentImportMode.COPY).status(status).build();
    }

    /**
     * Purpose:
     * Proves that a saved run, with a report, is read back with every field.
     *
     * Bigger picture:
     * A column the entity misses would silently lose data on every save, and the report must survive as jsonb.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Test
    @DisplayName("A run is read back with every field and its report")
    void savedRun_isReadBackWithEveryFieldAndReport() {
        // Arrange
        DocumentImportReport report = new DocumentImportReport(3, 5, 1000L, 4, 0, 1,
                List.of(new DocumentImportFailure("Sales/a.pdf", "Blob refused")), 4, 900L, false);
        DocumentImportRun run = run(organization, DocumentImportStatus.SUCCEEDED);
        run.setFinishedAt(Instant.parse("2026-01-02T03:04:05Z"));
        run.setReport(report);

        // Act
        DocumentImportRun saved = documentImportRunRepository.saveAndFlush(run);
        DocumentImportRun found = documentImportRunRepository
                .findByIdAndOrganizationId(saved.getId(), organization.getId()).orElseThrow();

        // Assert
        assertThat(found.getOrganizationId()).isEqualTo(organization.getId());
        assertThat(found.getStartedById()).isEqualTo(starterId);
        assertThat(found.getMode()).isEqualTo(DocumentImportMode.COPY);
        assertThat(found.getStatus()).isEqualTo(DocumentImportStatus.SUCCEEDED);
        assertThat(found.getFinishedAt()).isEqualTo(Instant.parse("2026-01-02T03:04:05Z"));
        assertThat(found.getReport()).isEqualTo(report);
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(found.getUpdatedAt()).isNotNull();
    }

    /**
     * Purpose:
     * Proves that a run is not found by id under another organization and is found under its own.
     *
     * Bigger picture:
     * Keeps a guessed run id from reading a run of another organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Test
    @DisplayName("A run of another organization is not found by id")
    void findByIdAndOrganizationId_foreignOrganization_isEmpty() {
        // Arrange
        DocumentImportRun saved = documentImportRunRepository.saveAndFlush(run(organization,
                DocumentImportStatus.RUNNING));

        // Act and assert
        assertThat(documentImportRunRepository.findByIdAndOrganizationId(saved.getId(), otherOrganization.getId()))
                .isEmpty();
        assertThat(documentImportRunRepository.findByIdAndOrganizationId(saved.getId(), organization.getId()))
                .isPresent();
    }

    /**
     * Purpose:
     * Proves that the partial unique index refuses a second RUNNING run of an organization.
     *
     * Bigger picture:
     * A second start while a run works must answer 409, and the index makes that hold in a race.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Test
    @DisplayName("A second RUNNING run in one organization is refused")
    void secondRunningRun_inSameOrganization_isRefused() {
        // Arrange
        documentImportRunRepository.saveAndFlush(run(organization, DocumentImportStatus.RUNNING));

        // Act and assert
        assertThatThrownBy(() -> documentImportRunRepository.saveAndFlush(run(organization,
                DocumentImportStatus.RUNNING))).isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("document_import_runs_organization_id_running_uk");
    }

    /**
     * Purpose:
     * Proves that a RUNNING run of another organization is allowed while one organization has a RUNNING run.
     *
     * Bigger picture:
     * The one-RUNNING-run rule is per organization, so one organization must not block another.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Test
    @DisplayName("A RUNNING run of another organization is allowed")
    void runningRunOfOtherOrganization_isAllowed() {
        // Arrange
        documentImportRunRepository.saveAndFlush(run(organization, DocumentImportStatus.RUNNING));

        // Act
        DocumentImportRun saved = documentImportRunRepository.saveAndFlush(run(otherOrganization,
                DocumentImportStatus.RUNNING));

        // Assert
        DocumentImportRun found = documentImportRunRepository
                .findByIdAndOrganizationId(saved.getId(), otherOrganization.getId()).orElseThrow();
        assertThat(found.getStatus()).isEqualTo(DocumentImportStatus.RUNNING);
    }

    /**
     * Purpose:
     * Proves that a new RUNNING run is allowed once the first run of the organization left RUNNING.
     *
     * Bigger picture:
     * An interrupted or finished run must not block the next start of the import.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Test
    @DisplayName("A new RUNNING run is allowed after the first left RUNNING")
    void newRunningRun_afterFirstLeftRunning_isAllowed() {
        // Arrange
        DocumentImportRun first = documentImportRunRepository.saveAndFlush(run(organization,
                DocumentImportStatus.RUNNING));
        first.setStatus(DocumentImportStatus.INTERRUPTED);
        documentImportRunRepository.saveAndFlush(first);

        // Act
        DocumentImportRun saved = documentImportRunRepository.saveAndFlush(run(organization,
                DocumentImportStatus.RUNNING));

        // Assert
        DocumentImportRun found = documentImportRunRepository
                .findByIdAndOrganizationId(saved.getId(), organization.getId()).orElseThrow();
        assertThat(found.getStatus()).isEqualTo(DocumentImportStatus.RUNNING);
    }

    /**
     * Purpose:
     * Proves that the organization foreign key cascades to the import runs.
     *
     * Bigger picture:
     * A deleted organization must leave no run rows behind.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Test
    @DisplayName("Deleting an organization deletes its runs")
    void deleteOrganization_deletesItsRuns() {
        // Arrange
        documentImportRunRepository.saveAndFlush(run(organization, DocumentImportStatus.SUCCEEDED));

        // Act
        jdbcTemplate.update("DELETE FROM shrine.organizations WHERE id = ?", organization.getId());

        // Assert
        Integer count = jdbcTemplate.queryForObject("SELECT count(*) FROM shrine.document_import_runs "
                + "WHERE organization_id = ?", Integer.class, organization.getId());
        assertThat(count).isZero();
    }
}
