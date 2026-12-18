package com.korur.oba.apps.kazan.compliance.specification;

// 1. Framework-level
import org.springframework.data.jpa.domain.Specification;

// 2. Third-party
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

// 3. Java SDK
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDiscoveryConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetQueryRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceDiscoverySource;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;

/**
 * Purpose:
 * JPA Specification builder for {@link ComplianceAsset} entity queries.
 *
 * Bigger picture:
 * Every public builder starts with {@link #byOrganization}, so an asset is only ever listed
 * within its own organization. Uses {@link #noOp()} with cb.conjunction() for null
 * parameters to ensure correct AND chaining.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-16
 */
public final class ComplianceAssetSpecification {

    /**
     * Purpose:
     * Prevents instances of this static builder.
     *
     * Bigger picture:
     * The class only holds static specification factories, so an instance has no use.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    private ComplianceAssetSpecification() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Purpose:
     * Returns a no-op specification that matches all records.
     * Uses cb.conjunction() which translates to SQL TRUE (or 1=1).
     *
     * Bigger picture:
     * Stands in for an absent filter, so the AND chain of {@link #filterBy} stays unbroken.
     * {@link Specification#anyOf} must not be used here: with no arguments it matches nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @return a specification that matches every asset
     */
    private static Specification<ComplianceAsset> noOp() {
        return (root, query, cb) -> cb.conjunction();
    }

