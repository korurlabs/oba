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
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetQueryRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.specification.ComplianceAssetSpecification;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Saves discovered assets against the Flyway-migrated schema: a find without a key round-trips
 * its provider columns, the checks of the discovery migration refuse rows that break the review
 * rules, a find is unique per type and organization, a part never crosses organizations, and the counts
 * of the sources read the right rows.
 *
 * Each test creates its own organizations and removes them in the cleanup (the rows go with them).
 */
class ComplianceAssetDiscoveryRepositoryIT extends ObaIntegrationTest {

    private static final Instant SEEN_AT = Instant.parse("2026-12-06T05:00:00Z");

    private final UUID organizationId = UUID.randomUUID();
    private final UUID otherOrganizationId = UUID.randomUUID();

    @Autowired
    private ComplianceAssetRepository assetRepository;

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
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM shrine.organizations WHERE id IN (?, ?)", organizationId, otherOrganizationId);
    }

    private <T> T inTransaction(Supplier<T> action) {
        return new TransactionTemplate(transactionManager).execute(status -> action.get());
    }

    private ComplianceAsset.ComplianceAssetBuilder<?, ?> find(UUID organization, String externalId) {
        return ComplianceAsset.builder().organizationId(organization).name(externalId)
                .category(ComplianceAssetCategory.SOFTWARE).location("GitHub")
                .source(ComplianceAssetSource.GITHUB).resourceType(ComplianceAssetResourceType.GITHUB_REPOSITORY)
                .externalId(externalId).resourceName("example-org/" + externalId)
                .discoveryStatus(ComplianceAssetDiscoveryStatus.NEW).firstSeenAt(SEEN_AT).lastSeenAt(SEEN_AT);
    }

    private ComplianceAsset save(ComplianceAsset.ComplianceAssetBuilder<?, ?> builder) {
        return inTransaction(() -> assetRepository.saveAndFlush(builder.build()));
    }

    private ComplianceAsset.ComplianceAssetBuilder<?, ?> keyed(ComplianceAsset.ComplianceAssetBuilder<?, ?> builder,
                                                               int number) {
        return builder.number(number).key("BM-" + number).ownerRole("CTO")
                .confidentiality(ComplianceAssetLevel.HIGH).integrity(ComplianceAssetLevel.HIGH)
                .availability(ComplianceAssetLevel.LOW);
    }

    @Test
    void newFind_withoutKey_roundTripsItsProviderColumns() {
        UUID subscriptionId = UUID.randomUUID();
        ComplianceAsset saved = save(find(organizationId, "101").subscriptionId(subscriptionId)
                .resourceGroup("rg-prod").region("westeurope").detail("private")
                .tags(Map.of("kazan-asset", "KAST-03", "env", "prod")));

        Optional<ComplianceAsset> loaded = assetRepository.findByIdAndOrganizationId(saved.getId(), organizationId);

        assertTrue(loaded.isPresent());
        assertNull(loaded.get().getKey());
        assertNull(loaded.get().getNumber());
        assertNull(loaded.get().getConfidentiality());
        assertEquals(ComplianceAssetSource.GITHUB, loaded.get().getSource());
        assertEquals(ComplianceAssetDiscoveryStatus.NEW, loaded.get().getDiscoveryStatus());
        assertEquals(ComplianceAssetResourceType.GITHUB_REPOSITORY, loaded.get().getResourceType());
        assertEquals("example-org/101", loaded.get().getResourceName());
        assertEquals(subscriptionId, loaded.get().getSubscriptionId());
        assertEquals(Map.of("kazan-asset", "KAST-03", "env", "prod"), loaded.get().getTags());
        assertEquals(SEEN_AT, loaded.get().getFirstSeenAt());
    }

    @Test
    void manualAsset_withoutKey_isRefusedByTheDatabase() {
        assertThrows(DataIntegrityViolationException.class, () -> save(ComplianceAsset.builder()
                .organizationId(organizationId).name("Laptop").category(ComplianceAssetCategory.HARDWARE)));
    }

    @Test
    void inScopeFind_withoutLevels_isRefusedByTheDatabase() {
        assertThrows(DataIntegrityViolationException.class, () -> save(find(organizationId, "102").number(1)
                .key("KAST-1").ownerRole("CTO").discoveryStatus(ComplianceAssetDiscoveryStatus.IN_SCOPE)));
    }

    @Test
    void manualAsset_withDiscoveryStatus_isRefusedByTheDatabase() {
        assertThrows(DataIntegrityViolationException.class, () -> save(keyed(ComplianceAsset.builder()
                .organizationId(organizationId).name("Laptop").category(ComplianceAssetCategory.HARDWARE), 1)
                .discoveryStatus(ComplianceAssetDiscoveryStatus.NEW)));
    }

    @Test
    void linkedFind_withoutParent_isRefusedByTheDatabase() {
        assertThrows(DataIntegrityViolationException.class, () -> save(find(organizationId, "103")
                .discoveryStatus(ComplianceAssetDiscoveryStatus.LINKED)));
    }

    @Test
    void ignoredFind_withBlankNote_isRefusedByTheDatabase() {
        assertThrows(DataIntegrityViolationException.class, () -> save(find(organizationId, "104")
                .discoveryStatus(ComplianceAssetDiscoveryStatus.IGNORED).reviewNote("  ")));
    }

    @Test
    void linkedFind_withParentOfTheOrganization_isSaved() {
        ComplianceAsset parent = save(keyed(find(organizationId, "105")
                .discoveryStatus(ComplianceAssetDiscoveryStatus.IN_SCOPE), 1));

        ComplianceAsset part = save(find(organizationId, "106").discoveryStatus(ComplianceAssetDiscoveryStatus.LINKED)
                .partOfId(parent.getId()));

        assertEquals(parent.getId(), jdbc.queryForObject(
                "SELECT part_of_asset_id FROM kazan.compliance_assets WHERE id = ?", UUID.class, part.getId()));
    }

    @Test
    void linkedFind_withParentOfAnotherOrganization_isRefusedByTheDatabase() {
        ComplianceAsset parent = save(keyed(find(otherOrganizationId, "107")
                .discoveryStatus(ComplianceAssetDiscoveryStatus.IN_SCOPE), 1));

        assertThrows(DataIntegrityViolationException.class, () -> save(find(organizationId, "108")
                .discoveryStatus(ComplianceAssetDiscoveryStatus.LINKED).partOfId(parent.getId())));
    }

    @Test
    void sameFindTwice_isRefusedButAnotherTypeOrOrganizationIsNot() {
        save(find(organizationId, "109"));

        assertThrows(DataIntegrityViolationException.class, () -> save(find(organizationId, "109")));
        save(find(otherOrganizationId, "109"));
        save(find(organizationId, "109").resourceType(ComplianceAssetResourceType.GITHUB_ORGANIZATION));
    }

    @Test
    void sourceQueries_readTheSourcesFindsOfTheOrganization() {
        save(find(organizationId, "110"));
        save(find(organizationId, "111").lastSeenAt(SEEN_AT.minusSeconds(3600)));
        save(find(organizationId, "112").discoveryStatus(ComplianceAssetDiscoveryStatus.IGNORED).reviewNote("sandbox"));
        save(find(otherOrganizationId, "113"));

        List<ComplianceAsset> found = assetRepository.findByOrganizationIdAndSource(organizationId,
                ComplianceAssetSource.GITHUB);

        assertEquals(3, found.size());
        assertTrue(assetRepository.findByOrganizationIdAndSource(organizationId, ComplianceAssetSource.AZURE)
                .isEmpty());
        assertEquals(2, assetRepository.countByOrganizationIdAndSourceAndDiscoveryStatus(organizationId,
                ComplianceAssetSource.GITHUB, ComplianceAssetDiscoveryStatus.NEW));
        assertEquals(1, assetRepository.countByOrganizationIdAndSourceAndLastSeenAtBefore(organizationId,
                ComplianceAssetSource.GITHUB, SEEN_AT));
    }

    @Test
    void discoverySource_manual_isRefusedByTheDatabase() {
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "INSERT INTO kazan.compliance_discovery_sources (organization_id, source) VALUES (?, 'MANUAL')",
                organizationId));
    }

    @Test
    void specification_filtersBySourceDiscoveryStatusAndResourceType() {
        save(find(organizationId, "120"));
        save(find(organizationId, "121").resourceType(ComplianceAssetResourceType.GITHUB_ORGANIZATION)
                .category(ComplianceAssetCategory.THIRD_PARTY_SERVICE));
        save(find(organizationId, "122").discoveryStatus(ComplianceAssetDiscoveryStatus.IGNORED).reviewNote("sandbox"));
        save(keyed(ComplianceAsset.builder().organizationId(organizationId).name("Laptop")
                .category(ComplianceAssetCategory.HARDWARE), 1));
        save(find(otherOrganizationId, "123"));

        ComplianceAssetQueryRequest bySource = new ComplianceAssetQueryRequest();
        bySource.setSource(ComplianceAssetSource.GITHUB);
        ComplianceAssetQueryRequest byStatus = new ComplianceAssetQueryRequest();
        byStatus.setDiscoveryStatus(ComplianceAssetDiscoveryStatus.NEW);
        ComplianceAssetQueryRequest byType = new ComplianceAssetQueryRequest();
        byType.setResourceType(ComplianceAssetResourceType.GITHUB_ORGANIZATION);
        ComplianceAssetQueryRequest manual = new ComplianceAssetQueryRequest();
        manual.setSource(ComplianceAssetSource.MANUAL);

        assertEquals(3, assetRepository.findAll(ComplianceAssetSpecification.filterBy(organizationId, bySource))
                .size());
        assertEquals(2, assetRepository.findAll(ComplianceAssetSpecification.filterBy(organizationId, byStatus))
                .size());
        List<ComplianceAsset> organizations = assetRepository.findAll(
                ComplianceAssetSpecification.filterBy(organizationId, byType));
        assertEquals(1, organizations.size());
        assertEquals("121", organizations.get(0).getExternalId());
        List<ComplianceAsset> manualAssets = assetRepository.findAll(
                ComplianceAssetSpecification.filterBy(organizationId, manual));
        assertEquals(1, manualAssets.size());
        assertEquals("Laptop", manualAssets.get(0).getName());
    }
}
