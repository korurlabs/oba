package com.korur.oba.apps.kazan.compliance.specification;

// 1. Framework-level
import org.springframework.data.jpa.domain.Specification;

// 2. Third-party

// 3. Java SDK
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.CompliancePlaybookConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePlaybookQueryRequest;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePlaybook;

/**
 * Purpose:
 * Builds the filter of the playbook list from its query request: the organization, a partial search and an exact
 * key.
 *
 * Bigger picture:
 * Every filter is null-guarded and ANDed, so a request without filters lists every live playbook of the
 * organization. The soft delete mapping of the entity already leaves deleted playbooks out.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
public final class CompliancePlaybookSpecification {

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
    private CompliancePlaybookSpecification() {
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
    private static Specification<CompliancePlaybook> noOp() {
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
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @return the organization condition
     */
    private static Specification<CompliancePlaybook> byOrganization(UUID organizationId) {
        // Without an organization we must not fall back to "all organizations"; we return nothing instead.
        if (organizationId == null) {
            return (root, query, cb) -> cb.disjunction();
        }
        return (root, query, cb) -> cb.equal(root.get(CompliancePlaybookConstant.FIELD_ORGANIZATION_ID),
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
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param key the key filter, or null
     * @return the key condition
     */
    private static Specification<CompliancePlaybook> byKey(String key) {
        // An absent or blank filter adds no condition, so the list is not narrowed by it.
        if (key == null || key.isBlank()) {
            return noOp();
        }
        String storedKey = key.strip().toUpperCase(Locale.ROOT);
        return (root, query, cb) -> cb.equal(root.get(CompliancePlaybookConstant.FIELD_KEY), storedKey);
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
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param keyword the search text, or null
     * @return the search condition
     */
    private static Specification<CompliancePlaybook> bySearch(String keyword) {
        // An absent or blank filter adds no condition, so the list is not narrowed by it.
        if (keyword == null || keyword.isBlank()) {
            return noOp();
        }
        String escaped = keyword.trim().toLowerCase(Locale.ROOT)
                .replaceAll(CompliancePlaybookConstant.LIKE_SPECIAL_CHARACTERS_PATTERN,
                        CompliancePlaybookConstant.LIKE_ESCAPED_REPLACEMENT);
        String pattern = CompliancePlaybookConstant.LIKE_WILDCARD + escaped + CompliancePlaybookConstant.LIKE_WILDCARD;
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get(CompliancePlaybookConstant.FIELD_KEY)), pattern,
                        CompliancePlaybookConstant.LIKE_ESCAPE),
                cb.like(cb.lower(root.get(CompliancePlaybookConstant.FIELD_TITLE)), pattern,
                        CompliancePlaybookConstant.LIKE_ESCAPE));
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
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId the organization of the request
     * @param request        the filters, or null for none
     * @return the combined condition
     */
    public static Specification<CompliancePlaybook> filterBy(UUID organizationId,
                                                             CompliancePlaybookQueryRequest request) {
        Specification<CompliancePlaybook> spec = byOrganization(organizationId);
        // Without a query request only the organization filter applies.
        if (request == null) {
            return spec;
        }
        return spec
                .and(byKey(request.getKey()))
                .and(bySearch(request.getSearch()));
    }
}
