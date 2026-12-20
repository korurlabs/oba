package com.korur.oba.apps.kazan.compliance.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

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
 * Purpose:
 * Saves discovered assets against the Flyway-migrated schema: a find without a key round-trips
 * its provider columns, the checks of the discovery migration refuse rows that break the review
 * rules, a find is unique per type and organization, a part never crosses organizations, and the counts
 * of the sources read the right rows.
 *
 * Bigger picture:
 * The database is the last guard of the review rules, so a row the service would never write is still
 * refused. Each test creates its own organizations and removes them in the cleanup (the rows go with them).
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@DisplayName("Discovered assets in the database")
class ComplianceAssetDiscoveryRepositoryIT extends ObaIntegrationTest {

    // When every find of a test was seen.
    private static final Instant SEEN_AT = Instant.parse("2026-12-06T05:00:00Z");

    // The organization whose finds are read.
    private final UUID organizationId = UUID.randomUUID();

    // Another organization, whose finds must never be read with the first.
    private final UUID otherOrganizationId = UUID.randomUUID();

    // The repository under test.
    @Autowired
    private ComplianceAssetRepository assetRepository;

    // Inserts organizations and reads raw columns.
    @Autowired
    private JdbcTemplate jdbc;

    // Runs each save in its own transaction, so a refusal shows at once.
    @Autowired
    private PlatformTransactionManager transactionManager;

    /**
     * Purpose:
     * Inserts both organizations of the test.
     *
     * Bigger picture:
     * Every asset row needs its organization, and each test has its own two, so tests never see each other's rows.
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
    }

    /**
     * Purpose:
     * Removes both organizations, and with them every row the test wrote.
     *
     * Bigger picture:
     * The asset and sync state rows cascade with their organization, so the shared database stays clean.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM shrine.organizations WHERE id IN (?, ?)", organizationId, otherOrganizationId);
    }

    /**
     * Purpose:
     * Runs the action in its own transaction and answers what it returns.
     *
     * Bigger picture:
     * A save that the database refuses fails at once, inside the assertion that expects it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param action the work to run
     * @param <T>    what the work answers
     * @return what the work answered
     */
    private <T> T inTransaction(Supplier<T> action) {
        return new TransactionTemplate(transactionManager).execute(status -> action.get());
    }

    /**
     * Purpose:
     * Starts a NEW GitHub repository find of the organization, first and last seen at SEEN_AT.
     *
     * Bigger picture:
     * Tests change only the fields the rule under test reads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organization the organization of the find
     * @param externalId   the GitHub repository id, also its name
     * @return the find, ready to change or save
     */
    private ComplianceAsset.ComplianceAssetBuilder<?, ?> aRepositoryFind(UUID organization, String externalId) {
        return ComplianceAsset.builder().organizationId(organization).name(externalId)
                .category(ComplianceAssetCategory.SOFTWARE).location("GitHub")
                .source(ComplianceAssetSource.GITHUB).resourceType(ComplianceAssetResourceType.GITHUB_REPOSITORY)
                .externalId(externalId).resourceName("example-org/" + externalId)
                .discoveryStatus(ComplianceAssetDiscoveryStatus.NEW).firstSeenAt(SEEN_AT).lastSeenAt(SEEN_AT);
    }

    /**
     * Purpose:
     * Saves and flushes the asset in its own transaction.
     *
     * Bigger picture:
     * The flush makes the database checks run before the test goes on.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param builder the asset to save
     * @return the stored asset
     */
    private ComplianceAsset save(ComplianceAsset.ComplianceAssetBuilder<?, ?> builder) {
        return inTransaction(() -> assetRepository.saveAndFlush(builder.build()));
    }

    /**
     * Purpose:
     * Gives the asset a number, key, owner and ratings, as an in-scope asset needs.
     *
     * Bigger picture:
     * The database refuses an in-scope or manual asset without them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param builder the asset to complete
     * @param number  the asset number, which also makes the key
     * @return the completed asset
     */
    private ComplianceAsset.ComplianceAssetBuilder<?, ?> keyed(ComplianceAsset.ComplianceAssetBuilder<?, ?> builder,
                                                               int number) {
        return builder.number(number).key("BM-" + number).ownerId(UUID.randomUUID())
                .confidentiality(ComplianceAssetLevel.HIGH).integrity(ComplianceAssetLevel.HIGH)
                .availability(ComplianceAssetLevel.LOW);
    }

    @Nested
    @DisplayName("Storing a discovered asset")
    class SaveAndFlush {