    /**
     * Purpose:
     * Keeps the assets of one organization.
     * Returns a disjunction (SQL FALSE / match-nothing) if organizationId is null.
     *
     * Bigger picture:
     * The tenant boundary of the asset list: a missing organization never lists the
     * assets of every organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId the request's organization
     * @return the organization filter
     */
    private static Specification<ComplianceAsset> byOrganization(UUID organizationId) {
        // Without an organization we must not fall back to "all organizations"; we return nothing instead.
        if (organizationId == null) {
            return (root, query, cb) -> cb.disjunction();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceAssetConstant.FIELD_ORGANIZATION_ID), organizationId);
    }

    /**
     * Purpose:
     * Filters by category. Returns no-op if category is null.
     *
     * Bigger picture:
     * Lets the asset register be narrowed to one kind of asset, such as software or
     * hardware.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param category the category to keep, or null for all
     * @return the category filter
     */
    private static Specification<ComplianceAsset> byCategory(ComplianceAssetCategory category) {
        // No category chosen means every category is shown, so the filter adds no condition.
        if (category == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceAssetConstant.FIELD_CATEGORY), category);
    }

    /**
     * Purpose:
     * Filters by status. Returns no-op if status is null.
     *
     * Bigger picture:
     * Lets the asset register show only active or only retired assets.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param status the status to keep, or null for all
     * @return the status filter
     */
    private static Specification<ComplianceAsset> byStatus(ComplianceAssetStatus status) {
        // No status chosen means every status is shown, so the filter adds no condition.
        if (status == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceAssetConstant.FIELD_STATUS), status);
    }

    /**
     * Purpose:
     * Filters by source. Returns no-op if source is null.
     *
     * Bigger picture:
     * Lets the inventory show only the assets members registered, or only those one
     * discovery connector found.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param source the source to keep, or null for all
     * @return the source filter
     */
    private static Specification<ComplianceAsset> bySource(ComplianceAssetSource source) {
        // No source chosen means assets of every source are shown, so the filter adds no condition.
        if (source == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceDiscoveryConstant.FIELD_SOURCE), source);
    }

    /**
     * Purpose:
     * Filters by discovery status. Returns no-op if it is null.
     *
     * Bigger picture:
     * Feeds the discovery review, such as the queue of NEW assets. MANUAL assets have
     * no discovery status, so a value always leaves them out.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param discoveryStatus the review state to keep, or null for all
     * @return the discovery status filter
     */
    private static Specification<ComplianceAsset> byDiscoveryStatus(ComplianceAssetDiscoveryStatus discoveryStatus) {
        // No discovery status chosen means every review state is shown, so the filter adds no condition.
        if (discoveryStatus == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceDiscoveryConstant.FIELD_DISCOVERY_STATUS),
                discoveryStatus);
    }

    /**
     * Purpose:
     * Filters by resource type. Returns no-op if it is null.
     *
     * Bigger picture:
     * Lets the review narrow discovered assets to one kind of provider object. MANUAL
     * assets have no resource type, so a value always leaves them out.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param resourceType the kind of provider object to keep, or null for all
     * @return the resource type filter
     */
    private static Specification<ComplianceAsset> byResourceType(ComplianceAssetResourceType resourceType) {
        // No resource type chosen means every kind is shown, so the filter adds no condition.
        if (resourceType == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceDiscoveryConstant.FIELD_RESOURCE_TYPE), resourceType);
    }

    /**
     * Purpose:
     * Keeps only the inventory when inventory is true: assets made by hand, and finds reviewed as IN_SCOPE.
     * Returns no-op if inventory is null or false.
     *
     * Bigger picture:
     * The database form of
     * {@link com.korur.oba.apps.kazan.compliance.helper.ComplianceAssetInventoryRule#isInTheInventory},
     * which decides the same question for one loaded asset; a change to the inventory rule changes both. The
     * Inventory tab and the risk and control pickers list through it, so they offer exactly the assets a risk or
     * control may link.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param inventory true to keep only the inventory; null or false keeps every asset
     * @return the inventory filter
     */
    private static Specification<ComplianceAsset> byInventory(Boolean inventory) {
        // Only an explicit true narrows the list; false and absent both list every asset.
        if (!Boolean.TRUE.equals(inventory)) {
            return noOp();
        }
        return (root, query, cb) -> cb.or(
                cb.equal(root.get(ComplianceDiscoveryConstant.FIELD_SOURCE), ComplianceAssetSource.MANUAL),
                cb.equal(root.get(ComplianceDiscoveryConstant.FIELD_DISCOVERY_STATUS),
                        ComplianceAssetDiscoveryStatus.IN_SCOPE));
    }

    /**
     * Purpose:
     * Keeps the find with this provider id, case ignored. Returns no-op if externalId is null or blank.
     *
     * Bigger picture:
     * Azure ids are case-insensitive and stored lower-cased, GitHub ids are digits, so comparing both sides in
     * lower case finds an Azure resource however its id was copied from the portal. MANUAL assets have no
     * external id, so a value always leaves them out.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param externalId the provider id, any case
     * @return the external id filter
     */
    private static Specification<ComplianceAsset> byExternalId(String externalId) {
        // An absent or blank filter adds no condition, so the list is not narrowed by it.
        if (externalId == null || externalId.isBlank()) {
            return noOp();
        }
        String lowerCaseExternalId = externalId.strip().toLowerCase(Locale.ROOT);
        return (root, query, cb) -> cb.equal(cb.lower(root.get(ComplianceDiscoveryConstant.FIELD_EXTERNAL_ID)),
                lowerCaseExternalId);
    }

    /**
     * Purpose:
     * Keeps the LINKED finds that are part of this asset. Returns no-op if partOfAssetId is null.
     *
     * Bigger picture:
     * Lists the parts of an asset on its detail, such as the repositories under one source code asset.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param partOfAssetId the asset the parts belong to, or null for no filter
     * @return the part-of filter
     */
    private static Specification<ComplianceAsset> byPartOfAsset(UUID partOfAssetId) {
        // No parent chosen means every asset is shown, so the filter adds no condition.
        if (partOfAssetId == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceDiscoveryConstant.FIELD_PART_OF_ID), partOfAssetId);
    }

    /**
     * Purpose:
     * Keeps the assets this member owns. Returns no-op if ownerId is null.
     *
     * Bigger picture:
     * Lets an asset owner list the assets they answer for. A discovered asset not yet in scope has no owner, so it
     * never matches an owner.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param ownerId the user id of the owner
     * @return the owner filter
     */
    private static Specification<ComplianceAsset> byOwner(UUID ownerId) {
        // An absent filter adds no condition, so the list is not narrowed by it.
        if (ownerId == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceAssetConstant.FIELD_OWNER_ID), ownerId);
    }

    /**
     * Purpose:
     * Keeps the assets this Otak supplier provides. Returns no-op if supplierId is null.
     *
     * Bigger picture:
     * Lets a supplier review list the assets that depend on one supplier. An asset that names no supplier never
     * matches.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param supplierId the Otak relation id of the supplier
     * @return the supplier filter
     */
    private static Specification<ComplianceAsset> bySupplier(UUID supplierId) {
        // An absent filter adds no condition, so the list is not narrowed by it.
        if (supplierId == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceAssetConstant.FIELD_SUPPLIER_ID), supplierId);
    }

    /**
     * Purpose:
     * Keeps the assets that name a supplier when hasSupplier is true, and the ones that name none when it is false.
     * Returns no-op if hasSupplier is null.
     *
     * Bigger picture:
     * Lets an auditor list the third-party services whose supplier is not yet linked.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param hasSupplier true for the assets with a supplier, false for those without, null for no filter
     * @return the supplier presence filter
     */
    private static Specification<ComplianceAsset> byHasSupplier(Boolean hasSupplier) {
        // No choice means every asset is shown, so the filter adds no condition.
        if (hasSupplier == null) {
            return noOp();
        }
        // true asks for the assets that name a supplier.
        if (hasSupplier) {
            return (root, query, cb) -> cb.isNotNull(root.get(ComplianceAssetConstant.FIELD_SUPPLIER_ID));
        }
        // false asks for the assets that name none.
        return (root, query, cb) -> cb.isNull(root.get(ComplianceAssetConstant.FIELD_SUPPLIER_ID));
    }

    /**
     * Purpose:
     * Keeps the missing finds when missing is true, and every other asset when it is false. Returns no-op if
     * missing is null.
     *
     * Bigger picture:
     * A find is missing when the last complete sync of its source did not see it, the database form of
     * {@link com.korur.oba.apps.kazan.compliance.helper.ComplianceAssetMissingRule#isMissing}, which decides it
     * for one loaded asset; a change to the rule changes both. A MANUAL asset and a find whose source never
     * read completely are never missing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param missing true for the missing finds, false for every other asset, null for no filter
     * @return the missing filter
     */
    private static Specification<ComplianceAsset> byMissing(Boolean missing) {
        // No choice means every asset is shown, so the filter adds no condition.
        if (missing == null) {
            return noOp();
        }
        // true asks for the finds the provider no longer returns.
        if (missing) {
            return isMissing();
        }
        // false asks for everything else, hand-made assets included.
        return Specification.not(isMissing());
    }

    /**
     * Purpose:
     * Matches a find last seen before the last successful sync of its source.
     *
     * Bigger picture:
     * A failed sync moves neither time, so an outage never makes finds look gone. The sources table holds no
     * MANUAL row and an unset time compares as unknown, so a hand-made asset and a find whose source never
     * succeeded never match.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @return the missing condition
     */
    private static Specification<ComplianceAsset> isMissing() {
        return (root, query, cb) -> {
            Subquery<Integer> lastCompleteReadOfItsSource = query.subquery(Integer.class);
            Root<ComplianceDiscoverySource> sourceState = lastCompleteReadOfItsSource.from(
                    ComplianceDiscoverySource.class);
            lastCompleteReadOfItsSource.select(cb.literal(1)).where(
                    cb.equal(sourceState.get(ComplianceAssetConstant.FIELD_ORGANIZATION_ID),
                            root.get(ComplianceAssetConstant.FIELD_ORGANIZATION_ID)),
                    cb.equal(sourceState.get(ComplianceDiscoveryConstant.FIELD_SOURCE),
                            root.get(ComplianceDiscoveryConstant.FIELD_SOURCE)),
                    cb.lessThan(root.<Instant>get(ComplianceDiscoveryConstant.FIELD_LAST_SEEN_AT),
                            sourceState.<Instant>get(ComplianceDiscoveryConstant.FIELD_LAST_SUCCEEDED_AT)));
            return cb.exists(lastCompleteReadOfItsSource);
        };
    }

    /**
     * Purpose:
     * Keeps the asset with this key, case ignored. Returns no-op if key is null or blank.
     *
     * Bigger picture:
     * Keys are stored in upper case and unique per organization, so at most one asset
     * matches; lookups by key go through the list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param key the asset key, any case
     * @return the key filter
     */
    private static Specification<ComplianceAsset> byKey(String key) {
        // An absent or blank filter adds no condition, so the list is not narrowed by it.
        if (key == null || key.isBlank()) {
            return noOp();
        }
        String storedKey = key.strip().toUpperCase(Locale.ROOT);
        return (root, query, cb) -> cb.equal(root.get(ComplianceAssetConstant.FIELD_KEY), storedKey);
    }

    /**
     * Purpose:
     * Matches the key, the name, the provider's resource name or the external id, case
     * ignored. Returns no-op if keyword is null or blank.
     *
     * Bigger picture:
     * A reviewer finds a find by what the provider calls it (korurlabs/oba) or by part of
     * its Azure id (a resource group). The wildcards of LIKE are escaped, so a search for
     * "100%" matches only that text and a user cannot widen the search by accident.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-08
     * @param keyword the partial key, name, resource name or external id
     * @return the search filter
     */
    private static Specification<ComplianceAsset> bySearch(String keyword) {
        // An absent or blank filter adds no condition, so the list is not narrowed by it.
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
                        ComplianceAssetConstant.LIKE_ESCAPE),
                cb.like(cb.lower(root.get(ComplianceDiscoveryConstant.FIELD_RESOURCE_NAME)), pattern,
                        ComplianceAssetConstant.LIKE_ESCAPE),
                cb.like(cb.lower(root.get(ComplianceDiscoveryConstant.FIELD_EXTERNAL_ID)), pattern,
                        ComplianceAssetConstant.LIKE_ESCAPE));
    }

    /**
     * Purpose:
     * Builds the composite specification of the asset list: the assets of the
     * organization, narrowed by the request's category, status, source, discovery
     * status, resource type, inventory, external id, part-of asset, owner, supplier, supplier presence, missing,
     * key and search.
     *
     * Bigger picture:
     * The only entry point of the asset list query; the filters combine with AND, so
     * every extra filter narrows the list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-19
     * @param organizationId the request's organization
     * @param request        the query request containing filter criteria
     * @return combined specification with all applicable filters
     */
    public static Specification<ComplianceAsset> filterBy(UUID organizationId, ComplianceAssetQueryRequest request) {
        Specification<ComplianceAsset> spec = byOrganization(organizationId);
        // Without a query request only the organization filter applies.
        if (request == null) {
            return spec;
        }
        return spec
                .and(byCategory(request.getCategory()))
                .and(byStatus(request.getStatus()))
                .and(bySource(request.getSource()))
                .and(byDiscoveryStatus(request.getDiscoveryStatus()))
                .and(byResourceType(request.getResourceType()))
                .and(byInventory(request.getInventory()))
                .and(byExternalId(request.getExternalId()))
                .and(byPartOfAsset(request.getPartOfAssetId()))
                .and(byOwner(request.getOwnerId()))
                .and(bySupplier(request.getSupplierId()))
                .and(byHasSupplier(request.getHasSupplier()))
                .and(byMissing(request.getMissing()))
                .and(byKey(request.getKey()))
                .and(bySearch(request.getSearch()));
    }
}
