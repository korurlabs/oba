package com.korur.oba.apps.kazan.compliance.dto.request;

// 1. Framework-level
import org.springframework.data.domain.Sort;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 3. Java SDK
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDiscoveryConstant;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.dto.QueryRequest;

/**
 * Purpose:
 * Holds the query parameters for listing the assets of an organization.
 *
 * Bigger picture:
 * Paged through {@link QueryRequest}: page starts at 1 and amount is 1 to 50, 25 when
 * absent, because a discovered inventory can hold hundreds of assets. sortBy takes key
 * (sorted by number), name, category, status, updatedAt, source, discoveryStatus,
 * resourceType, firstSeenAt or lastSeenAt; any other value, or none, sorts by number,
 * discovered assets without a number last. The criticality is derived, not stored, so
 * it does not sort in the database. inventory=true narrows the list to the assets the
 * Inventory tab and the risk and control pickers offer. missing=true keeps the finds the
 * last complete sync of their source no longer returned, missing=false every other asset.
 * ownerId keeps the assets that member owns.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-16
 */
@Getter
@Setter
@NoArgsConstructor
public class ComplianceAssetQueryRequest extends QueryRequest {

    // The only fields a client may sort by under their own name; key is offered too and sorts by number.
    private static final Set<String> SORTABLE_FIELDS = Set.of(ComplianceAssetConstant.FIELD_NAME,
            ComplianceAssetConstant.FIELD_CATEGORY, ComplianceAssetConstant.FIELD_STATUS,
            ComplianceAssetConstant.FIELD_UPDATED_AT, ComplianceDiscoveryConstant.FIELD_SOURCE,
            ComplianceDiscoveryConstant.FIELD_DISCOVERY_STATUS, ComplianceDiscoveryConstant.FIELD_RESOURCE_TYPE,
            ComplianceDiscoveryConstant.FIELD_FIRST_SEEN_AT, ComplianceDiscoveryConstant.FIELD_LAST_SEEN_AT);

    // Partial match on key, name, provider name or external id, case ignored; null or blank means no search.
    @Schema(description = "Matches the key, the name, the provider's resource name or the external id, partial "
            + "and case ignored", nullable = true, example = "cluster")
    @Size(max = ComplianceAssetConstant.SEARCH_MAX_LENGTH, message = ComplianceAssetConstant.SEARCH_SIZE_MESSAGE)
    private String search;

    // Exact key filter, case ignored, so the list holds at most one asset.
    @Schema(description = "Filter by key, exact and case ignored", nullable = true, example = "KAST-03")
    @Size(max = ComplianceAssetConstant.KEY_MAX_LENGTH, message = ComplianceAssetConstant.KEY_FILTER_SIZE_MESSAGE)
    private String key;

    // Keeps one category of the inventory; null means every category.
    @Schema(description = "Filter by category", nullable = true, example = "SOFTWARE")
    private ComplianceAssetCategory category;

    // Separates live assets from retired ones; null means both.
    @Schema(description = "Filter by status", nullable = true, example = "ACTIVE")
    private ComplianceAssetStatus status;

    // Keeps the assets of one source (manual or a discovery connector); null means every source.
    @Schema(description = "Filter by source", nullable = true, example = "AZURE")
    private ComplianceAssetSource source;

    // Keeps discovered assets in one review state; MANUAL assets never match a value.
    @Schema(description = "Filter by discovery status; MANUAL assets have none", nullable = true, example = "NEW")
    private ComplianceAssetDiscoveryStatus discoveryStatus;

    // Keeps discovered assets of one resource kind; MANUAL assets never match a value.
    @Schema(description = "Filter by resource type; MANUAL assets have none", nullable = true,
            example = "GITHUB_REPOSITORY")
    private ComplianceAssetResourceType resourceType;

    // true keeps only the inventory: hand-made assets and finds reviewed IN_SCOPE; false or null keeps every asset.
    @Schema(description = "true keeps only the inventory: assets of source MANUAL and finds with discovery status "
            + "IN_SCOPE; false or absent keeps every asset", nullable = true, example = "true")
    private Boolean inventory;

