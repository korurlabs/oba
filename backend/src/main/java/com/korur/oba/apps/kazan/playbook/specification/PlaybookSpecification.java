package com.korur.oba.apps.kazan.playbook.specification;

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
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.playbook.constant.PlaybookConstant;
import com.korur.oba.apps.kazan.playbook.dto.request.PlaybookQueryRequest;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.dojo.constant.CommonConstant;

/**
 * Purpose:
 * Builds the filter of the playbook list from its query request: the organization, a partial search, an exact
 * key and a control the playbook carries out.
 *
 * Bigger picture:
 * Every filter is null-guarded and ANDed, so a request without filters lists every live playbook of the
 * organization. The soft delete mapping of the entity already leaves deleted playbooks out.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-17
 */
public final class PlaybookSpecification {

    /**
     * Purpose:
     * Prevents instantiation of this utility class.
     *
     * Bigger picture:
     * The class is only ever used through its static methods.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     */
    private PlaybookSpecification() {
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
     * @since 2026-12-09
     * @updated 2026-12-09
     * @return a condition that is always true
     */
    private static Specification<Playbook> noOp() {
        return (root, query, cb) -> cb.conjunction();
    }

    /**
     * Purpose:
     * Keeps the playbooks of one organization.
     *
     * Bigger picture:
     * The tenant filter every list starts from; without an organization nothing is listed.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @return the organization condition
     */
    private static Specification<Playbook> byOrganization(UUID organizationId) {
        // Without an organization we must not fall back to "all organizations"; we return nothing instead.
        if (organizationId == null) {
            return (root, query, cb) -> cb.disjunction();
        }
        return (root, query, cb) -> cb.equal(root.get(PlaybookConstant.FIELD_ORGANIZATION_ID),
                organizationId);
    }

    /**
     * Purpose:
     * Keeps the one playbook with exactly this key, case ignored.
     *
     * Bigger picture:
     * How a client looks a playbook up by its key; keys are stored upper case.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param key the key filter, or null
     * @return the key condition
     */
    private static Specification<Playbook> byKey(String key) {
        // An absent or blank filter adds no condition, so the list is not narrowed by it.
        if (key == null || key.isBlank()) {
            return noOp();
        }
        String storedKey = key.strip().toUpperCase(Locale.ROOT);
        return (root, query, cb) -> cb.equal(root.get(PlaybookConstant.FIELD_KEY), storedKey);
    }

    /**
     * Purpose:
     * Keeps the playbooks whose key or title holds the search text, case ignored.
     *
     * Bigger picture:
     * The LIKE wildcards a user types are escaped, so a percent or underscore matches itself.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param keyword the search text, or null
     * @return the search condition
     */
    private static Specification<Playbook> bySearch(String keyword) {
        // An absent or blank filter adds no condition, so the list is not narrowed by it.
        if (keyword == null || keyword.isBlank()) {
            return noOp();
        }
        String escaped = keyword.trim().toLowerCase(Locale.ROOT)
                .replaceAll(PlaybookConstant.LIKE_SPECIAL_CHARACTERS_PATTERN,
                        PlaybookConstant.LIKE_ESCAPED_REPLACEMENT);
        String pattern = PlaybookConstant.LIKE_WILDCARD + escaped + PlaybookConstant.LIKE_WILDCARD;
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get(PlaybookConstant.FIELD_KEY)), pattern,
                        PlaybookConstant.LIKE_ESCAPE),
                cb.like(cb.lower(root.get(PlaybookConstant.FIELD_TITLE)), pattern,
                        PlaybookConstant.LIKE_ESCAPE));
    }

    /**
     * Purpose:
     * Keeps the playbooks that carry out this control, or adds no condition when controlId is null.
     *
     * Bigger picture:
     * The subquery has its own playbook root, matched to the outer one by ID, as the vulnerability list filters on
     * its assets: Hibernate fails on a subquery root correlated to a soft deleted entity when it adds a join. The
     * outer query is held to the organization and leaves deleted playbooks out, and a playbook links only controls
     * of its own organization, so a control of another organization keeps no playbook.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param controlId the control, or null for no filter
     * @return the control condition
     */
    private static Specification<Playbook> byControl(UUID controlId) {
        // No control chosen means the filter adds no condition, so the list is not narrowed by it.
        if (controlId == null) {
            return noOp();
        }
        return (root, query, cb) -> {
            Subquery<UUID> links = query.subquery(UUID.class);
            Root<Playbook> linkedPlaybook = links.from(Playbook.class);
            Join<Playbook, ComplianceControl> control = linkedPlaybook.join(PlaybookConstant.FIELD_CONTROLS);
            links.select(linkedPlaybook.get(CommonConstant.ID))
                    .where(cb.equal(linkedPlaybook.get(CommonConstant.ID), root.get(CommonConstant.ID)),
                            cb.equal(control.get(CommonConstant.ID), controlId));
            return cb.exists(links);
        };
    }

    /**
     * Purpose:
     * Combines every filter of the request with the organization.
     *
     * Bigger picture:
     * The one entry point of the playbook list query.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param organizationId the organization of the request
     * @param request        the filters, or null for none
     * @return the combined condition
     */
    public static Specification<Playbook> filterBy(UUID organizationId,
                                                  PlaybookQueryRequest request) {
        Specification<Playbook> spec = byOrganization(organizationId);
        // Without a query request only the organization filter applies.
        if (request == null) {
            return spec;
        }
        return spec
                .and(byKey(request.getKey()))
                .and(bySearch(request.getSearch()))
                .and(byControl(request.getControlId()));
    }
}
