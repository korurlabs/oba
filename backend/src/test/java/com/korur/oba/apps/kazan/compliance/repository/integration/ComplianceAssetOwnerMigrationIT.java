package com.korur.oba.apps.kazan.compliance.repository.integration;

// 1. Framework-level
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.ObaIntegrationTest;
import com.korur.oba.support.ScratchDatabases;

/**
 * Purpose:
 * Proves V1_2_209 on a scratch database: every asset with an owner role gets the earliest joined active, live OWNER
 * of its organization as owner, a find never reviewed keeps no owner, an organization with owned assets but no such
 * OWNER stops the migration naming it, and the inventory check now requires owner_id.
 *
 * Bigger picture:
 * ISO/IEC 27001 A.5.9 asks for an accountable owner of every inventory asset, so the free text owner role becomes a
 * member. The schema at 1.2.208 is built once for the class and every test seeds and migrates its own copy on the
 * server of the application's database (see ScratchDatabases), so the database the application runs on is never
 * touched.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-16
 * @updated 2026-12-16
 */
@DisplayName("V1_2_209 asset owner from role to member")
class ComplianceAssetOwnerMigrationIT extends ObaIntegrationTest {

    // The schema before the owner becomes a member.
    private static final String BEFORE = "1.2.208";

    // The migration under test.
    private static final String AFTER = "1.2.209";

    // The template database at BEFORE, copied for every test.
    private static ScratchDatabases databases;

    // The copy of this test.
    private String scratchName;

    // Seeds and reads the copy.
    private JdbcTemplate jdbc;

    // Spaces the membership join times, so the earliest member is the one created first.
    private int joinDay;

    /**
     * Purpose:
     * Builds the template database at the schema before the migration.
     *
     * Bigger picture:
     * Migrating once per class keeps the tests fast; each test works on its own copy.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param dataSource the connection settings of the application's database server
     * @throws SQLException if the template cannot be created
     */
    @BeforeAll
    static void createTemplate(@Autowired DataSourceProperties dataSource) throws SQLException {
        databases = ScratchDatabases.migratedTo(dataSource, BEFORE);
    }

    /**
     * Purpose:
     * Drops the template database.
     *
     * Bigger picture:
     * Leaves the database server as the class found it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @throws SQLException if the template cannot be dropped
     */
    @AfterAll
    static void dropTemplate() throws SQLException {
        // The template exists only when the class set-up got that far.
        if (databases != null) {
            databases.close();
        }
    }

