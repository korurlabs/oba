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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// 2. Third-party
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDiscoveryConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetQueryRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceAssetInventoryRule;

/**
 * Purpose:
 * Pins the inventory filter of the asset list: inventory=true keeps hand-made assets and finds reviewed as IN_SCOPE,
 * exactly the assets {@link ComplianceAssetInventoryRule#isInTheInventory} accepts; false or absent keeps every asset;
 * and the filter combines with the other filters by AND.
 *
 * Bigger picture:
 * The Inventory tab and the risk and control pickers list through this filter, while the link checks use the rule
 * on a loaded asset. The test evaluates the built predicate against one stored row through a Criteria API that
 * answers each equality from that row, so a filter that drifts from the rule fails here.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-07
 * @updated 2026-12-07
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
        rowMatches = mock(Predicate.class);
        rowDoesNotMatch = mock(Predicate.class);
        when(root.get(ComplianceAssetConstant.FIELD_ORGANIZATION_ID)).thenReturn(organizationPath);
        when(root.get(ComplianceDiscoveryConstant.FIELD_SOURCE)).thenReturn(sourcePath);
        when(root.get(ComplianceDiscoveryConstant.FIELD_DISCOVERY_STATUS)).thenReturn(discoveryStatusPath);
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
        // AND holds when both sides hold.
        when(cb.and(any(Expression.class), any(Expression.class))).thenAnswer(invocation -> answerFor(
                invocation.getArgument(0) == rowMatches && invocation.getArgument(1) == rowMatches));
        // OR holds when either side holds.
        when(cb.or(any(Expression.class), any(Expression.class))).thenAnswer(invocation -> answerFor(
                invocation.getArgument(0) == rowMatches || invocation.getArgument(1) == rowMatches));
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
