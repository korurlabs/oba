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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.projection.ComplianceControlLinkProjection;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlStatus;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Saves and loads assets and the control links that point at them against the Flyway-migrated PostgreSQL schema: the
 * enums round-trip, a delete takes the control links with it, the checks of the migration refuse rows that break their
 * rules, and the control side's link queries read the asset's controls.
 *
 * Bigger picture:
 * The asset register is the inventory that ISO/IEC 27001 risk assessment starts from, so the database itself must
 * refuse an inconsistent asset. Each test creates its own organization and removes it in the cleanup, and the rows go
 * with it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
class ComplianceAssetRepositoryIT extends ObaIntegrationTest {

    // The organization of this test; a fresh one per test keeps tests independent.
    private final UUID organizationId = UUID.randomUUID();

    // Repository under test.
    @Autowired
    private ComplianceAssetRepository assetRepository;

    // Owns the control to asset links, which are written from the control side.
    @Autowired
    private ComplianceControlRepository controlRepository;

    // Inserts the organization and counts rows past the JPA layer.
    @Autowired
    private JdbcTemplate jdbc;

    // Runs each step in its own transaction, as a request would.
    @Autowired
    private PlatformTransactionManager transactionManager;

    /**
     * Purpose:
     * Inserts the organization the assets of this test belong to.
     *
     * Bigger picture:
     * Assets reference their organization by foreign key.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @BeforeEach
    void insertOrganization() {
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                organizationId, "itest org " + organizationId);
    }

    /**
     * Purpose:
     * Deletes the organization of this test.
     *
     * Bigger picture:
     * The foreign keys cascade, so its assets and links go with it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM shrine.organizations WHERE id = ?", organizationId);
    }

    /**
     * Purpose:
     * Runs an action in a new transaction and returns its result.
     *
     * Bigger picture:
     * Lazy links can only be read and written inside a transaction, and committing each step proves what the database
     * stored.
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
     * Saves an active third-party service asset with the given number.
     *
     * Bigger picture:
     * Tests need valid assets whose number and key they know.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param number the asset number, which also forms its key
     * @return the saved asset
     */
    private ComplianceAsset saveAsset(int number) {
        return assetRepository.saveAndFlush(ComplianceAsset.builder().organizationId(organizationId)
                .number(number).key("KAST-" + number).name("Asset " + number)
                .category(ComplianceAssetCategory.THIRD_PARTY_SERVICE).ownerRole("CTO").location("Azure")
                .confidentiality(ComplianceAssetLevel.HIGH).integrity(ComplianceAssetLevel.MEDIUM)
                .availability(ComplianceAssetLevel.LOW).status(ComplianceAssetStatus.ACTIVE).build());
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
     * Checks that every enum and text of an asset survives a save and a load, and that another organization cannot
     * read it.
     *
     * Bigger picture:
     * The enums map to PostgreSQL enum types, so a mismatch shows only against the real schema.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void asset_savedAndLoaded_roundTripsItsEnumsAndTexts() {
        ComplianceAsset saved = inTransaction(() -> saveAsset(1));

        Optional<ComplianceAsset> loaded = assetRepository.findByIdAndOrganizationId(saved.getId(), organizationId);

        assertTrue(loaded.isPresent());
        assertEquals("KAST-1", loaded.get().getKey());
        assertEquals(ComplianceAssetCategory.THIRD_PARTY_SERVICE, loaded.get().getCategory());
        assertEquals(ComplianceAssetLevel.HIGH, loaded.get().getConfidentiality());
        assertEquals(ComplianceAssetLevel.MEDIUM, loaded.get().getIntegrity());
        assertEquals(ComplianceAssetLevel.LOW, loaded.get().getAvailability());
        assertEquals(ComplianceAssetStatus.ACTIVE, loaded.get().getStatus());
        assertEquals("Azure", loaded.get().getLocation());
        assertNull(loaded.get().getUpdatedById());
        assertNotNull(loaded.get().getCreatedAt());
        assertTrue(assetRepository.findByIdAndOrganizationId(saved.getId(), UUID.randomUUID()).isEmpty());
    }

    /**
     * Purpose:
     * Checks that an active asset with a retirement reason is refused.
     *
     * Bigger picture:
     * A retirement reason belongs only to a retired asset, and the check keeps the register consistent even if the
     * service misses it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void asset_activeWithReason_isRefusedByTheDatabase() {
        assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() ->
                assetRepository.saveAndFlush(ComplianceAsset.builder().organizationId(organizationId).number(1)
                        .key("KAST-1").name("Laptop").category(ComplianceAssetCategory.HARDWARE).ownerRole("CTO")
                        .confidentiality(ComplianceAssetLevel.LOW).integrity(ComplianceAssetLevel.LOW)
                        .availability(ComplianceAssetLevel.LOW).status(ComplianceAssetStatus.ACTIVE)
                        .retirementReason("Still in use").build())));
    }

    /**
     * Purpose:
     * Checks that a blank name and the number zero are refused.
     *
     * Bigger picture:
     * Numbers start at 1 because keys are built from them, and every asset needs a name to be found in the register.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void asset_blankNameOrNumberZero_isRefusedByTheDatabase() {
        assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() ->
                assetRepository.saveAndFlush(ComplianceAsset.builder().organizationId(organizationId).number(1)
                        .key("KAST-1").name("  ").category(ComplianceAssetCategory.HARDWARE).ownerRole("CTO")
                        .confidentiality(ComplianceAssetLevel.LOW).integrity(ComplianceAssetLevel.LOW)
                        .availability(ComplianceAssetLevel.LOW).status(ComplianceAssetStatus.ACTIVE).build())));
        assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() ->
                assetRepository.saveAndFlush(ComplianceAsset.builder().organizationId(organizationId).number(0)
                        .key("KAST-0").name("Laptop").category(ComplianceAssetCategory.HARDWARE).ownerRole("CTO")
                        .confidentiality(ComplianceAssetLevel.LOW).integrity(ComplianceAssetLevel.LOW)
                        .availability(ComplianceAssetLevel.LOW).status(ComplianceAssetStatus.ACTIVE).build())));
    }

    /**
     * Purpose:
     * Checks that a retired asset without a retirement reason is refused.
     *
     * Bigger picture:
     * An auditor must be able to see why an asset left the inventory.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void asset_retiredWithoutReason_isRefusedByTheDatabase() {
        assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() ->
                assetRepository.saveAndFlush(ComplianceAsset.builder().organizationId(organizationId).number(1)
                        .key("KAST-1").name("Old laptop").category(ComplianceAssetCategory.HARDWARE).ownerRole("CTO")
                        .confidentiality(ComplianceAssetLevel.LOW).integrity(ComplianceAssetLevel.LOW)
                        .availability(ComplianceAssetLevel.LOW).status(ComplianceAssetStatus.RETIRED).build())));
    }

    /**
     * Purpose:
     * Checks that deleting an asset removes its row and its control links.
     *
     * Bigger picture:
     * A control must not keep protecting an asset that no longer exists.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void asset_deleted_isGoneWithItsControlLinks() {
        ComplianceAsset saved = inTransaction(() -> saveAsset(1));
        ComplianceControl control = inTransaction(() -> saveControl(1));
        inTransaction(() -> {
            ComplianceControl managed = controlRepository.findByIdAndOrganizationId(control.getId(), organizationId)
                    .get();
            managed.getAssets().add(assetRepository.getReferenceById(saved.getId()));
            return controlRepository.saveAndFlush(managed);
        });

        inTransaction(() -> {
            assetRepository.delete(assetRepository.findByIdAndOrganizationId(saved.getId(), organizationId).get());
            return null;
        });

        assertTrue(assetRepository.findByIdAndOrganizationId(saved.getId(), organizationId).isEmpty());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM kazan.compliance_assets WHERE id = ?",
                Integer.class, saved.getId()));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM kazan.compliance_control_assets WHERE asset_id = ?",
                Integer.class, saved.getId()));
    }

    /**
     * Purpose:
     * Checks that a lookup by ids answers in number order and only the assets of the organization.
     *
     * Bigger picture:
     * Link requests name assets by id, and an id of another organization must never resolve.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void assets_byIds_comeInNumberOrderAndOnlyOfTheOrganization() {
        ComplianceAsset second = inTransaction(() -> saveAsset(2));
        ComplianceAsset first = inTransaction(() -> saveAsset(1));

        List<ComplianceAsset> found = assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId,
                List.of(second.getId(), first.getId()));

        assertEquals(2, found.size());
        assertEquals(first.getId(), found.get(0).getId());
        assertTrue(assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(UUID.randomUUID(),
                List.of(first.getId())).isEmpty());
    }

    /**
     * Purpose:
     * Checks that a link saved through the control is read by the asset side's link queries.
     *
     * Bigger picture:
     * The link is owned by the control but shown on the asset, so both sides must read the same join table.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void controlLinks_savedThroughTheControl_areReadFromTheAssetSide() {
        ComplianceAsset asset = inTransaction(() -> saveAsset(1));
        ComplianceControl control = inTransaction(() -> saveControl(1));
        inTransaction(() -> {
            ComplianceControl managed = controlRepository.findByIdAndOrganizationId(control.getId(), organizationId)
                    .get();
            managed.getAssets().add(assetRepository.getReferenceById(asset.getId()));
            return controlRepository.saveAndFlush(managed);
        });

        List<ComplianceControlLinkProjection> links = controlRepository.findAssetLinksByAssetIds(organizationId,
                List.of(asset.getId()));

        assertEquals(1, links.size());
        assertEquals(asset.getId(), links.get(0).getOwnerId());
        assertEquals(control.getId(), links.get(0).getControlId());
        assertEquals("KCTL-1", links.get(0).getControlKey());
        assertEquals(List.of(asset.getId()), controlRepository.findAssetIds(organizationId, control.getId()));
        assertEquals(1, controlRepository.findByOrganizationIdAndAssets_Id(organizationId, asset.getId()).size());
    }
}