        @Test
        @DisplayName("A new find without a key stores and reads back its provider columns")
        void newFindWithoutKey_keepsItsProviderColumns() {
            // Arrange: a find with subscription, group, region, detail and tags.
            UUID subscriptionId = UUID.randomUUID();
            ComplianceAsset saved = save(aRepositoryFind(organizationId, "101").subscriptionId(subscriptionId)
                    .resourceGroup("rg-prod").region("westeurope").detail("private")
                    .tags(Map.of("kazan-asset", "KAST-03", "env", "prod")));

            // Act: the find is read back.
            Optional<ComplianceAsset> loaded = assetRepository.findByIdAndOrganizationId(saved.getId(), organizationId);

            // Assert: no key, number or ratings, and every provider column as written.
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
        @DisplayName("A Mac found through Ulak is stored as hardware with its owner, before any review")
        void newMacFind_isStoredWithItsOwner() {
            // Arrange: a Mac find of the Ulak source, owned by the Mac's assigned member.
            UUID macOwner = UUID.randomUUID();
            ComplianceAsset saved = save(ComplianceAsset.builder().organizationId(organizationId).name("MacBook")
                    .category(ComplianceAssetCategory.HARDWARE).location("Ulak").source(ComplianceAssetSource.ULAK)
                    .resourceType(ComplianceAssetResourceType.ULAK_DEVICE).externalId("C02XK1ABJG5H")
                    .resourceName("MacBook").detail("MacBook Pro").ownerId(macOwner)
                    .discoveryStatus(ComplianceAssetDiscoveryStatus.NEW).firstSeenAt(SEEN_AT).lastSeenAt(SEEN_AT));

            // Act: the find is read back by its source.
            List<ComplianceAsset> ulakFinds = assetRepository.findByOrganizationIdAndSource(organizationId,
                    ComplianceAssetSource.ULAK);

            // Assert: the native enums hold the new values and the owner is kept.
            assertEquals(1, ulakFinds.size());
            assertEquals(saved.getId(), ulakFinds.get(0).getId());
            assertEquals(ComplianceAssetResourceType.ULAK_DEVICE, ulakFinds.get(0).getResourceType());
            assertEquals(macOwner, ulakFinds.get(0).getOwnerId());
        }

        @Test
        @DisplayName("A manual asset must carry a key")
        void manualAssetWithoutKey_isRefused() {
            // Act and Assert: a manual laptop without a key is refused.
            assertThrows(DataIntegrityViolationException.class, () -> save(ComplianceAsset.builder()
                    .organizationId(organizationId).name("Laptop").category(ComplianceAssetCategory.HARDWARE)));
        }

        @Test
        @DisplayName("A find taken into scope must carry its ratings")
        void inScopeFindWithoutRatings_isRefused() {
            // Act and Assert: an in-scope find without ratings is refused.
            assertThrows(DataIntegrityViolationException.class, () -> save(aRepositoryFind(organizationId, "102").number(1)
                    .key("KAST-1").ownerId(UUID.randomUUID()).discoveryStatus(ComplianceAssetDiscoveryStatus.IN_SCOPE)));
        }

        @Test
        @DisplayName("A manual asset has no discovery status")
        void manualAssetWithDiscoveryStatus_isRefused() {
            // Act and Assert: a keyed manual asset marked NEW is refused.
            assertThrows(DataIntegrityViolationException.class, () -> save(keyed(ComplianceAsset.builder()
                    .organizationId(organizationId).name("Laptop").category(ComplianceAssetCategory.HARDWARE), 1)
                    .discoveryStatus(ComplianceAssetDiscoveryStatus.NEW)));
        }

        @Test
        @DisplayName("A linked find must name the asset it is part of")
        void linkedFindWithoutParent_isRefused() {
            // Act and Assert: a LINKED find without a parent is refused.
            assertThrows(DataIntegrityViolationException.class, () -> save(aRepositoryFind(organizationId, "103")
                    .discoveryStatus(ComplianceAssetDiscoveryStatus.LINKED)));
        }

        @Test
        @DisplayName("An ignored find must say why")
        void ignoredFindWithBlankNote_isRefused() {
            // Act and Assert: an IGNORED find with a blank note is refused.
            assertThrows(DataIntegrityViolationException.class, () -> save(aRepositoryFind(organizationId, "104")
                    .discoveryStatus(ComplianceAssetDiscoveryStatus.IGNORED).reviewNote("  ")));
        }

        @Test
        @DisplayName("A find linked to an asset of its own organization is stored with that parent")
        void linkedToAnAssetOfItsOrganization_isStored() {
            // Arrange: an in-scope parent of the organization.
            ComplianceAsset parent = save(keyed(aRepositoryFind(organizationId, "105")
                    .discoveryStatus(ComplianceAssetDiscoveryStatus.IN_SCOPE), 1));

            // Act: a find is saved as part of it.
            ComplianceAsset part = save(aRepositoryFind(organizationId, "106").discoveryStatus(ComplianceAssetDiscoveryStatus.LINKED)
                    .partOfId(parent.getId()));

            // Assert: the stored row names the parent.
            assertEquals(parent.getId(), jdbc.queryForObject(
                    "SELECT part_of_asset_id FROM kazan.compliance_assets WHERE id = ?", UUID.class, part.getId()));
        }

        @Test
        @DisplayName("A find is never part of an asset of another organization")
        void linkedToAnAssetOfAnotherOrganization_isRefused() {
            // Arrange: an in-scope parent of the other organization.
            ComplianceAsset parent = save(keyed(aRepositoryFind(otherOrganizationId, "107")
                    .discoveryStatus(ComplianceAssetDiscoveryStatus.IN_SCOPE), 1));

            // Act and Assert: linking a find of the organization to it is refused.
            assertThrows(DataIntegrityViolationException.class, () -> save(aRepositoryFind(organizationId, "108")
                    .discoveryStatus(ComplianceAssetDiscoveryStatus.LINKED).partOfId(parent.getId())));
        }

        @Test
        @DisplayName("A find is unique per organization, type and external id; another organization or type may reuse the id")
        void sameFindTwice_isRefusedButAnotherTypeOrOrganizationIsStored() {
            // Arrange: repository 109 is stored for the organization.
            save(aRepositoryFind(organizationId, "109"));

            // Act and Assert: the same repository again is refused.
            assertThrows(DataIntegrityViolationException.class, () -> save(aRepositoryFind(organizationId, "109")));
            // Act and Assert: the same id for another organization or as an organization find is stored.
            save(aRepositoryFind(otherOrganizationId, "109"));
            save(aRepositoryFind(organizationId, "109").resourceType(ComplianceAssetResourceType.GITHUB_ORGANIZATION));
        }
    }

