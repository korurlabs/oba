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
 * Saves and loads assets and the control links that point at them against the
 * Flyway-migrated PostgreSQL schema: the enums round-trip, a delete takes the control
 * links with it, the checks of the migration refuse rows that break their rules, and the
 * control side's link queries read the asset's controls.
 *
 * Each test creates its own organization and removes it in the cleanup (the rows go with it).
 */
class ComplianceAssetRepositoryIT extends ObaIntegrationTest {

    private final UUID organizationId = UUID.randomUUID();

    @Autowired
    private ComplianceAssetRepository assetRepository;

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

    private ComplianceAsset saveAsset(int number) {
        return assetRepository.saveAndFlush(ComplianceAsset.builder().organizationId(organizationId)
                .number(number).key("KAST-" + number).name("Asset " + number)
                .category(ComplianceAssetCategory.THIRD_PARTY_SERVICE).ownerRole("CTO").location("Azure")
                .confidentiality(ComplianceAssetLevel.HIGH).integrity(ComplianceAssetLevel.MEDIUM)
                .availability(ComplianceAssetLevel.LOW).status(ComplianceAssetStatus.ACTIVE).build());
    }

    private ComplianceControl saveControl(int number) {
        return controlRepository.saveAndFlush(ComplianceControl.builder().organizationId(organizationId)
                .number(number).key("KCTL-" + number).name("Control " + number).expected("expected").weight(5)
                .status(ComplianceControlStatus.DONE).build());
    }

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
        assertNull(loaded.get().getUpdatedBy());
        assertNotNull(loaded.get().getCreatedAt());
        assertTrue(assetRepository.findByIdAndOrganizationId(saved.getId(), UUID.randomUUID()).isEmpty());
    }

    @Test
    void asset_activeWithReason_isRefusedByTheDatabase() {
        assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() ->
                assetRepository.saveAndFlush(ComplianceAsset.builder().organizationId(organizationId).number(1)
                        .key("KAST-1").name("Laptop").category(ComplianceAssetCategory.HARDWARE).ownerRole("CTO")
                        .confidentiality(ComplianceAssetLevel.LOW).integrity(ComplianceAssetLevel.LOW)
                        .availability(ComplianceAssetLevel.LOW).status(ComplianceAssetStatus.ACTIVE)
                        .retirementReason("Still in use").build())));
    }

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

    @Test
    void asset_retiredWithoutReason_isRefusedByTheDatabase() {
        assertThrows(DataIntegrityViolationException.class, () -> inTransaction(() ->
                assetRepository.saveAndFlush(ComplianceAsset.builder().organizationId(organizationId).number(1)
                        .key("KAST-1").name("Old laptop").category(ComplianceAssetCategory.HARDWARE).ownerRole("CTO")
                        .confidentiality(ComplianceAssetLevel.LOW).integrity(ComplianceAssetLevel.LOW)
                        .availability(ComplianceAssetLevel.LOW).status(ComplianceAssetStatus.RETIRED).build())));
    }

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
