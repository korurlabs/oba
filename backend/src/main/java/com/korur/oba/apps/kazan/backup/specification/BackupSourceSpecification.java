package com.korur.oba.apps.kazan.backup.specification;

// 1. Framework-level
import org.springframework.data.jpa.domain.Specification;

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.BackupSourceConstant;
import com.korur.oba.apps.kazan.backup.dto.request.BackupSourceQueryRequest;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.enums.BackupSourceStatus;
import com.korur.oba.apps.kazan.backup.enums.BackupSystem;

/**
 * JPA Specification builder for BackupSource entity queries.
 *
 * Every public builder starts with byOrganization, so a source is only ever listed within its own
 * organization. Uses noOp() with cb.conjunction() for null parameters to ensure correct AND
 * chaining.
 */
public final class BackupSourceSpecification {

    private BackupSourceSpecification() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Returns a no-op specification that matches all records.
     * Uses cb.conjunction() which translates to SQL TRUE (or 1=1).
     *
     * WARNING: Do NOT use Specification.anyOf() here -- it matches NOTHING!
     */
    private static Specification<BackupSource> noOp() {
        return (root, query, cb) -> cb.conjunction();
    }

    /**
     * Keeps the sources of one organization.
     * Returns a disjunction (SQL FALSE / match-nothing) if organizationId is null, so a missing
     * organization never lists the sources of every one.
     */
    private static Specification<BackupSource> byOrganization(UUID organizationId) {
        if (organizationId == null) {
            return (root, query, cb) -> cb.disjunction();
        }
        return (root, query, cb) -> cb.equal(root.get(BackupSourceConstant.FIELD_ORGANIZATION_ID), organizationId);
    }

    /**
     * Filters by status.
     * Returns no-op if status is null.
     */
    private static Specification<BackupSource> byStatus(BackupSourceStatus status) {
        if (status == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(BackupSourceConstant.FIELD_STATUS), status);
    }

    /**
     * Filters by Azure connection, exact.
     * Returns no-op if connectionId is null.
     */
    private static Specification<BackupSource> byConnection(UUID connectionId) {
        if (connectionId == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(BackupSourceConstant.FIELD_CONNECTION_ID), connectionId);
    }

    /**
     * Filters by system.
     * Returns no-op if system is null.
     */
    private static Specification<BackupSource> bySystem(BackupSystem system) {
        if (system == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(BackupSourceConstant.FIELD_SYSTEM), system);
    }

    /**
     * Filters by the compliance asset the source is read through, exact.
     * Returns no-op if assetId is null.
     */
    private static Specification<BackupSource> byAsset(UUID assetId) {
        if (assetId == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(BackupSourceConstant.FIELD_ASSET_ID), assetId);
    }

    /**
     * Keeps the sources discovery has not matched to an asset yet when true, those with an asset when false.
     * Returns no-op if assetMissing is null.
     */
    private static Specification<BackupSource> byAssetMissing(Boolean assetMissing) {
        if (assetMissing == null) {
            return noOp();
        }
        if (assetMissing) {
            return (root, query, cb) -> cb.isNull(root.get(BackupSourceConstant.FIELD_ASSET_ID));
        }
        return (root, query, cb) -> cb.isNotNull(root.get(BackupSourceConstant.FIELD_ASSET_ID));
    }

    /**
     * Matches the name, the resource name a source not matched yet keeps, or an asset whose resource name the
     * caller found matching, case ignored. The wildcards of LIKE are escaped, so a search for "100%" matches only
     * that text. The asset side is read by the compliance domain, which owns the asset's resource name.
     * Returns no-op if keyword is null or blank.
     */
    private static Specification<BackupSource> bySearch(String keyword, Collection<UUID> assetsMatchingSearch) {
        if (keyword == null || keyword.isBlank()) {
            return noOp();
        }
        String escaped = keyword.trim().toLowerCase(Locale.ROOT)
                .replaceAll(BackupSourceConstant.LIKE_SPECIAL_CHARACTERS_PATTERN,
                        BackupSourceConstant.LIKE_ESCAPED_REPLACEMENT);
        String pattern = BackupSourceConstant.LIKE_WILDCARD + escaped + BackupSourceConstant.LIKE_WILDCARD;
        if (assetsMatchingSearch == null || assetsMatchingSearch.isEmpty()) {
            return (root, query, cb) -> cb.or(
                    cb.like(cb.lower(root.get(BackupSourceConstant.FIELD_NAME)), pattern,
                            BackupSourceConstant.LIKE_ESCAPE),
                    cb.like(cb.lower(root.get(BackupSourceConstant.FIELD_RESOURCE_NAME)), pattern,
                            BackupSourceConstant.LIKE_ESCAPE));
        }
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get(BackupSourceConstant.FIELD_NAME)), pattern,
                        BackupSourceConstant.LIKE_ESCAPE),
                cb.like(cb.lower(root.get(BackupSourceConstant.FIELD_RESOURCE_NAME)), pattern,
                        BackupSourceConstant.LIKE_ESCAPE),
                root.get(BackupSourceConstant.FIELD_ASSET_ID).in(assetsMatchingSearch));
    }

    /**
     * Builds the composite specification of the source list: the sources of the organization,
     * narrowed by the request's search, status, connection, system, asset and missing asset filters.
     *
     * @param organizationId       the request's organization
     * @param request              the query request containing filter criteria
     * @param assetsMatchingSearch the organization's assets whose resource name matches the search; empty when
     *                             there is no search or no match
     * @return combined specification with all applicable filters
     */
    public static Specification<BackupSource> filterBy(UUID organizationId, BackupSourceQueryRequest request,
                                                       Collection<UUID> assetsMatchingSearch) {
        Specification<BackupSource> spec = byOrganization(organizationId);
        if (request == null) {
            return spec;
        }
        return spec
                .and(byStatus(request.getStatus()))
                .and(byConnection(request.getConnectionId()))
                .and(bySystem(request.getSystem()))
                .and(byAsset(request.getAssetId()))
                .and(byAssetMissing(request.getAssetMissing()))
                .and(bySearch(request.getSearch(), assetsMatchingSearch));
    }
}