    /**
     * Purpose:
     * Copies the template for one test and connects to the copy.
     *
     * Bigger picture:
     * Each test seeds its own rows, so no test sees another's data.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @throws SQLException if the copy cannot be created
     */
    @BeforeEach
    void createScratchDatabase() throws SQLException {
        scratchName = databases.createCopy();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                databases.urlOf(scratchName), databases.username(), databases.password()));
        joinDay = 0;
    }

    /**
     * Purpose:
     * Drops the copy of the test.
     *
     * Bigger picture:
     * Leaves only the template for the next test.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @throws SQLException if the copy cannot be dropped
     */
    @AfterEach
    void dropScratchDatabase() throws SQLException {
        // The copy exists only when the test set-up got that far.
        if (scratchName != null) {
            databases.drop(scratchName);
        }
    }

    /**
     * Purpose:
     * Stores an active organization.
     *
     * Bigger picture:
     * Every asset and membership belongs to an organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @return the ID of the organization
     */
    private UUID anOrganization() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')", id, "org " + id);
        return id;
    }

    /**
     * Purpose:
     * Stores a user and its membership of the organization, joined one day after the membership stored before it.
     *
     * Bigger picture:
     * The backfill picks the owner by membership role, status, deletion and join time.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param organizationId the organization
     * @param role the membership role, such as OWNER or ADMIN
     * @param status ACTIVE or DISABLED
     * @param deleted whether the membership is soft deleted
     * @return the ID of the user
     */
    private UUID aMember(UUID organizationId, String role, String status, boolean deleted) {
        UUID userId = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.users (id, email) VALUES (?, ?)", userId, userId + "@example.test");
        joinDay = joinDay + 1;
        jdbc.update("INSERT INTO shrine.organization_members (id, organization_id, user_id, role, status, deleted, "
                + "created_at) VALUES (?, ?, ?, ?::shrine_organization_member_role_enum, "
                + "?::shrine_organization_member_status_enum, ?, "
                + "TIMESTAMPTZ '2025-01-01 00:00:00+00' + (? * INTERVAL '1 day'))",
                UUID.randomUUID(), organizationId, userId, role, status, deleted, joinDay);
        return userId;
    }

    /**
     * Purpose:
     * Stores a hand-made asset with the CTO owner role and HIGH ratings in the given status.
     *
     * Bigger picture:
     * A hand-made asset always had an owner role, so the backfill must give it an owner.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param organizationId the organization
     * @param number the asset number
     * @param status ACTIVE or RETIRED
     * @return the ID of the asset
     */
    private UUID aHandMadeAsset(UUID organizationId, int number, String status) {
        UUID id = UUID.randomUUID();
        String retirementReason = null;
        // A retired asset carries its reason, as the database requires.
        if ("RETIRED".equals(status)) {
            retirementReason = "replaced";
        }
        jdbc.update("INSERT INTO kazan.compliance_assets (id, organization_id, number, key, name, category, "
                + "owner_role, confidentiality, integrity, availability, status, retirement_reason) "
                + "VALUES (?, ?, ?, ?, 'Cluster', 'SOFTWARE', 'CTO', 'HIGH', 'HIGH', 'HIGH', "
                + "?::kazan_compliance_asset_status_enum, ?)",
                id, organizationId, number, "KAST-" + number, status, retirementReason);
        return id;
    }

    /**
     * Purpose:
     * Stores a GitHub find waiting for review, with or without an owner role from an earlier review.
     *
     * Bigger picture:
     * A find sent back to NEW keeps its owner role and gets an owner; a find never reviewed has none and keeps none.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param organizationId the organization
     * @param ownerRole the owner role of an earlier review, or null
     * @return the ID of the find
     */
    private UUID aNewFind(UUID organizationId, String ownerRole) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO kazan.compliance_assets (id, organization_id, name, category, owner_role, source, "
                + "discovery_status, resource_type, external_id, first_seen_at, last_seen_at) "
                + "VALUES (?, ?, 'oba', 'SOFTWARE', ?, 'GITHUB', 'NEW', 'GITHUB_REPOSITORY', ?, now(), now())",
                id, organizationId, ownerRole, id.toString());
        return id;
    }

    /**
     * Purpose:
     * Reads the owner of an asset after the migration.
     *
     * Bigger picture:
     * The tests compare it with the member the backfill should pick.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param assetId the asset
     * @return the owner's user ID, or null
     */
    private UUID theOwnerOf(UUID assetId) {
        return jdbc.queryForObject("SELECT owner_id FROM kazan.compliance_assets WHERE id = ?", UUID.class, assetId);
    }

    /**
     * Purpose:
     * Lists the columns of the asset table.
     *
     * Bigger picture:
     * Shows whether owner_role is gone or, after a failed migration, still there.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @return the column names
     */
    private List<String> theAssetColumns() {
        return jdbc.queryForList("SELECT column_name FROM information_schema.columns WHERE table_schema = 'kazan' "
                + "AND table_name = 'compliance_assets'", String.class);
    }

    /**
     * Purpose:
     * Checks that every asset with an owner role gets the earliest joined active, live OWNER.
     *
     * Bigger picture:
     * That OWNER is the one person who certainly may act for the organization until an administrator reassigns owners.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Test
    @DisplayName("Every asset with an owner role gets the earliest joined active, live OWNER of its organization")
    void ownedAssets_getTheEarliestActiveLiveOwner() {
        // Arrange
        // Earlier members that may not be picked: a disabled OWNER, a removed OWNER and an ADMIN.
        UUID organizationId = anOrganization();
        aMember(organizationId, "OWNER", "DISABLED", false);
        aMember(organizationId, "OWNER", "ACTIVE", true);
        aMember(organizationId, "ADMIN", "ACTIVE", false);
        // The first active, live OWNER, and one who joined after.
        UUID firstOwner = aMember(organizationId, "OWNER", "ACTIVE", false);
        aMember(organizationId, "OWNER", "ACTIVE", false);
        // An active and a retired hand-made asset, and a find sent back to NEW that kept its owner role.
        UUID activeAsset = aHandMadeAsset(organizationId, 1, "ACTIVE");
        UUID retiredAsset = aHandMadeAsset(organizationId, 2, "RETIRED");
        UUID reviewedFind = aNewFind(organizationId, "CTO");

        // Act
        databases.migrate(scratchName, AFTER);

        // Assert: each of them is owned by the first active, live OWNER.
        assertThat(theOwnerOf(activeAsset)).isEqualTo(firstOwner);
        assertThat(theOwnerOf(retiredAsset)).isEqualTo(firstOwner);
        assertThat(theOwnerOf(reviewedFind)).isEqualTo(firstOwner);
    }

    /**
     * Purpose:
     * Checks that a find never reviewed keeps no owner and needs no OWNER in its organization.
     *
     * Bigger picture:
     * A find gets an owner only when a review takes it IN_SCOPE, so the migration must not invent one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Test
    @DisplayName("A find never reviewed keeps no owner, even in an organization without an OWNER")
    void unreviewedFind_keepsNoOwner() {
        // Arrange: an organization without members whose only asset is a find never reviewed.
        UUID organizationId = anOrganization();
        UUID find = aNewFind(organizationId, null);

        // Act
        databases.migrate(scratchName, AFTER);

        // Assert: the find has no owner, and the migration did not need one.
        assertThat(theOwnerOf(find)).isNull();
    }

    /**
     * Purpose:
     * Checks that owned assets without an active, live OWNER stop the migration, naming the organization.
     *
     * Bigger picture:
     * The migration refuses to invent an owner, and the message tells the operator which organization to fix.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Test
    @DisplayName("An organization with owned assets but no active, live OWNER stops the migration, naming it")
    void ownedAssetsWithoutOwner_failsNamingTheOrganization() {
        // Arrange: an organization whose only OWNER is disabled, with a hand-made asset.
        UUID organizationId = anOrganization();
        aMember(organizationId, "OWNER", "DISABLED", false);
        aMember(organizationId, "ADMIN", "ACTIVE", false);
        aHandMadeAsset(organizationId, 1, "ACTIVE");

        // Act and Assert: the migration fails with a message that names the organization.
        assertThatThrownBy(() -> databases.migrate(scratchName, AFTER))
                .isInstanceOf(FlywayException.class)
                .hasMessageContaining(organizationId.toString());
        // Assert: the migration rolled back, so the owner role is still there.
        assertThat(theAssetColumns()).contains("owner_role").doesNotContain("owner_id");
    }

    /**
     * Purpose:
     * Checks that owner_id replaced owner_role, the owner index exists and the inventory check requires an owner.
     *
     * Bigger picture:
     * Every inventory asset needs an accountable owner, which the database keeps enforcing on the new column.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     */
    @Test
    @DisplayName("owner_role is gone, the owner index exists and a hand-made asset without an owner is refused")
    void migration_replacesTheColumnAndKeepsTheInventoryCheck() {
        // Arrange: an organization with an active OWNER.
        UUID organizationId = anOrganization();
        aMember(organizationId, "OWNER", "ACTIVE", false);

        // Act
        databases.migrate(scratchName, AFTER);

        // Assert: owner_id replaced owner_role and the owner index exists.
        assertThat(theAssetColumns()).contains("owner_id").doesNotContain("owner_role");
        List<String> indexes = jdbc.queryForList("SELECT indexname FROM pg_indexes WHERE schemaname = 'kazan' "
                + "AND tablename = 'compliance_assets'", String.class);
        assertThat(indexes).contains("compliance_assets_organization_id_owner_id_idx");
        // Assert: the inventory check refuses a hand-made asset without an owner.
        assertThatThrownBy(() -> jdbc.update("INSERT INTO kazan.compliance_assets (id, organization_id, number, key, "
                + "name, category, confidentiality, integrity, availability) VALUES (?, ?, 1, 'KAST-01', 'Cluster', "
                + "'SOFTWARE', 'HIGH', 'HIGH', 'HIGH')", UUID.randomUUID(), organizationId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("compliance_assets_keyed_ck");
    }
}
