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
import com.korur.oba.dojo.dto.QuerySortRequest;

/**
 * Query parameters for listing the assets of an organization. Not paged: an
 * inventory holds tens of assets.
 *
 * sortBy takes key (sorted by number), name, category, status, updatedAt, source,
 * discoveryStatus, resourceType, firstSeenAt or lastSeenAt; any other value, or none,
 * sorts by number, discovered assets without a number last. The criticality is
 * derived, not stored, so
 * it does not sort in the database.
 */
@Getter
@Setter
@NoArgsConstructor
public class ComplianceAssetQueryRequest extends QuerySortRequest {

    /**
     * Fields a client may sort by; key sorts by number.
     */
    private static final Set<String> SORTABLE_FIELDS = Set.of(ComplianceAssetConstant.FIELD_NAME,
            ComplianceAssetConstant.FIELD_CATEGORY, ComplianceAssetConstant.FIELD_STATUS,
            ComplianceAssetConstant.FIELD_UPDATED_AT, ComplianceDiscoveryConstant.FIELD_SOURCE,
            ComplianceDiscoveryConstant.FIELD_DISCOVERY_STATUS, ComplianceDiscoveryConstant.FIELD_RESOURCE_TYPE,
            ComplianceDiscoveryConstant.FIELD_FIRST_SEEN_AT, ComplianceDiscoveryConstant.FIELD_LAST_SEEN_AT);

    /**
     * Matches the key or the name, partial and case ignored. Null or blank means no
     * search.
     */
    @Schema(description = "Matches the key or the name, partial and case ignored", nullable = true,
            example = "cluster")
    @Size(max = ComplianceAssetConstant.SEARCH_MAX_LENGTH, message = ComplianceAssetConstant.SEARCH_SIZE_MESSAGE)
    private String search;

    /**
     * Filter by key, exact and case ignored, so the list holds at most one asset.
     */
    @Schema(description = "Filter by key, exact and case ignored", nullable = true, example = "BM-03")
    @Size(max = ComplianceAssetConstant.KEY_MAX_LENGTH, message = ComplianceAssetConstant.KEY_FILTER_SIZE_MESSAGE)
    private String key;

    @Schema(description = "Filter by category", nullable = true, example = "SOFTWARE")
    private ComplianceAssetCategory category;

    @Schema(description = "Filter by status", nullable = true, example = "ACTIVE")
    private ComplianceAssetStatus status;

    @Schema(description = "Filter by source", nullable = true, example = "AZURE")
    private ComplianceAssetSource source;

    @Schema(description = "Filter by discovery status; MANUAL assets have none", nullable = true, example = "NEW")
    private ComplianceAssetDiscoveryStatus discoveryStatus;

    @Schema(description = "Filter by resource type; MANUAL assets have none", nullable = true,
            example = "GITHUB_REPOSITORY")
    private ComplianceAssetResourceType resourceType;

    @Override
    protected Class<?> getSortEntityClass() {
        return ComplianceAsset.class;
    }

    /**
     * Number ascending, the inventory order.
     */
    @Override
    protected Sort defaultSort() {
        return Sort.by(Sort.Order.asc(ComplianceAssetConstant.FIELD_NUMBER));
    }

    /**
     * Only the offered fields sort; key sorts by number.
     */
    @Override
    protected String toSortProperty(String requestedSortBy) {
        if (ComplianceAssetConstant.SORT_BY_KEY.equals(requestedSortBy)) {
            return ComplianceAssetConstant.FIELD_NUMBER;
        }
        if (SORTABLE_FIELDS.contains(requestedSortBy)) {
            return requestedSortBy;
        }
        return null;
    }

    /**
     * Number ascending before the id, so rows with equal values keep the inventory order.
     */
    @Override
    protected Sort tieBreakSort() {
        return Sort.by(Sort.Order.asc(ComplianceAssetConstant.FIELD_NUMBER),
                Sort.Order.asc(CommonConstant.ID));
    }
}
