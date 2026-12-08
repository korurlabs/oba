package com.korur.oba.apps.kazan.compliance.specification;

// 1. Framework-level
import org.springframework.data.jpa.domain.Specification;

// 2. Third-party

// 3. Java SDK
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceControlConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlQueryRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlStatus;

/**
 * Purpose:
 * Builds the JPA specification of the {@link ComplianceControl} list from its
 * {@link ComplianceControlQueryRequest}.
 *
 * Bigger picture:
 * Backs the status, key and search filters of the controls API, called by
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceControlQueryServiceImpl}.
 * Every public builder starts with {@link #byOrganization}, so a control is only ever
 * listed within its own organization. Uses {@link #noOp()} with cb.conjunction() for
 * null parameters, so the filters always chain with AND.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
public final class ComplianceControlSpecification {

    /**
     * Purpose:
     * Prevents instances of a class that only holds static specification factories.
     *
     * Bigger picture:
     * Specifications are built through {@link #filterBy}, never through an object, so a
     * reflective call fails loudly instead of creating a useless instance.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     */
    private ComplianceControlSpecification() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Purpose:
     * Returns a specification that matches every row, used where a filter is absent.
     *
     * Bigger picture:
     * cb.conjunction() translates to SQL TRUE and keeps the AND chain of
     * {@link #filterBy} correct when a filter is null. Specification.anyOf() must not be
     * used here: with no arguments it matches nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @return a specification without a condition
     */
    private static Specification<ComplianceControl> noOp() {
        return (root, query, cb) -> cb.conjunction();
    }

    /**
     * Purpose:
     * Keeps the controls of one organization.
     *
     * Bigger picture:
     * Controls belong to one organization, so this is the first condition of every
     * control list. A null organization gives a disjunction (SQL FALSE, matches
     * nothing), so a missing organization never lists the controls of every one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the request's organization
     * @return the organization filter, or a match-nothing specification when the organization is null
     */
    private static Specification<ComplianceControl> byOrganization(UUID organizationId) {
        // Without an organization we must not fall back to "all organizations"; we return nothing instead.
        if (organizationId == null) {
            return (root, query, cb) -> cb.disjunction();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceControlConstant.FIELD_ORGANIZATION_ID),
                organizationId);
    }

    /**
     * Purpose:
     * Keeps the controls with this {@link ComplianceControlStatus}.
     *
     * Bigger picture:
     * Backs the status filter of the control list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param status the status, or null for no filter
     * @return the status filter, or a no-op when the status is null
     */
    private static Specification<ComplianceControl> byStatus(ComplianceControlStatus status) {
        // No status chosen means every status is shown, so the filter adds no condition.
        if (status == null) {
            return noOp();
        }
        return (root, query, cb) -> cb.equal(root.get(ComplianceControlConstant.FIELD_STATUS), status);
    }

    /**
     * Purpose:
     * Keeps the control with this key, case ignored.
     *
     * Bigger picture:
     * Keys such as KCTL-23 are stored in upper case and unique per organization, so the
     * key is upper-cased and at most one control matches. An exact key filter is how
     * clients look up one control.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param key the control key, or null or blank for no filter
     * @return the key filter, or a no-op when the key is null or blank
     */
    private static Specification<ComplianceControl> byKey(String key) {
        // An absent or blank filter adds no condition, so the list is not narrowed by it.
        if (key == null || key.isBlank()) {
            return noOp();
        }
        String storedKey = key.strip().toUpperCase(Locale.ROOT);
        return (root, query, cb) -> cb.equal(root.get(ComplianceControlConstant.FIELD_KEY), storedKey);
    }

    /**
     * Purpose:
     * Matches the key or the name of a control, partial and case ignored.
     *
     * Bigger picture:
     * Backs the search box of the control list. The wildcards of LIKE are escaped, so a
     * search for "100%" matches only that text.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param keyword the search text, or null or blank for no filter
     * @return the search filter, or a no-op when the keyword is null or blank
     */
    private static Specification<ComplianceControl> bySearch(String keyword) {
        // An absent or blank filter adds no condition, so the list is not narrowed by it.
        if (keyword == null || keyword.isBlank()) {
            return noOp();
        }
        String escaped = keyword.trim().toLowerCase(Locale.ROOT)
                .replaceAll(ComplianceControlConstant.LIKE_SPECIAL_CHARACTERS_PATTERN,
                        ComplianceControlConstant.LIKE_ESCAPED_REPLACEMENT);
        String pattern = ComplianceControlConstant.LIKE_WILDCARD + escaped + ComplianceControlConstant.LIKE_WILDCARD;
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get(ComplianceControlConstant.FIELD_KEY)), pattern,
                        ComplianceControlConstant.LIKE_ESCAPE),
                cb.like(cb.lower(root.get(ComplianceControlConstant.FIELD_NAME)), pattern,
                        ComplianceControlConstant.LIKE_ESCAPE));
    }

    /**
     * Purpose:
     * Builds the composite specification of the control list: the controls of
     * the organization, narrowed by the request's status, key and search filters.
     *
     * Bigger picture:
     * The one entry point
     * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceControlQueryServiceImpl}
     * calls; each absent filter adds no condition, but the organization filter always applies.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId the request's organization
     * @param request        the query request containing filter criteria
     * @return combined specification with all applicable filters
     */
    public static Specification<ComplianceControl> filterBy(UUID organizationId,
            ComplianceControlQueryRequest request) {
        Specification<ComplianceControl> spec = byOrganization(organizationId);
        // Without a query request only the organization filter applies.
        if (request == null) {
            return spec;
        }
        return spec
                .and(byStatus(request.getStatus()))
                .and(byKey(request.getKey()))
                .and(bySearch(request.getSearch()));
    }
}
