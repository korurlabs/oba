package com.korur.oba.apps.kazan.runbook.specification;

// 1. Framework-level
import org.springframework.data.jpa.domain.Specification;

// 2. Third-party
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

// 3. Java SDK
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.runbook.constant.RunbookConstant;
import com.korur.oba.apps.kazan.runbook.dto.request.RunbookQueryRequest;
import com.korur.oba.apps.kazan.runbook.entity.Runbook;
import com.korur.oba.dojo.constant.CommonConstant;

/**
 * Purpose:
 * Builds the filter of the runbook list from its query request: the organization, a partial search, an exact
 * key, a control the runbook carries out and an asset it acts on.
 *
 * Bigger picture:
 * Every filter is null-guarded and ANDed, so a request without filters lists every live runbook of the
 * organization. The soft delete mapping of the entity already leaves deleted runbooks out.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-17
 */
public final class RunbookSpecification {

    /**
     * Purpose:
     * Prevents instantiation of this utility class.
     *
     * Bigger picture:
     * The class is only ever used through its static methods.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     */
    private RunbookSpecification() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Purpose:
     * A condition that keeps every row, for a filter the request leaves empty.
     *
     * Bigger picture:
     * Lets every filter return a specification, so filterBy ANDs them without null checks.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @return a condition that is always true
     */
    private static Specification<Runbook> noOp() {
        return (root, query, cb) -> cb.conjunction();
    }

    /**
     * Purpose:
     * Keeps the runbooks of one organization.
     *
     * Bigger picture:
     * The tenant filter every list starts from; without an organization nothing is listed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @return the organization condition
     */
    private static Specification<Runbook> byOrganization(UUID organizationId) {
        // Without an organization we must not fall back to "all organizations"; we return nothing instead.
        if (organizationId == null) {
            return (root, query, cb) -> cb.disjunction();
        }
        return (root, query, cb) -> cb.equal(root.get(RunbookConstant.FIELD_ORGANIZATION_ID),
                organizationId);
    }

    /**
     * Purpose:
     * Keeps the one runbook with exactly this key, case ignored.
     *
     * Bigger picture:
     * How a client looks a runbook up by its key; keys are stored upper case.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param key the key filter, or null
     * @return the key condition
     */
    private static Specification<Runbook> byKey(String key) {
        // An absent or blank filter adds no condition, so the list is not narrowed by it.
        if (key == null || key.isBlank()) {
            return noOp();
        }
        String storedKey = key.strip().toUpperCase(Locale.ROOT);
        return (root, query, cb) -> cb.equal(root.get(RunbookConstant.FIELD_KEY), storedKey);
    }

    /**
     * Purpose:
     * Keeps the runbooks whose key or title holds the search text, case ignored.
     *
     * Bigger picture:
     * The LIKE wildcards a user types are escaped, so a percent or underscore matches itself.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param keyword the search text, or null
     * @return the search condition
     */
    private static Specification<Runbook> bySearch(String keyword) {
        // An absent or blank filter adds no condition, so the list is not narrowed by it.
        if (keyword == null || keyword.isBlank()) {
            return noOp();
        }
        String escaped = keyword.trim().toLowerCase(Locale.ROOT)
                .replaceAll(RunbookConstant.LIKE_SPECIAL_CHARACTERS_PATTERN,
                        RunbookConstant.LIKE_ESCAPED_REPLACEMENT);
        String pattern = RunbookConstant.LIKE_WILDCARD + escaped + RunbookConstant.LIKE_WILDCARD;
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get(RunbookConstant.FIELD_KEY)), pattern,
                        RunbookConstant.LIKE_ESCAPE),
                cb.like(cb.lower(root.get(RunbookConstant.FIELD_TITLE)), pattern,
                        RunbookConstant.LIKE_ESCAPE));
    }

    /**
     * Purpose:
     * Keeps the runbooks that carry out this control, or adds no condition when controlId is null.
     *
     * Bigger picture:
     * The subquery has its own runbook root, matched to the outer one by ID, as the vulnerability list
     * filters on its assets: Hibernate fails on a subquery root correlated to a soft deleted entity when it adds a
     * join. The outer query is held to the organization and leaves deleted runbooks out, and a runbook
     * links only controls of its own organization, so a control of another organization keeps no runbook.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param controlId the control, or null for no filter
     * @return the control condition
     */
    private static Specification<Runbook> byControl(UUID controlId) {
        // No control chosen means the filter adds no condition, so the list is not narrowed by it.
        if (controlId == null) {
            return noOp();
        }
        return (root, query, cb) -> {
            Subquery<UUID> links = query.subquery(UUID.class);
            Root<Runbook> linkedRunbook = links.from(Runbook.class);
            Join<Runbook, ComplianceControl> control = linkedRunbook.join(RunbookConstant.FIELD_CONTROLS);
            links.select(linkedRunbook.get(CommonConstant.ID))
                    .where(cb.equal(linkedRunbook.get(CommonConstant.ID), root.get(CommonConstant.ID)),
                            cb.equal(control.get(CommonConstant.ID), controlId));
            return cb.exists(links);
        };
    }

    /**
     * Purpose:
     * Keeps the runbooks that act on this asset, or adds no condition when assetId is null.
     *
     * Bigger picture:
     * The subquery has its own runbook root, matched to the outer one by ID, as the vulnerability list
     * filters on its assets: Hibernate fails on a subquery root correlated to a soft deleted entity when it adds a
     * join. The outer query is held to the organization and leaves deleted runbooks out, and a runbook
     * links only assets of its own organization, so an asset of another organization keeps no runbook.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param assetId the asset, or null for no filter
     * @return the asset condition
     */
    private static Specification<Runbook> byAsset(UUID assetId) {
        // No asset chosen means the filter adds no condition, so the list is not narrowed by it.
        if (assetId == null) {
            return noOp();
        }
        return (root, query, cb) -> {
            Subquery<UUID> links = query.subquery(UUID.class);
            Root<Runbook> linkedRunbook = links.from(Runbook.class);
            Join<Runbook, ComplianceAsset> asset = linkedRunbook.join(RunbookConstant.FIELD_ASSETS);
            links.select(linkedRunbook.get(CommonConstant.ID))
                    .where(cb.equal(linkedRunbook.get(CommonConstant.ID), root.get(CommonConstant.ID)),
                            cb.equal(asset.get(CommonConstant.ID), assetId));
            return cb.exists(links);
        };
    }

    /**
     * Purpose:
     * Combines every filter of the request with the organization.
     *
     * Bigger picture:
     * The one entry point of the runbook list query.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param request        the filters, or null for none
     * @return the combined condition
     */
    public static Specification<Runbook> filterBy(UUID organizationId,
                                                  RunbookQueryRequest request) {
        Specification<Runbook> spec = byOrganization(organizationId);
        // Without a query request only the organization filter applies.
        if (request == null) {
            return spec;
        }
        return spec
                .and(byKey(request.getKey()))
                .and(bySearch(request.getSearch()))
                .and(byControl(request.getControlId()))
                .and(byAsset(request.getAssetId()));
    }
}
