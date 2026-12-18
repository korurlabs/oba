package com.korur.oba.apps.kazan.compliance.specification;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyChar;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDiscoveryConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetQueryRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDiscoverySource;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceAssetInventoryRule;

/**
 * Purpose:
 * Pins the filters of the asset list: inventory=true keeps hand-made assets and finds reviewed as IN_SCOPE,
 * exactly the assets {@link ComplianceAssetInventoryRule#isInTheInventory} accepts, and combines with the other
 * filters by AND; externalId matches exactly with case ignored; partOfAssetId keeps the parts of one asset; search
 * also matches the provider's name and id; missing compares a find with the last complete sync of its own source.
 *
 * Bigger picture:
 * The Inventory tab and the risk and control pickers list through this filter, while the link checks use the rule
 * on a loaded asset. The test evaluates the built predicate against one stored row through a Criteria API that
 * answers each equality from that row, so a filter that drifts from the rule fails here.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-07
 * @updated 2026-12-19
 */
class ComplianceAssetSpecificationUnitTest {

    // The rule has no dependencies, so the test builds it directly.
    private final ComplianceAssetInventoryRule inventoryRule = new ComplianceAssetInventoryRule();

    private final UUID organizationId = UUID.randomUUID();

    private Root<ComplianceAsset> root;
    private CriteriaQuery<?> query;
    private CriteriaBuilder cb;
    private Path<Object> organizationPath;
    private Path<Object> sourcePath;
    private Path<Object> discoveryStatusPath;
    private Path<Object> keyPath;
    private Path<Object> namePath;
    private Path<Object> externalIdPath;
    private Path<Object> resourceNamePath;
    private Path<Object> partOfPath;
    private Path<Object> supplierPath;
    private Path<Instant> lastSeenAtPath;
    // Each lower-cased column, keyed by the expression that stands for it.
    private final Map<Expression<?>, Expression<?>> lowerCasedColumns = new HashMap<>();
    private Predicate rowMatches;
    private Predicate rowDoesNotMatch;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        root = mock(Root.class);
        query = mock(CriteriaQuery.class);
        cb = mock(CriteriaBuilder.class);
        organizationPath = mock(Path.class);
        sourcePath = mock(Path.class);
        discoveryStatusPath = mock(Path.class);
        keyPath = mock(Path.class);
        namePath = mock(Path.class);
        externalIdPath = mock(Path.class);
        resourceNamePath = mock(Path.class);
        partOfPath = mock(Path.class);
        supplierPath = mock(Path.class);
        lastSeenAtPath = mock(Path.class);
        rowMatches = mock(Predicate.class);
        rowDoesNotMatch = mock(Predicate.class);
        when(root.get(ComplianceAssetConstant.FIELD_ORGANIZATION_ID)).thenReturn(organizationPath);
        when(root.get(ComplianceDiscoveryConstant.FIELD_SOURCE)).thenReturn(sourcePath);
        when(root.get(ComplianceDiscoveryConstant.FIELD_DISCOVERY_STATUS)).thenReturn(discoveryStatusPath);
        when(root.get(ComplianceAssetConstant.FIELD_KEY)).thenReturn(keyPath);
        when(root.get(ComplianceAssetConstant.FIELD_NAME)).thenReturn(namePath);
        when(root.get(ComplianceDiscoveryConstant.FIELD_EXTERNAL_ID)).thenReturn(externalIdPath);
        when(root.get(ComplianceDiscoveryConstant.FIELD_RESOURCE_NAME)).thenReturn(resourceNamePath);
        when(root.get(ComplianceDiscoveryConstant.FIELD_PART_OF_ID)).thenReturn(partOfPath);
        when(root.get(ComplianceAssetConstant.FIELD_SUPPLIER_ID)).thenReturn(supplierPath);
        doReturn(lastSeenAtPath).when(root).get(ComplianceDiscoveryConstant.FIELD_LAST_SEEN_AT);
    }

    @Nested
    @DisplayName("Building the asset list filter")
    class FilterBy {

        @ParameterizedTest(name = "{0}")
        @MethodSource("com.korur.oba.apps.kazan.compliance.specification.ComplianceAssetSpecificationUnitTest#everyKindOfAsset")
        @DisplayName("inventory=true lists a hand-made asset and an IN_SCOPE find only, the same assets the inventory rule accepts")
        void inventoryTrue_listsExactlyTheAssetsTheInventoryRuleAccepts(String kindOfAsset, ComplianceAsset asset,
                boolean expectedInTheInventory) {
            // Arrange
            // The database holds this one asset of the organization.
            theDatabaseHolds(asset);
            // A member asks for the inventory only.
            ComplianceAssetQueryRequest inventoryOnly = new ComplianceAssetQueryRequest();
            inventoryOnly.setInventory(Boolean.TRUE);

            // Act: the list filter is evaluated against the stored asset.
            Predicate filter = ComplianceAssetSpecification.filterBy(organizationId, inventoryOnly)
                    .toPredicate(root, query, cb);

            // Assert
            // The list keeps the asset exactly when it belongs to the inventory.
            boolean listed = filter == rowMatches;
            assertThat(listed).isEqualTo(expectedInTheInventory);
            // The inventory rule gives the same answer for the loaded asset, so the list and the link checks agree.
            assertThat(inventoryRule.isInTheInventory(asset)).isEqualTo(listed);
        }

        @ParameterizedTest(name = "inventory={0}")
        @NullSource
        @ValueSource(booleans = false)
        @DisplayName("inventory=false or absent lists every asset, an ignored find included")
        void inventoryFalseOrAbsent_listsEveryAsset(Boolean inventory) {
            // Arrange
            // The database holds one find a reviewer ignored, which is outside the inventory.
            theDatabaseHolds(aFind(ComplianceAssetSource.GITHUB, ComplianceAssetDiscoveryStatus.IGNORED));
            // A member lists the assets with inventory false or without it.
            ComplianceAssetQueryRequest request = new ComplianceAssetQueryRequest();
            request.setInventory(inventory);

            // Act: the list filter is evaluated against the stored find.
            Predicate filter = ComplianceAssetSpecification.filterBy(organizationId, request)
                    .toPredicate(root, query, cb);

            // Assert: the ignored find is listed, so the filter added no inventory condition.
            assertThat(filter).isSameAs(rowMatches);
        }

        @Test
        @DisplayName("inventory=true combines with another filter, so an asset must pass both")
        void inventoryTrueWithASourceFilter_listsOnlyAssetsThatPassBoth() {
            // Arrange: a member asks for the inventory assets that came from Azure.
            ComplianceAssetQueryRequest azureInventory = new ComplianceAssetQueryRequest();
            azureInventory.setInventory(Boolean.TRUE);
            azureInventory.setSource(ComplianceAssetSource.AZURE);

            // Act
            // The filter is evaluated against a hand-made asset, which is in the inventory but not from Azure.
            theDatabaseHolds(aHandMadeAsset());
            Predicate handMadeFilter = ComplianceAssetSpecification.filterBy(organizationId, azureInventory)
                    .toPredicate(root, query, cb);
            // The filter is evaluated against an Azure find reviewed as IN_SCOPE.
            theDatabaseHolds(aFind(ComplianceAssetSource.AZURE, ComplianceAssetDiscoveryStatus.IN_SCOPE));
            Predicate inScopeAzureFilter = ComplianceAssetSpecification.filterBy(organizationId, azureInventory)
                    .toPredicate(root, query, cb);

            // Assert
            // The hand-made asset fails the source filter and is not listed.
            assertThat(handMadeFilter).isSameAs(rowDoesNotMatch);
            // The in-scope Azure find passes both filters and is listed.
            assertThat(inScopeAzureFilter).isSameAs(rowMatches);
        }

        @ParameterizedTest(name = "externalId={0}")
        @ValueSource(strings = {"/subscriptions/0b1c/resourcegroups/prod/providers/microsoft.keyvault/vaults/kv",
                "/SUBSCRIPTIONS/0B1C/resourceGroups/PROD/providers/Microsoft.KeyVault/vaults/KV",
                "  /subscriptions/0b1c/resourcegroups/prod/providers/microsoft.keyvault/vaults/kv  "})
        @DisplayName("externalId lists the find with exactly that provider id, however its letters are cased")
        void externalIdInAnyCase_listsTheFindWithThatId(String externalId) {
            // Arrange
            // The database holds a Key Vault find, its Azure id stored lower-cased.
            theDatabaseHolds(aFindWithProviderFields("/subscriptions/0b1c/resourcegroups/prod/providers/"
                    + "microsoft.keyvault/vaults/kv", "kv", null));
            // A reviewer pastes the id as the portal shows it.
            ComplianceAssetQueryRequest request = new ComplianceAssetQueryRequest();
            request.setExternalId(externalId);

            // Act: the list filter is evaluated against the stored find.
            Predicate filter = ComplianceAssetSpecification.filterBy(organizationId, request)
                    .toPredicate(root, query, cb);

            // Assert: the find is listed.
            assertThat(filter).isSameAs(rowMatches);
        }

        @Test
        @DisplayName("externalId is an exact match, so part of an id lists nothing")
        void partOfAnExternalId_listsNothing() {
            // Arrange
            // The database holds a Key Vault find.
            theDatabaseHolds(aFindWithProviderFields("/subscriptions/0b1c/resourcegroups/prod/providers/"
                    + "microsoft.keyvault/vaults/kv", "kv", null));
            // A reviewer filters by the resource group part of the id only.
            ComplianceAssetQueryRequest request = new ComplianceAssetQueryRequest();
            request.setExternalId("/subscriptions/0b1c/resourcegroups/prod");

            // Act: the list filter is evaluated against the stored find.
            Predicate filter = ComplianceAssetSpecification.filterBy(organizationId, request)
                    .toPredicate(root, query, cb);

            // Assert: the find is not listed.
            assertThat(filter).isSameAs(rowDoesNotMatch);
        }

        @Test
        @DisplayName("partOfAssetId lists the parts of that asset and leaves out the parts of another")
        void partOfAssetId_listsOnlyThePartsOfThatAsset() {
            // Arrange: a reviewer opens the parts of the source code asset.
            UUID sourceCodeAssetId = UUID.randomUUID();
            ComplianceAssetQueryRequest request = new ComplianceAssetQueryRequest();
            request.setPartOfAssetId(sourceCodeAssetId);

            // Act
            // The filter is evaluated against a repository linked to the source code asset.
            theDatabaseHolds(aFindWithProviderFields("101", "example-org/oba", sourceCodeAssetId));
            Predicate ownPartFilter = ComplianceAssetSpecification.filterBy(organizationId, request)
                    .toPredicate(root, query, cb);
            // The filter is evaluated against a repository linked to another asset.
            theDatabaseHolds(aFindWithProviderFields("102", "example-org/site", UUID.randomUUID()));
            Predicate otherPartFilter = ComplianceAssetSpecification.filterBy(organizationId, request)
                    .toPredicate(root, query, cb);

            // Assert
            // Its own part is listed.
            assertThat(ownPartFilter).isSameAs(rowMatches);
            // The part of the other asset is not.
            assertThat(otherPartFilter).isSameAs(rowDoesNotMatch);
        }

        @ParameterizedTest(name = "search={0} listed={1}")
        @MethodSource("com.korur.oba.apps.kazan.compliance.specification.ComplianceAssetSpecificationUnitTest#searchesOfAFind")
        @DisplayName("search lists a find by part of its resource name or its external id, case ignored")
        void searchByProviderNameOrId_listsTheFind(String search, boolean expectedListed) {
            // Arrange
            // The database holds the oba repository found on GitHub, not yet named or keyed by a reviewer.
            ComplianceAsset find = aFindWithProviderFields("123456", "example-org/oba-docs", null);
            find.setName("Documentation site");
            theDatabaseHolds(find);
            // A reviewer types a search.
            ComplianceAssetQueryRequest request = new ComplianceAssetQueryRequest();
            request.setSearch(search);

            // Act: the list filter is evaluated against the stored find.
            Predicate filter = ComplianceAssetSpecification.filterBy(organizationId, request)
                    .toPredicate(root, query, cb);

            // Assert: the find is listed exactly when the search occurs in its key, name, resource name or id.
            assertThat(filter == rowMatches).isEqualTo(expectedListed);
        }
    }

    @Nested
    @DisplayName("Filtering the asset list by supplier")
    class FilterBySupplier {

        @Test
        @DisplayName("supplierId lists the assets of that supplier and leaves out the assets of another or of none")
        void supplierId_listsOnlyTheAssetsOfThatSupplier() {
            // Arrange: an auditor opens the assets Microsoft provides.
            UUID microsoftId = UUID.randomUUID();
            ComplianceAssetQueryRequest request = new ComplianceAssetQueryRequest();
            request.setSupplierId(microsoftId);

            // Act
            // The filter is evaluated against an asset Microsoft provides.
            theDatabaseHolds(ComplianceAsset.builder().supplierId(microsoftId).build());
            Predicate microsoftFilter = ComplianceAssetSpecification.filterBy(organizationId, request)
                    .toPredicate(root, query, cb);
            // The filter is evaluated against an asset another supplier provides.
            theDatabaseHolds(ComplianceAsset.builder().supplierId(UUID.randomUUID()).build());
            Predicate otherSupplierFilter = ComplianceAssetSpecification.filterBy(organizationId, request)
                    .toPredicate(root, query, cb);
            // The filter is evaluated against an asset that names no supplier.
            theDatabaseHolds(ComplianceAsset.builder().build());
            Predicate noSupplierFilter = ComplianceAssetSpecification.filterBy(organizationId, request)
                    .toPredicate(root, query, cb);

            // Assert: only the Microsoft asset is listed.
            assertThat(microsoftFilter).isSameAs(rowMatches);
            assertThat(otherSupplierFilter).isSameAs(rowDoesNotMatch);
            assertThat(noSupplierFilter).isSameAs(rowDoesNotMatch);
        }

        @Test
        @DisplayName("hasSupplier=false lists the assets that name no supplier, hasSupplier=true the ones that name one")
        void hasSupplier_listsByWhetherASupplierIsNamed() {
            // Arrange: an auditor asks first for the assets without a supplier, then for those with one.
            ComplianceAssetQueryRequest withoutSupplier = new ComplianceAssetQueryRequest();
            withoutSupplier.setHasSupplier(false);
            ComplianceAssetQueryRequest withSupplier = new ComplianceAssetQueryRequest();
            withSupplier.setHasSupplier(true);

            // Act
            // Both filters are evaluated against an asset that names no supplier.
            theDatabaseHolds(ComplianceAsset.builder().build());
            Predicate unlinkedWithoutFilter = ComplianceAssetSpecification.filterBy(organizationId, withoutSupplier)
                    .toPredicate(root, query, cb);
            Predicate unlinkedWithFilter = ComplianceAssetSpecification.filterBy(organizationId, withSupplier)
                    .toPredicate(root, query, cb);
            // Both filters are evaluated against an asset that names a supplier.
            theDatabaseHolds(ComplianceAsset.builder().supplierId(UUID.randomUUID()).build());
            Predicate linkedWithoutFilter = ComplianceAssetSpecification.filterBy(organizationId, withoutSupplier)
                    .toPredicate(root, query, cb);
            Predicate linkedWithFilter = ComplianceAssetSpecification.filterBy(organizationId, withSupplier)
                    .toPredicate(root, query, cb);

            // Assert
            // The asset without a supplier is listed only by hasSupplier=false.
            assertThat(unlinkedWithoutFilter).isSameAs(rowMatches);
            assertThat(unlinkedWithFilter).isSameAs(rowDoesNotMatch);
            // The asset with a supplier is listed only by hasSupplier=true.
            assertThat(linkedWithoutFilter).isSameAs(rowDoesNotMatch);
            assertThat(linkedWithFilter).isSameAs(rowMatches);
        }

        @Test
        @DisplayName("supplierId and hasSupplier=false together list nothing, since the filters are combined")
        void supplierIdAndNoSupplier_listNothing() {
            // Arrange: a request asks for Microsoft's assets that name no supplier.
            UUID microsoftId = UUID.randomUUID();
            ComplianceAssetQueryRequest request = new ComplianceAssetQueryRequest();
            request.setSupplierId(microsoftId);
            request.setHasSupplier(false);
            theDatabaseHolds(ComplianceAsset.builder().supplierId(microsoftId).build());

            // Act: the filter is evaluated against an asset Microsoft provides.
            Predicate filter = ComplianceAssetSpecification.filterBy(organizationId, request)
                    .toPredicate(root, query, cb);

            // Assert: the asset is not listed.
            assertThat(filter).isSameAs(rowDoesNotMatch);
        }
    }

    @Nested
    @DisplayName("Filtering the asset list by missing finds")
    class FilterByMissing {

        private Subquery<Integer> lastCompleteRead;
        private Path<Object> sourceOrganizationPath;
        private Path<Object> sourceSourcePath;
        private Path<Instant> lastSucceededAtPath;
        private Predicate lastSeenBeforeLastSuccess;
        private Predicate missingFind;
        private Predicate notMissing;

        @BeforeEach
        @SuppressWarnings("unchecked")
        void setUpTheSourceStates() {
            // The list joins each asset with the sync state of its own source in a sub-query.
            lastCompleteRead = mock(Subquery.class);
            Root<ComplianceDiscoverySource> sourceState = mock(Root.class);
            sourceOrganizationPath = mock(Path.class);
            sourceSourcePath = mock(Path.class);
            lastSucceededAtPath = mock(Path.class);
            lastSeenBeforeLastSuccess = mock(Predicate.class);
            missingFind = mock(Predicate.class);
            notMissing = mock(Predicate.class);
            when(query.subquery(Integer.class)).thenReturn(lastCompleteRead);
            when(lastCompleteRead.from(ComplianceDiscoverySource.class)).thenReturn(sourceState);
            when(lastCompleteRead.select(any())).thenReturn(lastCompleteRead);
            when(lastCompleteRead.where(any(Predicate[].class))).thenReturn(lastCompleteRead);
            when(sourceState.get(ComplianceAssetConstant.FIELD_ORGANIZATION_ID)).thenReturn(sourceOrganizationPath);
            when(sourceState.get(ComplianceDiscoveryConstant.FIELD_SOURCE)).thenReturn(sourceSourcePath);
            doReturn(lastSucceededAtPath).when(sourceState).get(ComplianceDiscoveryConstant.FIELD_LAST_SUCCEEDED_AT);
            when(cb.lessThan(any(Expression.class), any(Expression.class))).thenReturn(lastSeenBeforeLastSuccess);
            when(cb.exists(lastCompleteRead)).thenReturn(missingFind);
            when(cb.not(missingFind)).thenReturn(notMissing);
            // Every other filter is absent and holds, so the result is the missing condition itself.
            when(cb.conjunction()).thenReturn(rowMatches);
            when(cb.equal(any(Expression.class), any(Object.class))).thenReturn(rowMatches);
            when(cb.and(any(Expression.class), any(Expression.class))).thenAnswer(invocation -> {
                // AND with a condition that always holds is the other condition.
                if (invocation.getArgument(0) == rowMatches) {
                    return invocation.getArgument(1);
                }
                return invocation.getArgument(0);
            });
        }

        @Test
        @DisplayName("missing=true lists the finds last seen before the last successful sync of their own source")
        void missingTrue_comparesLastSeenWithTheLastSuccessOfTheSameSource() {
            // Arrange: a reviewer asks for the finds the provider no longer returns.
            ComplianceAssetQueryRequest request = new ComplianceAssetQueryRequest();
            request.setMissing(Boolean.TRUE);

            // Act: the list filter is built.
            Predicate filter = ComplianceAssetSpecification.filterBy(organizationId, request)
                    .toPredicate(root, query, cb);

            // Assert
            // The list keeps the assets for which a sync state exists that saw them last before its success.
            assertThat(filter).isSameAs(missingFind);
            // That state is of the asset's own organization and source.
            verify(cb).equal(sourceOrganizationPath, organizationPath);
            verify(cb).equal(sourceSourcePath, sourcePath);
            // And the asset was last seen before the state's last success.
            verify(cb).lessThan(lastSeenAtPath, lastSucceededAtPath);
        }

        @Test
        @DisplayName("missing=false lists every asset that is not missing, hand-made assets included")
        void missingFalse_listsEveryAssetThatIsNotMissing() {
            // Arrange: a reviewer asks for the assets the provider still returns.
            ComplianceAssetQueryRequest request = new ComplianceAssetQueryRequest();
            request.setMissing(Boolean.FALSE);

            // Act: the list filter is built.
            Predicate filter = ComplianceAssetSpecification.filterBy(organizationId, request)
                    .toPredicate(root, query, cb);

            // Assert: the list keeps the assets for which no such sync state exists.
            assertThat(filter).isSameAs(notMissing);
        }

        @Test
        @DisplayName("Without missing the list is not narrowed and reads no sync state")
        void missingAbsent_readsNoSyncState() {
            // Arrange: a member lists the assets without the missing filter.
            ComplianceAssetQueryRequest request = new ComplianceAssetQueryRequest();

            // Act: the list filter is built.
            Predicate filter = ComplianceAssetSpecification.filterBy(organizationId, request)
                    .toPredicate(root, query, cb);

            // Assert: every asset is listed and no sub-query was built.
            assertThat(filter).isSameAs(rowMatches);
            verify(query, never()).subquery(any(Class.class));
        }
    }

    /**
     * Purpose:
     * Lists searches against a find named Documentation site, found as example-org/oba-docs with id 123456, and
     * whether each lists it.
     *
     * Bigger picture:
     * A reviewer knows a find by its provider name or id long before it has a name or key of its own.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @return the search and whether the find is listed
     */
    static List<Arguments> searchesOfAFind() {
        List<Arguments> searches = new ArrayList<>();
        searches.add(Arguments.of("OBA-DOCS", true));
        searches.add(Arguments.of("3456", true));
        searches.add(Arguments.of("documentation", true));
        searches.add(Arguments.of("kafka", false));
        return searches;
    }

    /**
     * Purpose:
     * Builds a GitHub find with a provider id, a provider name and the asset it is part of.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param externalId   the provider id
     * @param resourceName the provider name
     * @param partOfId     the asset it is part of, or null
     * @return the find
     */
    private static ComplianceAsset aFindWithProviderFields(String externalId, String resourceName, UUID partOfId) {
        return ComplianceAsset.builder().source(ComplianceAssetSource.GITHUB)
                .discoveryStatus(ComplianceAssetDiscoveryStatus.NEW).externalId(externalId)
                .resourceName(resourceName).partOfId(partOfId).build();
    }

    /**
     * Purpose:
     * Lists every kind of asset the list can hold: one made by hand, and a find in each discovery status, each with
     * whether it belongs to the inventory.
     *
     * Bigger picture:
     * Walking every discovery status means a new status fails the agreement test until both the filter and the
     * rule decide it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @return the kind of asset, the asset and whether it belongs to the inventory
     */
    static List<Arguments> everyKindOfAsset() {
        List<Arguments> kindsOfAsset = new ArrayList<>();
        kindsOfAsset.add(Arguments.of("MANUAL", aHandMadeAsset(), true));
        // One Azure find per review state; only IN_SCOPE belongs to the inventory.
        for (ComplianceAssetDiscoveryStatus status : ComplianceAssetDiscoveryStatus.values()) {
            boolean inTheInventory = status == ComplianceAssetDiscoveryStatus.IN_SCOPE;
            kindsOfAsset.add(Arguments.of("AZURE " + status, aFind(ComplianceAssetSource.AZURE, status),
                    inTheInventory));
        }
        return kindsOfAsset;
    }

    /**
     * Purpose:
     * Builds an asset an admin entered by hand: source MANUAL, no discovery status.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @return the hand-made asset
     */
    private static ComplianceAsset aHandMadeAsset() {
        return ComplianceAsset.builder().source(ComplianceAssetSource.MANUAL).build();
    }

    /**
     * Purpose:
     * Builds a find of a discovery source in the given review state.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param source the discovery source that found the asset
     * @param status the review state of the find
     * @return the find
     */
    private static ComplianceAsset aFind(ComplianceAssetSource source, ComplianceAssetDiscoveryStatus status) {
        return ComplianceAsset.builder().source(source).discoveryStatus(status).build();
    }

    /**
     * Purpose:
     * Makes the mocked Criteria API answer as the database would for one stored row of the organization: each
     * equality holds when the row's column has that value, AND and OR combine those answers, and an absent filter
     * holds.
     *
     * Bigger picture:
     * Evaluating the built predicate, rather than listing the calls that built it, is what proves the filter keeps
     * the same assets as the inventory rule.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param asset the stored row
     */
    @SuppressWarnings("unchecked")
    private void theDatabaseHolds(ComplianceAsset asset) {
        // An absent filter holds for every row.
        when(cb.conjunction()).thenReturn(rowMatches);
        // An equality holds when the stored column has the compared value.
        when(cb.equal(any(Expression.class), any(Object.class))).thenAnswer(invocation -> {
            Object storedValue = storedValueOf(invocation.getArgument(0), asset);
            return answerFor(Objects.equals(storedValue, invocation.getArgument(1)));
        });
        // IS NULL and IS NOT NULL hold by whether the stored column is empty.
        when(cb.isNull(any(Expression.class))).thenAnswer(invocation -> answerFor(
                storedValueOf(invocation.getArgument(0), asset) == null));
        when(cb.isNotNull(any(Expression.class))).thenAnswer(invocation -> answerFor(
                storedValueOf(invocation.getArgument(0), asset) != null));
        // AND holds when both sides hold.
        when(cb.and(any(Expression.class), any(Expression.class))).thenAnswer(invocation -> answerFor(
                invocation.getArgument(0) == rowMatches && invocation.getArgument(1) == rowMatches));
        // OR holds when either side holds.
        when(cb.or(any(Expression.class), any(Expression.class))).thenAnswer(invocation -> answerFor(
                invocation.getArgument(0) == rowMatches || invocation.getArgument(1) == rowMatches));
        // OR of several conditions holds when any of them holds.
        when(cb.or(any(Predicate[].class))).thenAnswer(invocation -> {
            boolean anyHolds = false;
            for (Object condition : invocation.getArguments()) {
                // One condition that holds is enough.
                if (condition == rowMatches) {
                    anyHolds = true;
                }
            }
            return answerFor(anyHolds);
        });
        // A lower-cased column stands for the column, read in lower case.
        when(cb.lower(any(Expression.class))).thenAnswer(invocation -> {
            Expression<String> lowerCased = mock(Expression.class);
            lowerCasedColumns.put(lowerCased, invocation.getArgument(0));
            return lowerCased;
        });
        // LIKE holds when the stored text contains the searched text; the test searches use no escapes.
        when(cb.like(any(Expression.class), any(String.class), anyChar())).thenAnswer(invocation -> {
            Object storedValue = storedValueOf(invocation.getArgument(0), asset);
            String searched = ((String) invocation.getArgument(1)).replace(ComplianceAssetConstant.LIKE_WILDCARD, "");
            return answerFor(storedValue != null && ((String) storedValue).contains(searched));
        });
    }

    /**
     * Purpose:
     * Reads the value the stored row holds in the compared column.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param column the compared column
     * @param asset the stored row
     * @return the row's value in that column
     */
    private Object storedValueOf(Expression<?> column, ComplianceAsset asset) {
        // The row belongs to the organization the list is read for.
        if (column == organizationPath) {
            return organizationId;
        }
        // The source and the review state come from the asset itself.
        if (column == sourcePath) {
            return asset.getSource();
        }
        if (column == discoveryStatusPath) {
            return asset.getDiscoveryStatus();
        }
        // The key, the names, the provider id and the parent come from the asset too.
        if (column == keyPath) {
            return asset.getKey();
        }
        if (column == namePath) {
            return asset.getName();
        }
        if (column == externalIdPath) {
            return asset.getExternalId();
        }
        if (column == resourceNamePath) {
            return asset.getResourceName();
        }
        if (column == partOfPath) {
            return asset.getPartOfId();
        }
        // The supplier is the Otak relation the asset names, or null.
        if (column == supplierPath) {
            return asset.getSupplierId();
        }
        // A lower-cased column holds the stored text in lower case.
        if (lowerCasedColumns.containsKey(column)) {
            Object storedValue = storedValueOf(lowerCasedColumns.get(column), asset);
            if (storedValue == null) {
                return null;
            }
            return ((String) storedValue).toLowerCase(Locale.ROOT);
        }
        throw new IllegalStateException("The filter compared a column this test does not store");
    }

    /**
     * Purpose:
     * Turns a yes or no into the predicate that stands for it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param holds whether the condition holds for the stored row
     * @return the predicate for a match or for no match
     */
    private Predicate answerFor(boolean holds) {
        // A condition that holds keeps the row; any other leaves it out.
        if (holds) {
            return rowMatches;
        }
        return rowDoesNotMatch;
    }
}