    // Exact provider id, case ignored, so a find can be looked up by its Azure resource id or GitHub id.
    @Schema(description = "Filter by external id, exact and case ignored; MANUAL assets have none", nullable = true,
            example = "/subscriptions/0b1c2d3e-4f50-4a6b-8c7d-9e0f1a2b3c4d/resourcegroups/prod/providers/"
                    + "microsoft.containerservice/managedclusters/example-prod-aks")
    @Size(max = ComplianceDiscoveryConstant.EXTERNAL_ID_MAX_LENGTH,
            message = ComplianceDiscoveryConstant.EXTERNAL_ID_FILTER_SIZE_MESSAGE)
    private String externalId;

    // Keeps the assets one member owns, so an owner sees the assets they answer for; null means every owner.
    @Schema(description = "Keep the assets owned by this member (user id)", nullable = true,
            example = "0e1f2a3b-4c5d-4e6f-9a7b-8c9d0e1f2a3b")
    private UUID ownerId;

    // Keeps the assets one Otak supplier provides, so a supplier review lists what depends on it; null means any.
    @Schema(description = "Keep the assets this Otak supplier provides (relation id, exact)", nullable = true,
            example = "3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f")
    private UUID supplierId;

    // true keeps the assets that name a supplier, false the ones that name none, so the gaps can be listed.
    @Schema(description = "true keeps the assets that name a supplier, false the assets that name none; absent "
            + "keeps every asset", nullable = true, example = "false")
    private Boolean hasSupplier;

    // Keeps the LINKED finds that are part of this asset; null means no part-of filter.
    @Schema(description = "Filter by the asset the finds are part of (exact)", nullable = true,
            example = "7e8f9a0b-1c2d-4e3f-8a4b-5c6d7e8f9a0b")
    private UUID partOfAssetId;

    // true keeps the finds the last complete sync of their source did not see; false keeps every other asset.
    @Schema(description = "true keeps the finds last seen before the last successful sync of their source; false "
            + "keeps every other asset, MANUAL assets included; absent keeps every asset", nullable = true,
            example = "true")
    private Boolean missing;

    /**
     * Purpose:
     * Names the entity whose fields the sort refers to.
     *
     * Bigger picture:
     * Lets {@link QueryRequest} check sort properties against {@link ComplianceAsset}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the asset entity class
     */
    @Override
    protected Class<?> getSortEntityClass() {
        return ComplianceAsset.class;
    }

    /**
     * Purpose:
     * Sorts assets by number ascending when the client asks for no sort.
     *
     * Bigger picture:
     * Number ascending is the inventory order, the order in which assets were registered.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the sort by number ascending
     */
    @Override
    protected Sort defaultSort() {
        return Sort.by(Sort.Order.asc(ComplianceAssetConstant.FIELD_NUMBER));
    }

    /**
     * Purpose:
     * Maps a requested sortBy to an entity property, offering only the fields of
     * {@link #SORTABLE_FIELDS} plus key.
     *
     * Bigger picture:
     * key sorts by number, since the text of a key puts KAST-100 before KAST-99. Any
     * other value returns null, which makes {@link QueryRequest} fall back to the
     * default sort.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param requestedSortBy the sortBy the client sent
     * @return the property to sort by, or null when it is not offered
     */
    @Override
    protected String toSortProperty(String requestedSortBy) {
        // A key sorts by number, so KAST-100 comes after KAST-99 and a prefix change does not mix the order.
        if (ComplianceAssetConstant.SORT_BY_KEY.equals(requestedSortBy)) {
            return ComplianceAssetConstant.FIELD_NUMBER;
        }

        // Only an offered field reaches the sort, so sortBy cannot order by any other column.
        if (SORTABLE_FIELDS.contains(requestedSortBy)) {
            return requestedSortBy;
        }
        return null;
    }

    /**
     * Purpose:
     * Orders rows that are equal on the requested sort.
     *
     * Bigger picture:
     * Number ascending before the id keeps equal rows in inventory order, so the list
     * does not reshuffle between two reads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return the tie-break sort by number, then id
     */
    @Override
    protected Sort tieBreakSort() {
        return Sort.by(Sort.Order.asc(ComplianceAssetConstant.FIELD_NUMBER),
                Sort.Order.asc(CommonConstant.ID));
    }
}
