package com.korur.oba.apps.kazan.compliance.repository.integration;

// 1. Framework-level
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
 * Proves V1_2_216 on a scratch database: an asset stores the supplier it names, deleting the supplier in Otak clears
 * only the link and keeps the asset, a relation of another organization cannot be linked, and the supplier index
 * exists.
 *
 * Bigger picture:
 * ISO/IEC 27001 A.5.19 to A.5.22 ask which supplier provides each service, and Otak owns the suppliers. The schema at
 * the migration is built once for the class and every test works on its own copy on the server of the application's
 * database (see ScratchDatabases), so the database the application runs on is never touched.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-19
 * @updated 2026-12-19
 */
@DisplayName("V1_2_216 compliance asset supplier link")
class ComplianceAssetSupplierMigrationIT extends ObaIntegrationTest {

    // The migration under test.
    private static final String AFTER = "1.2.216";

    // The template database at AFTER, copied for every test.
    private static ScratchDatabases databases;

    // The copy of this test.
    private String scratchName;

    // Seeds and reads the copy.
    private JdbcTemplate jdbc;

    /**
     * Purpose:
     * Builds the template database at the schema of the migration.
     *
     * Bigger picture:
     * Migrating once per class keeps the tests fast; each test works on its own copy.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param dataSource the connection settings of the application's database server
     * @throws SQLException if the template cannot be created
     */
    @BeforeAll
    static void createTemplate(@Autowired DataSourceProperties dataSource) throws SQLException {
        databases = ScratchDatabases.migratedTo(dataSource, AFTER);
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
     * @since 2026-12-19
     * @updated 2026-12-19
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
     * @since 2026-12-19
     * @updated 2026-12-19
     * @throws SQLException if the copy cannot be created
     */
    @BeforeEach
    void createScratchDatabase() throws SQLException {
        scratchName = databases.createCopy();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                databases.urlOf(scratchName), databases.username(), databases.password()));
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
     * @since 2026-12-19
     * @updated 2026-12-19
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
     * Every asset and relation belongs to an organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @return the ID of the organization
     */
    private UUID anOrganization() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')", id, "org " + id);
        return id;
    }

    /**
     * Purpose:
     * Stores a supplier relation of the organization in Otak.
     *
     * Bigger picture:
     * The asset links to it; a supplier has no pipeline stage.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param organizationId the organization
     * @return the ID of the relation
     */
    private UUID aSupplier(UUID organizationId) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO otak.relations (id, name, type, organization_id) VALUES (?, 'Microsoft', "
                + "'SUPPLIER', ?)", id, organizationId);
        return id;
    }

    /**
     * Purpose:
     * Stores a hand-made asset of the organization with the given supplier.
     *
     * Bigger picture:
     * The foreign key is checked on this insert.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param organizationId the organization
     * @param supplierId the supplier relation, or null
     * @return the ID of the asset
     */
    private UUID anAssetSuppliedBy(UUID organizationId, UUID supplierId) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO kazan.compliance_assets (id, organization_id, number, key, name, category, owner_id, "
                + "supplier_id, confidentiality, integrity, availability) VALUES (?, ?, 1, 'KAST-01', 'Office 365', "
                + "'THIRD_PARTY_SERVICE', ?, ?, 'HIGH', 'HIGH', 'HIGH')",
                id, organizationId, UUID.randomUUID(), supplierId);
        return id;
    }

    /**
     * Purpose:
     * Reads the supplier of an asset.
     *
     * Bigger picture:
     * The tests compare it with the supplier the asset was stored with.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param assetId the asset
     * @return the supplier's relation ID, or null
     */
    private UUID theSupplierOf(UUID assetId) {
        return jdbc.queryForObject("SELECT supplier_id FROM kazan.compliance_assets WHERE id = ?", UUID.class, assetId);
    }

    /**
     * Purpose:
     * Checks that deleting the supplier in Otak clears the link and keeps the asset.
     *
     * Bigger picture:
     * Otak owns its suppliers, so Kazan never blocks their delete; the asset stays in the inventory without one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     */
    @Test
    @DisplayName("Deleting the supplier in Otak clears the asset's supplier and keeps the asset")
    void supplierDeleted_clearsTheLinkAndKeepsTheAsset() {
        // Arrange: an asset that names a supplier of its organization.
        UUID organizationId = anOrganization();
        UUID supplierId = aSupplier(organizationId);
        UUID assetId = anAssetSuppliedBy(organizationId, supplierId);
        assertThat(theSupplierOf(assetId)).isEqualTo(supplierId);

        // Act
        jdbc.update("DELETE FROM otak.relations WHERE id = ?", supplierId);

        // Assert: the asset is still there, with its organization, and without a supplier.
        assertThat(theSupplierOf(assetId)).isNull();
        UUID assetOrganization = jdbc.queryForObject(
                "SELECT organization_id FROM kazan.compliance_assets WHERE id = ?", UUID.class, assetId);
        assertThat(assetOrganization).isEqualTo(organizationId);
    }

    /**
     * Purpose:
     * Checks that an asset cannot name a relation of another organization.
     *
     * Bigger picture:
     * The composite foreign key keeps a link inside its tenant, whatever the application sends.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     */
    @Test
    @DisplayName("An asset cannot name a supplier of another organization")
    void foreignSupplier_isRefused() {
        // Arrange: a supplier of another organization.
        UUID organizationId = anOrganization();
        UUID foreignSupplierId = aSupplier(anOrganization());

        // Act and Assert: the foreign key refuses the link.
        assertThatThrownBy(() -> anAssetSuppliedBy(organizationId, foreignSupplierId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("compliance_assets_supplier_id_organization_id_fk");
    }

    /**
     * Purpose:
     * Checks that an asset without a supplier is stored and the supplier index exists.
     *
     * Bigger picture:
     * The supplier is optional for every category, and the index serves the assets of a supplier.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     */
    @Test
    @DisplayName("An asset without a supplier is stored, and the supplier index exists")
    void noSupplier_isStoredAndTheIndexExists() {
        // Arrange
        UUID organizationId = anOrganization();

        // Act
        UUID assetId = anAssetSuppliedBy(organizationId, null);

        // Assert: the asset has no supplier and the index exists.
        assertThat(theSupplierOf(assetId)).isNull();
        List<String> indexes = jdbc.queryForList("SELECT indexname FROM pg_indexes WHERE schemaname = 'kazan' "
                + "AND tablename = 'compliance_assets'", String.class);
        assertThat(indexes).contains("compliance_assets_organization_id_supplier_id_idx");
    }
}
