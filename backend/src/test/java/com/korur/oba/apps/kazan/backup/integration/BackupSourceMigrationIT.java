package com.korur.oba.apps.kazan.backup.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.Organization;

/**
 * Purpose:
 * Proves the constraints and delete rules of V1_2_163 and V1_2_182 on the application's database:
 * the unique keys cover live sources only, and a connection delete clears the connection of a
 * deleted source but is refused while a live source uses it.
 *
 * Bigger picture:
 * The database is the last guard of these rules, so they hold even for a write that bypasses
 * the service checks.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
class BackupSourceMigrationIT extends AbstractBackupSourceIT {

    @Test
    void insert_minimalSource_defaultsToPendingWithNothingReadYet() {
        Organization organization = createOrganization();
        UUID id = insertSource(organization.getId(), insertConnection(organization.getId()), "Prod");

        assertThat(jdbcTemplate.queryForObject("SELECT status::text FROM kazan.backup_sources WHERE id = ?",
                String.class, id)).isEqualTo("PENDING");
        assertThat(count("SELECT count(*) FROM kazan.backup_sources WHERE id = ? AND retention_days IS NULL "
                + "AND geo_redundant IS NULL AND last_synced_at IS NULL AND last_error IS NULL", id)).isEqualTo(1L);
    }

    @Test
    void sameResourceInOtherCase_inOneOrganization_isRefused() {
        Organization organization = createOrganization();
        UUID connectionId = insertConnection(organization.getId());
        UUID id = insertSource(organization.getId(), connectionId, "Prod");
        String resourceId = jdbcTemplate.queryForObject("SELECT resource_id FROM kazan.backup_sources WHERE id = ?",
                String.class, id);

        assertThatThrownBy(() -> jdbcTemplate.update("""
                INSERT INTO kazan.backup_sources (organization_id, connection_id, system, resource_id, subscription_id,
                    resource_group, resource_name, name)
                VALUES (?, ?, 'AZURE_POSTGRESQL_FLEXIBLE', ?, ?, 'prod', 'x', 'Other')
                """, organization.getId(), connectionId, resourceId.toUpperCase(), UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("backup_sources_organization_id_resource_id_uk");
    }

    @Test
    void sameName_inOneOrganization_isRefused_butAllowedInAnother() {
        Organization organization = createOrganization();
        UUID connectionId = insertConnection(organization.getId());
        insertSource(organization.getId(), connectionId, "Prod");

        assertThatThrownBy(() -> insertSource(organization.getId(), connectionId, "Prod"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("backup_sources_organization_id_name_uk");

        Organization other = createOrganization();
        assertThat(insertSource(other.getId(), insertConnection(other.getId()), "Prod")).isNotNull();
    }

    @Test
    void unknownStatusOrStarter_isRefused() {
        Organization organization = createOrganization();
        UUID id = insertSource(organization.getId(), insertConnection(organization.getId()), "Prod");

        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE kazan.backup_sources SET status = 'BROKEN' WHERE id = ?", id))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbcTemplate.update("""
                INSERT INTO kazan.backup_runs (organization_id, source_id, external_name, started_by, status,
                    started_at, finished_at, synced_at)
                VALUES (?, ?, 'b', 'WEEKLY', 'COMPLETED', now(), now(), now())
                """, organization.getId(), id))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void sameRunName_onOneSource_isRefused() {
        Organization organization = createOrganization();
        UUID sourceId = insertSource(organization.getId(), insertConnection(organization.getId()), "Prod");
        insertRun(organization.getId(), sourceId, "backup_1", Instant.now());

        assertThatThrownBy(() -> insertRun(organization.getId(), sourceId, "backup_1", Instant.now()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("backup_runs_source_id_external_name_uk");
    }

    /**
     * Purpose:
     * Proves that deleting an Azure connection a live source reads through is refused by the connection check.
     *
     * Bigger picture:
     * A live source without its connection could no longer sync, so the database refuses the delete and the service
     * answers 409.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void deleteConnection_usedByALiveSource_isRefused() {
        Organization organization = createOrganization();
        UUID connectionId = insertConnection(organization.getId());
        insertSource(organization.getId(), connectionId, "Prod");

        assertThatThrownBy(() -> jdbcTemplate.update("DELETE FROM connect.azure_connections WHERE id = ?", connectionId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("backup_sources_connection_id_ck");
    }

    /**
     * Purpose:
     * Proves that deleting a connection used only by a deleted source succeeds and clears the connection on that
     * source.
     *
     * Bigger picture:
     * A soft-deleted source keeps its row for the evidence that cited its runs, but must never block the organization
     * from removing an Azure connection.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void deleteConnection_usedOnlyByADeletedSource_clearsItOnTheSource() {
        Organization organization = createOrganization();
        UUID connectionId = insertConnection(organization.getId());
        UUID sourceId = insertSource(organization.getId(), connectionId, "Prod");
        jdbcTemplate.update("UPDATE kazan.backup_sources SET deleted = TRUE WHERE id = ?", sourceId);

        jdbcTemplate.update("DELETE FROM connect.azure_connections WHERE id = ?", connectionId);

        assertThat(count("SELECT count(*) FROM kazan.backup_sources WHERE id = ? AND connection_id IS NULL",
                sourceId)).isEqualTo(1L);
    }

    /**
     * Purpose:
     * Proves that a live source cannot lose its connection.
     *
     * Bigger picture:
     * Only a deleted source may hold no connection; the check keeps every live source readable by the sync.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void liveSourceWithoutConnection_isRefused() {
        Organization organization = createOrganization();
        UUID sourceId = insertSource(organization.getId(), insertConnection(organization.getId()), "Prod");

        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE kazan.backup_sources SET connection_id = NULL WHERE id = ?", sourceId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("backup_sources_connection_id_ck");
    }

    /**
     * Purpose:
     * Proves that a deleted source frees its name and resource, case ignored, for a new source of the organization.
     *
     * Bigger picture:
     * The unique keys cover live sources only, so the organization can follow the same server again after a delete.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void deletedSource_freesItsNameAndResource() {
        Organization organization = createOrganization();
        UUID connectionId = insertConnection(organization.getId());
        UUID sourceId = insertSource(organization.getId(), connectionId, "Prod");
        jdbcTemplate.update("UPDATE kazan.backup_sources SET deleted = TRUE WHERE id = ?", sourceId);
        String resourceId = jdbcTemplate.queryForObject("SELECT resource_id FROM kazan.backup_sources WHERE id = ?",
                String.class, sourceId);

        jdbcTemplate.update("""
                INSERT INTO kazan.backup_sources (organization_id, connection_id, system, resource_id, subscription_id,
                    resource_group, resource_name, name)
                VALUES (?, ?, 'AZURE_POSTGRESQL_FLEXIBLE', ?, ?, 'prod', 'x', 'Prod')
                """, organization.getId(), connectionId, resourceId.toUpperCase(), UUID.randomUUID());

        assertThat(count("SELECT count(*) FROM kazan.backup_sources WHERE organization_id = ? AND name = 'Prod'",
                organization.getId())).isEqualTo(2L);
    }

    @Test
    void deleteSource_deletesItsRuns() {
        Organization organization = createOrganization();
        UUID sourceId = insertSource(organization.getId(), insertConnection(organization.getId()), "Prod");
        insertRun(organization.getId(), sourceId, "backup_1", Instant.now());

        jdbcTemplate.update("DELETE FROM kazan.backup_sources WHERE id = ?", sourceId);

        assertThat(count("SELECT count(*) FROM kazan.backup_runs WHERE source_id = ?", sourceId)).isZero();
    }

    @Test
    void deleteOrganization_deletesSourcesAndRuns() {
        Organization organization = createOrganization();
        UUID sourceId = insertSource(organization.getId(), insertConnection(organization.getId()), "Prod");
        insertRun(organization.getId(), sourceId, "backup_1", Instant.now());

        jdbcTemplate.update("DELETE FROM shrine.organizations WHERE id = ?", organization.getId());

        assertThat(count("SELECT count(*) FROM kazan.backup_sources WHERE id = ?", sourceId)).isZero();
        assertThat(count("SELECT count(*) FROM kazan.backup_runs WHERE source_id = ?", sourceId)).isZero();
    }

    @Test
    void deleteCreator_keepsSourceAndClearsCreator() {
        Organization organization = createOrganization();
        User creator = createUser();
        UUID sourceId = insertSource(organization.getId(), insertConnection(organization.getId()), "Prod");
        jdbcTemplate.update("UPDATE kazan.backup_sources SET created_by_id = ? WHERE id = ?", creator.getId(), sourceId);

        jdbcTemplate.update("DELETE FROM shrine.users WHERE id = ?", creator.getId());

        assertThat(count("SELECT count(*) FROM kazan.backup_sources WHERE id = ? AND created_by_id IS NULL",
                sourceId)).isEqualTo(1L);
    }
}