    @Nested
    @DisplayName("Reading and counting the finds of a source")
    class SourceReads {

        @Test
        @DisplayName("The source reads see only the organization's finds of that source: all of them, the new ones and those seen before a time")
        void findsOfTwoOrganizations_onlyTheOrganizationsFindsAreReadAndCounted() {
            // Arrange: two NEW finds, one of them seen an hour earlier, one ignored find, and a find of the other organization.
            save(aRepositoryFind(organizationId, "110"));
            save(aRepositoryFind(organizationId, "111").lastSeenAt(SEEN_AT.minusSeconds(3600)));
            save(aRepositoryFind(organizationId, "112").discoveryStatus(ComplianceAssetDiscoveryStatus.IGNORED).reviewNote("sandbox"));
            save(aRepositoryFind(otherOrganizationId, "113"));

            // Act: the GitHub finds of the organization are read.
            List<ComplianceAsset> githubFinds = assetRepository.findByOrganizationIdAndSource(organizationId,
                    ComplianceAssetSource.GITHUB);

            // Assert: three GitHub finds, no Azure find, two new and one seen before SEEN_AT.
            assertEquals(3, githubFinds.size());
            assertTrue(assetRepository.findByOrganizationIdAndSource(organizationId, ComplianceAssetSource.AZURE)
                    .isEmpty());
            assertEquals(2, assetRepository.countByOrganizationIdAndSourceAndDiscoveryStatus(organizationId,
                    ComplianceAssetSource.GITHUB, ComplianceAssetDiscoveryStatus.NEW));
            assertEquals(1, assetRepository.countByOrganizationIdAndSourceAndLastSeenAtBefore(organizationId,
                    ComplianceAssetSource.GITHUB, SEEN_AT));
        }
    }

    @Nested
    @DisplayName("Filtering the asset list by discovery fields")
    class FilterBy {

        @Test
        @DisplayName("The asset list filters by source, discovery status and resource type, within the organization")
        void findsAndAManualAsset_areFilteredBySourceStatusAndType() {
            // Arrange: a repository, an organization find, an ignored find, a manual laptop and a find of the other organization.
            save(aRepositoryFind(organizationId, "120"));
            save(aRepositoryFind(organizationId, "121").resourceType(ComplianceAssetResourceType.GITHUB_ORGANIZATION)
                    .category(ComplianceAssetCategory.THIRD_PARTY_SERVICE));
            save(aRepositoryFind(organizationId, "122").discoveryStatus(ComplianceAssetDiscoveryStatus.IGNORED).reviewNote("sandbox"));
            save(keyed(ComplianceAsset.builder().organizationId(organizationId).name("Laptop")
                    .category(ComplianceAssetCategory.HARDWARE), 1));
            save(aRepositoryFind(otherOrganizationId, "123"));

            // Arrange: one filter each for GitHub, NEW, the organization type and MANUAL.
            ComplianceAssetQueryRequest bySource = new ComplianceAssetQueryRequest();
            bySource.setSource(ComplianceAssetSource.GITHUB);
            ComplianceAssetQueryRequest byStatus = new ComplianceAssetQueryRequest();
            byStatus.setDiscoveryStatus(ComplianceAssetDiscoveryStatus.NEW);
            ComplianceAssetQueryRequest byType = new ComplianceAssetQueryRequest();
            byType.setResourceType(ComplianceAssetResourceType.GITHUB_ORGANIZATION);
            ComplianceAssetQueryRequest manual = new ComplianceAssetQueryRequest();
            manual.setSource(ComplianceAssetSource.MANUAL);

            // Act and Assert: three GitHub finds, two NEW, the one organization find and the one manual laptop.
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

    @Nested
    @DisplayName("Storing the sync state of a source")
    class DiscoverySourceRows {

        @Test
        @DisplayName("Only a provider has a sync state; MANUAL is no discovery source")
        void manualSource_isRefused() {
            // Act and Assert: a sync state row for MANUAL is refused.
            assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                    "INSERT INTO kazan.compliance_discovery_sources (organization_id, source) VALUES (?, 'MANUAL')",
                    organizationId));
        }
    }
}
