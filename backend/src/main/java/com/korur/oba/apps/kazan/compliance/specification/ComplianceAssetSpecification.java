package com.korur.oba.apps.kazan.compliance.specification;

// 1. Framework-level
import org.springframework.data.jpa.domain.Specification;

// 2. Third-party

// 3. Java SDK
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDiscoveryConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetQueryRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;

/**
 * JPA Specification builder for ComplianceAsset entity queries.
 *
 * Every public builder starts with byOrganization, so an asset is only ever listed
 * within its own organization. Uses noOp() with cb.conjunction() for null
 * parameters to ensure correct AND chaining.
 */
public final class ComplianceAssetSpecification {

    private ComplianceAssetSpecification() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Returns a no-op specification that matches all records.
     * Uses cb.conjunction() which translates to SQL TRUE (or 1=1).
     *
     * WARNING: Do NOT use Specification.anyOf() here -- it matches NOTHING!
     */
    private static Specification<ComplianceAsset> noOp() {
        return (root, query, cb) -> cb.conjunction();
    }

    /**
     * Keeps the assets of one organization.
     * Returns a disjunction (SQL FALSE / match-nothing) if organizationId is null.
     */
    private static Specification<ComplianceAsset> byOrganization(UUID organizationId) {
        if (organizationId == null) {
            return (root, query, cb) -> cb.disjunction();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceAssetConstant.FIELD_ORGANIZATION_ID), organizationId);
    }

    /**
     * Filters by category. Returns no-op if category is null.
     */
    private static Specification<ComplianceAsset> byCategory(ComplianceAssetCategory category) {
        if (category == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceAssetConstant.FIELD_CATEGORY), category);
    }

    /**
     * Filters by status. Returns no-op if status is null.
     */
    private static Specification<ComplianceAsset> byStatus(ComplianceAssetStatus status) {
        if (status == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceAssetConstant.FIELD_STATUS), status);
    }

    /**
     * Filters by source. Returns no-op if source is null.
     */
    private static Specification<ComplianceAsset> bySource(ComplianceAssetSource source) {
        if (source == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceDiscoveryConstant.FIELD_SOURCE), source);
    }

    /**
     * Filters by discovery status, which MANUAL assets lack. Returns no-op if it is null.
     */
    private static Specification<ComplianceAsset> byDiscoveryStatus(ComplianceAssetDiscoveryStatus discoveryStatus) {
        if (discoveryStatus == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceDiscoveryConstant.FIELD_DISCOVERY_STATUS),
                discoveryStatus);
    }

    /**
     * Filters by resource type, which MANUAL assets lack. Returns no-op if it is null.
     */
    private static Specification<ComplianceAsset> byResourceType(ComplianceAssetResourceType resourceType) {
        if (resourceType == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceDiscoveryConstant.FIELD_RESOURCE_TYPE), resourceType);
    }

    /**
     * Keeps the asset with this key, case ignored: keys are stored in upper case and
     * unique per organization, so at most one asset matches.
     * Returns no-op if key is null or blank.
     */
    private static Specification<ComplianceAsset> byKey(String key) {
        if (key == null || key.isBlank()) {
            return noOp();
        }
        String storedKey = key.strip().toUpperCase(Locale.ROOT);
        return (root, query, cb) -> cb.equal(root.get(ComplianceAssetConstant.FIELD_KEY), storedKey);
    }

    /**
     * Matches the key or the name, case ignored, with the wildcards of LIKE escaped.
     * Returns no-op if keyword is null or blank.
     */
    private static Specification<ComplianceAsset> bySearch(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return noOp();
        }
        String escaped = keyword.trim().toLowerCase(Locale.ROOT)
                .replaceAll(ComplianceAssetConstant.LIKE_SPECIAL_CHARACTERS_PATTERN,
                        ComplianceAssetConstant.LIKE_ESCAPED_REPLACEMENT);
        String pattern = ComplianceAssetConstant.LIKE_WILDCARD + escaped + ComplianceAssetConstant.LIKE_WILDCARD;
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get(ComplianceAssetConstant.FIELD_KEY)), pattern,
                        ComplianceAssetConstant.LIKE_ESCAPE),
                cb.like(cb.lower(root.get(ComplianceAssetConstant.FIELD_NAME)), pattern,
                        ComplianceAssetConstant.LIKE_ESCAPE));
    }

    /**
     * Builds the composite specification of the asset list: the assets of the
     * organization, narrowed by the request's category, status, source, discovery
     * status, resource type, key and search.
     *
     * @param organizationId the request's organization
     * @param request        the query request containing filter criteria
     * @return combined specification with all applicable filters
     */
    public static Specification<ComplianceAsset> filterBy(UUID organizationId, ComplianceAssetQueryRequest request) {
        Specification<ComplianceAsset> spec = byOrganization(organizationId);
        if (request == null) {
            return spec;
        }
        return spec
                .and(byCategory(request.getCategory()))
                .and(byStatus(request.getStatus()))
                .and(bySource(request.getSource()))
                .and(byDiscoveryStatus(request.getDiscoveryStatus()))
                .and(byResourceType(request.getResourceType()))
                .and(byKey(request.getKey()))
                .and(bySearch(request.getSearch()));
    }
}
