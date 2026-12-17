package com.korur.oba.apps.kazan.compliance.repository.integration;

// 1. Framework-level
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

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
 * @updated 2026-12-07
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
     * @updated 2026-12-07
     * @param number the asset number, which also forms its key
     * @return the saved asset
     */
    private ComplianceAsset anActiveAsset(int number) {
        return assetRepository.saveAndFlush(ComplianceAsset.builder().organizationId(organizationId)
                .number(number).key("KAST-" + number).name("Asset " + number)
                .category(ComplianceAssetCategory.THIRD_PARTY_SERVICE).ownerId(UUID.randomUUID()).location("Azure")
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
     * @updated 2026-12-07
     * @param number the control number, which also forms its key
     * @return the saved control
     */
    private ComplianceControl aDoneControl(int number) {
        return controlRepository.saveAndFlush(ComplianceControl.builder().organizationId(organizationId)
                .number(number).key("KCTL-" + number).name("Control " + number).expected("expected").weight(5)
                .status(ComplianceControlStatus.DONE).build());
    }

    /**
     * Purpose:
     * Links a control to an asset it protects, through the control's asset set.
     *
     * Bigger picture:
     * The control owns the link, so the test writes it the way the control service does.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param control the control that protects the asset
     * @param asset the protected asset
     */
    private void letTheControlProtectTheAsset(ComplianceControl control, ComplianceAsset asset) {
        inTransaction(() -> {
            ComplianceControl managedControl = controlRepository.findByIdAndOrganizationId(control.getId(),
                    organizationId).get();
            managedControl.getAssets().add(assetRepository.getReferenceById(asset.getId()));
            return controlRepository.saveAndFlush(managedControl);
        });
    }

    @Nested
    @DisplayName("Saving and loading an asset")
    class SaveAndLoad {

        @Test
        @DisplayName("Every enum and text of an asset survives a save and a load, because the enums map to PostgreSQL enum types")
        void savedAsset_roundTripsItsEnumsAndTexts() {
            // Arrange: an active third-party service asset is saved.
            ComplianceAsset savedAsset = inTransaction(() -> anActiveAsset(1));

            // Act: the asset is loaded in its organization.
            Optional<ComplianceAsset> loadedAsset = assetRepository.findByIdAndOrganizationId(savedAsset.getId(),
                    organizationId);

            // Assert: the key, the enums and the texts are as saved, and nobody has edited it yet.
            assertTrue(loadedAsset.isPresent());
            assertEquals("KAST-1", loadedAsset.get().getKey());
            assertEquals(ComplianceAssetCategory.THIRD_PARTY_SERVICE, loadedAsset.get().getCategory());
            assertEquals(ComplianceAssetLevel.HIGH, loadedAsset.get().getConfidentiality());
            assertEquals(ComplianceAssetLevel.MEDIUM, loadedAsset.get().getIntegrity());
            assertEquals(ComplianceAssetLevel.LOW, loadedAsset.get().getAvailability());
            assertEquals(ComplianceAssetStatus.ACTIVE, loadedAsset.get().getStatus());
            assertEquals("Azure", loadedAsset.get().getLocation());
            assertNull(loadedAsset.get().getUpdatedById());
            assertNotNull(loadedAsset.get().getCreatedAt());
        }

        @Test
        @DisplayName("Another organization cannot load the asset")
        void assetOfAnotherOrganization_isNotFound() {
            // Arrange: an asset of this organization is saved.
            ComplianceAsset savedAsset = inTransaction(() -> anActiveAsset(1));

            // Act: another organization looks the asset up.
            Optional<ComplianceAsset> assetSeenByAnotherOrganization = assetRepository.findByIdAndOrganizationId(
                    savedAsset.getId(), UUID.randomUUID());

            // Assert: it is not found.
            assertTrue(assetSeenByAnotherOrganization.isEmpty());
        }
    }

    @Nested
    @DisplayName("The database checks on an asset")
    class DatabaseChecks {

        @Test
        @DisplayName("An active asset with a retirement reason is refused, because the reason belongs only to a retired asset")
        void activeWithReason_isRefused() {
            // Arrange: the organization exists (see setUp).

            // Act and Assert: saving an active asset with a retirement reason is refused.
            assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() ->
                    assetRepository.saveAndFlush(ComplianceAsset.builder().organizationId(organizationId).number(1)
                            .key("KAST-1").name("Laptop").category(ComplianceAssetCategory.HARDWARE).ownerId(UUID.randomUUID())
                            .confidentiality(ComplianceAssetLevel.LOW).integrity(ComplianceAssetLevel.LOW)
                            .availability(ComplianceAssetLevel.LOW).status(ComplianceAssetStatus.ACTIVE)
                            .retirementReason("Still in use").build())));
        }

        @Test
        @DisplayName("A blank name is refused, because every asset needs a name to be found in the register")
        void blankName_isRefused() {
            // Arrange: the organization exists (see setUp).

            // Act and Assert: saving an asset with a blank name is refused.
            assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() ->
                    assetRepository.saveAndFlush(ComplianceAsset.builder().organizationId(organizationId).number(1)
                            .key("KAST-1").name("  ").category(ComplianceAssetCategory.HARDWARE).ownerId(UUID.randomUUID())
                            .confidentiality(ComplianceAssetLevel.LOW).integrity(ComplianceAssetLevel.LOW)
                            .availability(ComplianceAssetLevel.LOW).status(ComplianceAssetStatus.ACTIVE).build())));
        }

        @Test
        @DisplayName("The number zero is refused, because numbers start at 1 and keys are built from them")
        void numberZero_isRefused() {
            // Arrange: the organization exists (see setUp).

            // Act and Assert: saving an asset numbered 0 is refused.
            assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() ->
                    assetRepository.saveAndFlush(ComplianceAsset.builder().organizationId(organizationId).number(0)
                            .key("KAST-0").name("Laptop").category(ComplianceAssetCategory.HARDWARE).ownerId(UUID.randomUUID())
                            .confidentiality(ComplianceAssetLevel.LOW).integrity(ComplianceAssetLevel.LOW)
                            .availability(ComplianceAssetLevel.LOW).status(ComplianceAssetStatus.ACTIVE).build())));
        }

        @Test
        @DisplayName("A retired asset without a retirement reason is refused, so an auditor can see why it left the inventory")
        void retiredWithoutReason_isRefused() {
            // Arrange: the organization exists (see setUp).

            // Act and Assert: saving a retired asset without a reason is refused.
            assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() ->
                    assetRepository.saveAndFlush(ComplianceAsset.builder().organizationId(organizationId).number(1)
                            .key("KAST-1").name("Old laptop").category(ComplianceAssetCategory.HARDWARE)
                            .ownerId(UUID.randomUUID()).confidentiality(ComplianceAssetLevel.LOW)
                            .integrity(ComplianceAssetLevel.LOW).availability(ComplianceAssetLevel.LOW)
                            .status(ComplianceAssetStatus.RETIRED).build())));
        }
    }

    @Nested
    @DisplayName("Deleting an asset")
    class Delete {

        @Test
        @DisplayName("A deleted asset is gone with its control links, so no control keeps protecting an asset that no longer exists")
        void protectedAsset_isGoneWithItsControlLinks() {
            // Arrange: a control protects the asset.
            ComplianceAsset protectedAsset = inTransaction(() -> anActiveAsset(1));
            ComplianceControl control = inTransaction(() -> aDoneControl(1));
            letTheControlProtectTheAsset(control, protectedAsset);

            // Act: the asset is deleted.
            inTransaction(() -> {
                assetRepository.delete(assetRepository.findByIdAndOrganizationId(protectedAsset.getId(),
                        organizationId).get());
                return null;
            });

            // Assert: neither the asset nor its control link is left.
            assertTrue(assetRepository.findByIdAndOrganizationId(protectedAsset.getId(), organizationId).isEmpty());
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM kazan.compliance_assets WHERE id = ?",
                    Integer.class, protectedAsset.getId()));
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM kazan.compliance_control_assets "
                    + "WHERE asset_id = ?", Integer.class, protectedAsset.getId()));
        }
    }

    @Nested
    @DisplayName("Looking assets up by their ids")
    class FindByIds {

        @Test
        @DisplayName("Assets named by id come in number order and only of the organization, so an id of another organization never resolves")
        void namedAssets_comeInNumberOrderAndOnlyOfTheOrganization() {
            // Arrange: two assets saved out of number order.
            ComplianceAsset secondAsset = inTransaction(() -> anActiveAsset(2));
            ComplianceAsset firstAsset = inTransaction(() -> anActiveAsset(1));

            // Act: the organization and another organization look them up by id.
            List<ComplianceAsset> namedAssets = assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(
                    organizationId, List.of(secondAsset.getId(), firstAsset.getId()));
            List<ComplianceAsset> assetsSeenByAnotherOrganization = assetRepository
                    .findByOrganizationIdAndIdInOrderByNumberAsc(UUID.randomUUID(), List.of(firstAsset.getId()));

            // Assert: both come back, the first number first, and the other organization gets none.
            assertEquals(2, namedAssets.size());
            assertEquals(firstAsset.getId(), namedAssets.get(0).getId());
            assertTrue(assetsSeenByAnotherOrganization.isEmpty());
        }
    }

    @Nested
    @DisplayName("Reading the controls of an asset")
    class ControlLinks {

        @Test
        @DisplayName("A link saved through the control is read from the asset side, because both sides read the same join table")
        void linkSavedThroughTheControl_isReadFromTheAssetSide() {
            // Arrange: a control protects the asset.
            ComplianceAsset protectedAsset = inTransaction(() -> anActiveAsset(1));
            ComplianceControl control = inTransaction(() -> aDoneControl(1));
            letTheControlProtectTheAsset(control, protectedAsset);

            // Act: the asset's control links are read.
            List<ComplianceControlLinkProjection> controlsOfTheAsset = controlRepository.findAssetLinksByAssetIds(
                    organizationId, List.of(protectedAsset.getId()));

            // Assert: the one link names the asset and the control with its key, and the control is found by asset.
            assertEquals(1, controlsOfTheAsset.size());
            assertEquals(protectedAsset.getId(), controlsOfTheAsset.get(0).getOwnerId());
            assertEquals(control.getId(), controlsOfTheAsset.get(0).getControlId());
            assertEquals("KCTL-1", controlsOfTheAsset.get(0).getControlKey());
            assertEquals(1, controlRepository.findByOrganizationIdAndAssets_Id(organizationId,
                    protectedAsset.getId()).size());
        }
    }
}
